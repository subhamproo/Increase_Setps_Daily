$ErrorActionPreference = 'Stop'

# Adjust this path if your Android SDK is installed elsewhere.
$defaultSdk = 'D:\Softwares\SDK\Android\sdk'
if (-not $env:ANDROID_HOME) {
    if (Test-Path $defaultSdk) { $env:ANDROID_HOME = $defaultSdk }
}
if (-not $env:ANDROID_HOME -or -not (Test-Path $env:ANDROID_HOME)) {
    throw 'Android SDK not found. Set ANDROID_HOME to your Android SDK folder.'
}
if (-not (Get-Command gradle -ErrorAction SilentlyContinue)) {
    throw 'Gradle is not installed or not on PATH. Install Gradle 8.13, reopen PowerShell, and run this script again.'
}
if (-not $env:JAVA_HOME) {
    Write-Warning 'JAVA_HOME is not set. Make sure Gradle uses JDK 17.'
}

gradle wrapper --gradle-version 8.13 --distribution-type bin
if ($LASTEXITCODE -ne 0) { throw 'Could not create Gradle wrapper.' }

.\gradlew.bat assembleDebug
if ($LASTEXITCODE -ne 0) { throw 'APK build failed. Check the Gradle output above.' }

$apk = Join-Path $PSScriptRoot 'app\build\outputs\apk\debug\app-debug.apk'
if (-not (Test-Path $apk)) { throw "Build finished but APK not found at $apk" }
$dest = Join-Path $PSScriptRoot 'StepRestore9282-debug.apk'
Copy-Item $apk $dest -Force
Write-Host "APK created: $dest" -ForegroundColor Green
