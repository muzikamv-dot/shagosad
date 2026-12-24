# Сборка ШагоСад на ПК (аналог build.sh с телефона).
# aapt2 -> javac -> d8 -> zip -> apksigner
# Использование: pwsh -File build.ps1 [-Out out-pc] [-Install] [-FreshRes]

param(
    [string]$Out = 'out-pc',
    [switch]$Install,
    [switch]$FreshRes,
    [switch]$Store,
    [switch]$NoPhone,         # собрать и выгрузить в папку, но НЕ ставить на телефон
    [switch]$OnCombat         # разрешить установку на боевой HONOR (только по согласию владельца)
)

# Continue, а не Stop: PowerShell 5.1 считает любой stderr нативной программы
# (например «Note: ...deprecated API» от javac) фатальной ошибкой.
# Реальные сбои ловит Check() по $LASTEXITCODE после каждого шага.
$ErrorActionPreference = 'Continue'

$root = 'C:\Godot\SHAGOSAD-RAZRABOTKA\stepbuild'
$env:JAVA_HOME = 'C:\Godot\SHAGOSAD-RAZRABOTKA\_env\jdk-17.0.20.1+1'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$bt   = 'C:\Godot\SHAGOSAD-RAZRABOTKA\_env\android-sdk\build-tools\36.1.0'
$adb  = 'C:\Godot\SHAGOSAD-RAZRABOTKA\_env\android-sdk\platform-tools\adb.exe'
$jar  = Join-Path $root 'sdk\android-35\android.jar'
$app  = Join-Path $root 'stepapp'
$ks   = 'C:\Godot\SHAGOSAD-RAZRABOTKA\_from_phone\keys\stepkey.keystore'
# Пароль ключа подписи в скрипте не хранится: он берётся из STEP_KS_PASS
# или из файла вне проекта C:\Godot\_secrets\stepkey.pass.
$ksPass = $env:STEP_KS_PASS
$passFile = 'C:\Godot\_secrets\stepkey.pass'
if (-not $ksPass -and (Test-Path $passFile)) {
    $ksPass = ([IO.File]::ReadAllText($passFile, [Text.Encoding]::UTF8)).Trim()
}
if (-not $ksPass) { throw 'Нет пароля от ключа: задайте STEP_KS_PASS или файл C:\Godot\_secrets\stepkey.pass' }
$env:STEP_KS_PASS = $ksPass
$rootFull = [IO.Path]::GetFullPath($root).TrimEnd('\') + '\'
$out  = [IO.Path]::GetFullPath((Join-Path $root $Out))
if (-not $out.StartsWith($rootFull, [StringComparison]::OrdinalIgnoreCase) -or $out.TrimEnd('\') -eq [IO.Path]::GetFullPath($root).TrimEnd('\')) {
    throw "-Out должен указывать на подкаталог внутри stepbuild, а не наружу: $Out"
}
$resCache = Join-Path $root '.rescache'

# отпечаток сертификата, которым подписан установленный на телефоне APK
$expectedCert = 'fdf6f3e789eb18d8e23e10f802b0f93de09c761a43846b137237bda4bc691dce'

$MIN_SDK = 26
$TARGET_SDK = 35

function Step($n, $name) {
    $el = [math]::Round($script:sw.Elapsed.TotalSeconds, 1)
    Write-Host ("[{0}/5] {1}  (t+{2}s)" -f $n, $name, $el) -ForegroundColor Cyan
}
function Check($what) {
    if ($LASTEXITCODE -ne 0) { throw "$what завершился с кодом $LASTEXITCODE" }
}

$sw = [Diagnostics.Stopwatch]::StartNew()
$phase = [Diagnostics.Stopwatch]::StartNew()

Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path "$out\res", "$out\gen", "$out\classes", "$out\dex" | Out-Null

# ---------- 1/5 aapt2 compile (с кэшем) ----------
Step 1 'aapt2 compile'
New-Item -ItemType Directory -Force -Path $resCache | Out-Null
$cached = Join-Path $resCache 'res.zip'
$resFiles = Get-ChildItem "$app\res" -Recurse -File
$newestRes = $resFiles | Sort-Object LastWriteTime -Descending | Select-Object -First 1
# Отпечаток учитывает и удаление, и переименование файлов, а не только дату самого свежего.
$resSignal = (($resFiles | ForEach-Object {
    $_.FullName.Substring($app.Length) + '|' + $_.Length + '|' + $_.LastWriteTimeUtc.Ticks
}) | Sort-Object) -join "`n"
$sigFile = Join-Path $resCache 'res.signal'
$oldSignal = if (Test-Path $sigFile) { [IO.File]::ReadAllText($sigFile, [Text.Encoding]::UTF8) } else { '' }
$needCompile = $FreshRes -or (-not (Test-Path $cached)) -or ($oldSignal -ne $resSignal) -or ($newestRes.LastWriteTime -gt (Get-Item $cached).LastWriteTime)
if ($needCompile) {
    & "$bt\aapt2.exe" compile --dir "$app\res" -o $cached
    Check 'aapt2 compile'
    [IO.File]::WriteAllText($sigFile, $resSignal, (New-Object Text.UTF8Encoding($false)))
    Write-Host ("      скомпилировано: {0} КБ, {1}s" -f [math]::Round((Get-Item $cached).Length / 1KB), [math]::Round($phase.Elapsed.TotalSeconds, 1))
} else {
    Write-Host ("      ресурсы не изменились, беру кэш .rescache ({0}s)" -f [math]::Round($phase.Elapsed.TotalSeconds, 1))
}
Copy-Item $cached "$out\res.zip" -Force

# ---------- 2/5 aapt2 link ----------
$phase.Restart()
Step 2 'aapt2 link'
# Магазинной сборке не нужно право ставить другие приложения: оно осталось от обновлялки
# GitHub-сборки. Для Play Protect это «красный» признак — ругается «вредоносное приложение».
$manifestPath = "$app\AndroidManifest.xml"
if ($Store) {
    $mfText = [IO.File]::ReadAllText($manifestPath)
    $mfText = $mfText -replace '(?m)^[ \t]*<uses-permission android:name="android\.permission\.REQUEST_INSTALL_PACKAGES"\s*/>\r?\n', ''
    $manifestPath = "$out\AndroidManifest-store.xml"
    [IO.File]::WriteAllText($manifestPath, $mfText, (New-Object Text.UTF8Encoding($false)))
    Write-Host '      магазинная сборка: право REQUEST_INSTALL_PACKAGES убрано' -ForegroundColor DarkGray
}
& "$bt\aapt2.exe" link -o "$out\base.apk" -I $jar --manifest $manifestPath `
    --java "$out\gen" --min-sdk-version $MIN_SDK --target-sdk-version $TARGET_SDK `
    --auto-add-overlay "$out\res.zip"
Check 'aapt2 link'
Write-Host ("      base.apk: {0} МБ, {1}s" -f [math]::Round((Get-Item "$out\base.apk").Length / 1MB, 1), [math]::Round($phase.Elapsed.TotalSeconds, 1))

# ---------- 3/5 javac ----------
$phase.Restart()
Step 3 'javac'
# Флейвор сборки: в магазинной версии обновления приходят из RuStore, кнопка не нужна.
$flavor = Join-Path $app 'src\com\dsh\stepcounter\AppFlavor.java'
$flavorBody = "package com.dsh.stepcounter;`n`n/** Флейвор сборки: true — версия для магазина (обновления из RuStore). */`npublic final class AppFlavor {`n    public static final boolean STORE = $($Store.IsPresent.ToString().ToLower());`n}`n"
[IO.File]::WriteAllText($flavor, $flavorBody, (New-Object Text.UTF8Encoding($false)))
Write-Host ("      флейвор: {0}" -f $(if ($Store) { 'магазин (без обновлялки; скрытое меню разработчика остаётся)' } else { 'GitHub' })) -ForegroundColor DarkGray
# Обновлялка: в магазинной сборке её код не нужен вовсе — Play Protect считает
# «качает и ставит APK» признаком вредоносного загрузчика и блокирует установку.
# Обновление с GitHub убрано: приложение обновляется только из RuStore.
$sources = @(Get-ChildItem "$app\src" -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$sources += @(Get-ChildItem "$out\gen" -Recurse -Filter R.java | ForEach-Object { $_.FullName })
# ASCII без BOM: javac не переносит BOM в @argfile и падает на «Invalid filename»
Set-Content "$out\sources.txt" $sources -Encoding ASCII
Write-Host ("      файлов к компиляции: {0}" -f $sources.Count)

# -encoding UTF-8 обязателен: в строках русский текст.
# -bootclasspath как в оригинале; если JDK не примет — откат на -classpath.
# Вывод javac в файл: на успехе он пишет «Note: ...deprecated API» в stderr,
# а PowerShell 5.1 раздувает это до красной ошибки. Показываем только при сбое.
$jerr = "$out\javac.err"
& "$env:JAVA_HOME\bin\javac.exe" -source 8 -target 8 -nowarn -encoding UTF-8 `
    -bootclasspath $jar -d "$out\classes" "@$out\sources.txt" 2> $jerr
if ($LASTEXITCODE -ne 0) {
    Write-Host '      -bootclasspath не принят, повтор с -classpath' -ForegroundColor Yellow
    & "$env:JAVA_HOME\bin\javac.exe" -source 8 -target 8 -nowarn -encoding UTF-8 `
        -classpath $jar -d "$out\classes" "@$out\sources.txt" 2> $jerr
}
if ($LASTEXITCODE -ne 0) {
    Get-Content $jerr | Select-Object -First 40 | Write-Host
    throw "javac завершился с кодом $LASTEXITCODE"
}
Check 'javac'
Write-Host ("      классов: {0}, {1}s" -f (Get-ChildItem "$out\classes" -Recurse -Filter *.class).Count, [math]::Round($phase.Elapsed.TotalSeconds, 1))

# ---------- 4/5 d8 ----------
$phase.Restart()
Step 4 'd8'
$classes = @(Get-ChildItem "$out\classes" -Recurse -Filter *.class | ForEach-Object { $_.FullName })
Set-Content "$out\classes.txt" $classes -Encoding ASCII
& "$bt\d8.bat" --min-api $MIN_SDK --lib $jar --output "$out\dex" "@$out\classes.txt"
Check 'd8'
Write-Host ("      classes.dex: {0} КБ, {1}s" -f [math]::Round((Get-Item "$out\dex\classes.dex").Length / 1KB), [math]::Round($phase.Elapsed.TotalSeconds, 1))

# ---------- 5/5 упаковка и подпись ----------
$phase.Restart()
Step 5 'упаковка и подпись'
Copy-Item "$out\base.apk" "$out\unsigned.apk" -Force
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$out\unsigned.apk", 'Update')
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$out\dex\classes.dex", 'classes.dex') | Out-Null
# Ассеты приложения (встроенная Web-сборка «Стражей сезонов» и будущие файлы). Пишем имена
# вручную через прямой слеш: aapt2 -A на Windows сохранял обратный, и AssetManager не находил файл.
$assetsRoot = Join-Path $app 'assets'
if (Test-Path -LiteralPath $assetsRoot) {
    $assetCount = 0
    foreach ($assetFile in Get-ChildItem -LiteralPath $assetsRoot -Recurse -File) {
        $rel = $assetFile.FullName.Substring($assetsRoot.Length + 1).Replace('\', '/')
        $entryName = 'assets/' + $rel
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $assetFile.FullName, $entryName, [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
        $assetCount++
    }
    Write-Host ("      ассетов приложения: {0}" -f $assetCount) -ForegroundColor DarkGray
}
$zip.Dispose()

& "$bt\apksigner.bat" sign --ks $ks --ks-pass env:STEP_KS_PASS --key-pass env:STEP_KS_PASS `
    --out "$out\ShagoSad.apk" "$out\unsigned.apk"
Check 'apksigner sign'

# подпись должна совпасть с той, что стоит на телефоне, иначе обновление не встанет
$certs = (& "$bt\apksigner.bat" verify --print-certs "$out\ShagoSad.apk") -join "`n"
if ($certs -notmatch 'Signer #1 certificate SHA-256 digest:\s*([0-9a-fA-F]{64})') {
    throw 'не удалось прочитать отпечаток сертификата'
}
$gotCert = $Matches[1].ToLower()
if ($gotCert -ne $expectedCert) { throw "сертификат не совпал: $gotCert" }
& "$bt\apksigner.bat" verify "$out\ShagoSad.apk"
Check 'apksigner verify'
Write-Host ("      подпись совпадает с APK на телефоне: $($gotCert.Substring(0,16))..., {0}s" -f [math]::Round($phase.Elapsed.TotalSeconds, 1))

# Ярлык в лаунчере Android берёт у activity с MAIN/LAUNCHER, а не у application.
# Если там испорчена кодировка, у части телефонов на иконке — кракозябры.
# Сверяем по собранному APK, чтобы такая порча не ушла в магазин незаметно.
$apkCheck = "$out\ShagoSad.apk"
$appName = ([regex]::Match([IO.File]::ReadAllText("$app\res\values\strings.xml", [Text.Encoding]::UTF8),
    '<string name="app_name">([^<]+)</string>')).Groups[1].Value
$badgeFile = "$out\badging.txt"
& cmd /c "`"$bt\aapt2.exe`" dump badging `"$apkCheck`" > `"$badgeFile`""
Check 'aapt2 dump badging'
$badging = [IO.File]::ReadAllText($badgeFile, [Text.Encoding]::UTF8)
$launchLabel = [regex]::Match($badging, "launchable-activity:[^\r\n]*?label='([^']*)'").Groups[1].Value
if ($launchLabel -ne $appName) {
    throw "ярлык в лаунчере не совпал: '$launchLabel' вместо '$appName' — проверь android:label у activity с MAIN/LAUNCHER"
}
Write-Host ("      ярлык в лаунчере: {0}" -f $launchLabel) -ForegroundColor Green

$apk = Get-Item "$out\ShagoSad.apk"
Write-Host ''
Write-Host ("ГОТОВО: {0}" -f $apk.FullName) -ForegroundColor Green
Write-Host ("        {0} МБ, всего {1}s" -f [math]::Round($apk.Length / 1MB, 1), [math]::Round($sw.Elapsed.TotalSeconds, 1)) -ForegroundColor Green
Write-Host ("        SHA256 {0}" -f (Get-FileHash $apk.FullName -Algorithm SHA256).Hash) -ForegroundColor Green

# ---------- установка / выгрузка ----------
if ($Install) {
    Write-Host ''
    Write-Host 'Установка на HONOR...' -ForegroundColor Cyan
    # Единственный телефон проекта — боевой HONOR PTP-N49. dev-APK ставим только
    # по явному -OnCombat; никаких других телефонов и выбора «первого попавшегося».
    $combatSerial = 'AXUG024C13000138'
    $attached = @(& $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\sdevice$' } |
                  ForEach-Object { ($_ -split '\s+')[0] })
    $target = $null
    if (($attached -contains $combatSerial) -and $OnCombat) {
        $target = $combatSerial
        Write-Host ('        вижу HONOR PTP-N49 ({0})' -f $target) -ForegroundColor DarkGray
    }
    if (-not $target) {
        if (-not $NoPhone) {
            throw 'Установка не выполнена: HONOR PTP-N49 не подключён по Wi-Fi или не задан -OnCombat (нужно прямое «да» владельца).'
        }
        Write-Host '        телефон не выбран для установки — выгрузку пропускаю (-NoPhone)' -ForegroundColor Yellow
    } else {
        if ($NoPhone) {
            Write-Host '        на телефон не ставлю (-NoPhone: только выгрузка в папку)' -ForegroundColor DarkGray
        } else {
            Write-Host ("        ставлю на {0}" -f $target) -ForegroundColor DarkGray
            & $adb -s $target install -r $apk.FullName
            Check 'adb install'
        }

        # ---------- выгрузка в папку телефона ----------
        # Папка Download/Шагомер — то, откуда APK пересылают людям. Все команды
        # строго к выбранному устройству через -s, чтобы не задеть чужой телефон.
        $dist = '/sdcard/Download/Шагомер'
        $mfText = [IO.File]::ReadAllText("$app\AndroidManifest.xml")
        $vName = ([regex]::Match($mfText, 'versionName="([^"]+)"')).Groups[1].Value
        $vCode = ([regex]::Match($mfText, 'versionCode="([^"]+)"')).Groups[1].Value
        $verLabel = "$vName ($vCode)"
        $sha = (Get-FileHash $apk.FullName -Algorithm SHA256).Hash.ToLower()
        & $adb -s $target shell "mkdir -p '$dist'" | Out-Null

        # 1) APK под прежним именем — чтобы не плодить файлы на телефоне
        & $adb -s $target push $apk.FullName "$dist/ШагоСад.apk"
        Check 'adb push apk'

        # 2) версия и контрольная сумма
        $stamp = "версия $verLabel" + "`r`n" +
                 "собрано " + (Get-Date -Format 'dd.MM.yyyy HH:mm') + "`r`n" +
                 "SHA256 $sha" + "`r`n"
        $tmpVer = Join-Path $env:TEMP 'shagosad-version.txt'
        [IO.File]::WriteAllText($tmpVer, $stamp, (New-Object Text.UTF8Encoding($false)))
        & $adb -s $target push $tmpVer "$dist/версия.txt"
        Check 'adb push версия'

        # 3) паспорт: строку версии берём из манифеста, чтобы документ не отставал
        $proj = Join-Path $root 'PROJECT.md'
        $md = [IO.File]::ReadAllText($proj, [Text.Encoding]::UTF8)
        $md = [regex]::Replace($md, '- версия: versionCode \d+ / versionName [\w.\-]+',
                               "- версия: versionCode $vCode / versionName $vName")
        [IO.File]::WriteAllText($proj, $md, (New-Object Text.UTF8Encoding($false)))
        & $adb -s $target push $proj "$dist/ПАСПОРТ-ПРОЕКТА.md"
        Check 'adb push паспорт'

        # 4) читай-меня из шаблона в репозитории
        $readmeSrc = Join-Path $root 'distribution\ЧИТАЙ-МЕНЯ.txt'
        $readme = [IO.File]::ReadAllText($readmeSrc, [Text.Encoding]::UTF8)
        $readme = $readme.Replace('@VERSION@', $verLabel)
        $readme = $readme.Replace('@APK_SIZE@', ('{0:N0} КБ' -f ($apk.Length / 1KB) -replace ',', ' '))
        $tmpReadme = Join-Path $env:TEMP 'shagosad-readme.txt'
        [IO.File]::WriteAllText($tmpReadme, $readme, (New-Object Text.UTF8Encoding($false)))
        & $adb -s $target push $tmpReadme "$dist/ЧИТАЙ-МЕНЯ.txt"
        Check 'adb push readme'

        # 5) исходники
        $zipTmp = Join-Path $env:TEMP 'shagosad-src.zip'
        if (Test-Path $zipTmp) { Remove-Item $zipTmp -Force }
        $srcItems = @("$app\src", "$app\res", "$app\AndroidManifest.xml", $proj, (Join-Path $root 'build.ps1'))
        Compress-Archive -Path $srcItems -DestinationPath $zipTmp -Force
        & $adb -s $target push $zipTmp "$dist/исходники-шагомер.zip"
        Check 'adb push исходники'

        # 6) контроль: файл на телефоне обязан совпасть с собранным
        $devSha = ((& $adb -s $target shell "sha256sum '$dist/ШагоСад.apk'") -split '\s+')[0]
        if ($devSha -ne $sha) { throw "APK на телефоне не совпал по хешу: $devSha != $sha" }
        Write-Host ("        выгружено в Download/Шагомер: {0}, хеш совпал" -f $verLabel) -ForegroundColor Green
    }
}
