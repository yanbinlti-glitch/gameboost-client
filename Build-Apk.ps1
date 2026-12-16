param(
    [switch]$Lint,
    [switch]$Test,
    [switch]$Offline,
    [string]$QaOutput,
    [string]$ToolsRoot,
    [string]$ApkOutput,
    [switch]$Release
)

$ErrorActionPreference = 'Stop'
$projectRoot = $PSScriptRoot
$sharedTools = Join-Path (Split-Path -Parent $projectRoot) '.tools'
$toolsRoot = if ($ToolsRoot) { [IO.Path]::GetFullPath($ToolsRoot) }
    elseif ($env:GAMEBOOST_TOOLS_ROOT) { [IO.Path]::GetFullPath($env:GAMEBOOST_TOOLS_ROOT) }
    elseif (Test-Path -LiteralPath (Join-Path $sharedTools 'android-sdk')) { $sharedTools }
    else { Join-Path $projectRoot '.tools' }
$versionMatch = [regex]::Match((Get-Content -LiteralPath (Join-Path $projectRoot 'app/build.gradle') -Raw), "versionName\s+'([^']+)'")
if (-not $versionMatch.Success) { throw 'Android versionName is required.' }
$clientVersion = $versionMatch.Groups[1].Value

if (-not $env:JAVA_HOME) {
    $portableJdk = Get-ChildItem -LiteralPath $toolsRoot -Directory -ErrorAction SilentlyContinue | Where-Object {
        Test-Path -LiteralPath (Join-Path $_.FullName 'bin\javac.exe')
    } | Select-Object -First 1
    if ($portableJdk) { $env:JAVA_HOME = $portableJdk.FullName }
}
if (-not $env:JAVA_HOME -or -not (Test-Path -LiteralPath (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
    throw 'JDK 17 is required. Set JAVA_HOME or place an extracted JDK in .tools.'
}

if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = Join-Path $toolsRoot 'android-sdk' }
if (-not (Test-Path -LiteralPath (Join-Path $env:ANDROID_HOME 'platforms\android-35\android.jar'))) {
    throw 'Android SDK platform 35 is required. Set ANDROID_HOME or prepare .tools/android-sdk.'
}

$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:GRADLE_USER_HOME = Join-Path $toolsRoot 'gradle-home'
$env:ANDROID_USER_HOME = Join-Path $toolsRoot 'android-user'
$env:Path = (Join-Path $env:JAVA_HOME 'bin') + ';' + $env:Path
New-Item -ItemType Directory -Path $env:ANDROID_USER_HOME -Force | Out-Null

$projectKeyRoot = Join-Path $projectRoot '.tools'
New-Item -ItemType Directory -Force -Path $projectKeyRoot | Out-Null
$debugKeystore = Join-Path $projectKeyRoot 'debug.keystore'
if ($Release -and -not (Test-Path -LiteralPath $debugKeystore -PathType Leaf)) {
    throw 'Release builds require the existing client signing key in .tools/debug.keystore.'
}
if (-not (Test-Path -LiteralPath $debugKeystore) -and (Test-Path -LiteralPath (Join-Path $toolsRoot 'debug.keystore'))) {
    Copy-Item -LiteralPath (Join-Path $toolsRoot 'debug.keystore') -Destination $debugKeystore
}
if (-not (Test-Path -LiteralPath $debugKeystore)) {
    & (Join-Path $env:JAVA_HOME 'bin\keytool.exe') -genkeypair -keystore $debugKeystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Android Debug,O=Android,C=US' -noprompt
    if ($LASTEXITCODE -ne 0) { throw 'Could not create the local debug signing key.' }
}

$variant = if ($Release) { 'Release' } else { 'Debug' }
$gradleArgs = @('--no-daemon', '--console=plain', "assemble$variant")
if ($Release) { $gradleArgs += '-PuseExistingAppSigning=true' }
if ($Offline) { $gradleArgs += '--offline' }
if ($Lint) { $gradleArgs += "lint$variant" }
if ($Test) { $gradleArgs += 'writeClientTestRuntime' }
$portableGradle = Join-Path $toolsRoot 'gradle-8.11.1\bin\gradle.bat'

# Recent JDK 17 builds may fail creating Windows Unix-domain selector pipes.
# An unavailable Unix socket directory makes the JDK use its TCP fallback.
# This option is scoped to this build and restored before returning.
$originalJavaOptions = $env:JAVA_TOOL_OPTIONS
$env:JAVA_TOOL_OPTIONS = ($originalJavaOptions + ' "-Djdk.net.unixdomain.tmpdir=' + (Join-Path $toolsRoot 'no-unix-sockets') + '"').Trim()
$originalAndroidSdkHome = $env:ANDROID_SDK_HOME
# ANDROID_USER_HOME replaces the deprecated location; conflicting paths fail AGP.
Remove-Item Env:ANDROID_SDK_HOME -ErrorAction SilentlyContinue

Push-Location -LiteralPath $projectRoot
try {
    if (Test-Path -LiteralPath $portableGradle) {
        & $portableGradle @gradleArgs
    } else {
        & (Join-Path $projectRoot 'gradlew.bat') @gradleArgs
    }
    if ($LASTEXITCODE -ne 0) { throw 'Android build failed.' }
    if ($Test) {
        $taskClasspath = (Get-Content -LiteralPath (Join-Path $projectRoot 'app/build/client-test-classpath.txt') -Raw -Encoding UTF8).Trim()
        $taskOutput = if ($QaOutput) { [IO.Path]::GetFullPath($QaOutput) } else { Join-Path $projectRoot "output/server-check/android-$clientVersion" }
        $taskUserHome = Join-Path $toolsRoot 'client-test-home'
        New-Item -ItemType Directory -Force -Path $taskOutput | Out-Null
        New-Item -ItemType Directory -Force -Path $taskUserHome | Out-Null
        Push-Location -LiteralPath (Join-Path $projectRoot 'app')
        try {
            $taskTestClasses = @(Get-ChildItem -LiteralPath (Join-Path $projectRoot 'app/src/test/java/cn/xiaoduola/gameboost') -Filter '*Test.java' -File |
                Sort-Object Name | ForEach-Object { 'cn.xiaoduola.gameboost.' + $_.BaseName })
            if ($taskTestClasses.Count -eq 0) { throw 'No Android test classes found.' }
            & (Join-Path $env:JAVA_HOME 'bin/java.exe') '--add-opens=java.base/java.lang=ALL-UNNAMED' '--add-opens=java.base/java.util=ALL-UNNAMED' '--add-opens=java.base/java.io=ALL-UNNAMED' '-Drobolectric.dependency.repo.url=https://repo.maven.apache.org/maven2' "-Duser.home=$taskUserHome" "-Dgb.qa.output=$taskOutput" '-cp' $taskClasspath 'org.junit.runner.JUnitCore' @taskTestClasses
            if ($LASTEXITCODE -ne 0) { throw 'Android JUnit checks failed.' }
        } finally { Pop-Location }
    }
} finally {
    Pop-Location
    $env:JAVA_TOOL_OPTIONS = $originalJavaOptions
    if ($null -eq $originalAndroidSdkHome) {
        Remove-Item Env:ANDROID_SDK_HOME -ErrorAction SilentlyContinue
    } else {
        $env:ANDROID_SDK_HOME = $originalAndroidSdkHome
    }
}

$variantFolder = $variant.ToLowerInvariant()
$apkPath = Join-Path $projectRoot "app/build/outputs/apk/$variantFolder/app-$variantFolder.apk"
$outputFolder = if ($ApkOutput) { [IO.Path]::GetFullPath($ApkOutput) }
    else { Join-Path $projectRoot "安装包/v$clientVersion" }
New-Item -ItemType Directory -Path $outputFolder -Force | Out-Null
$apkName = if ($Release) { "GameBoost-v$clientVersion-android.apk" }
    else { "gameboost-$clientVersion-debug.apk" }
$outputApk = Join-Path $outputFolder $apkName
Copy-Item -LiteralPath $apkPath -Destination $outputApk -Force
Write-Output "APK: $outputApk"
