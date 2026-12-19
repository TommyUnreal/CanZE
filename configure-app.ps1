<#
.SYNOPSIS
    One-command provisioning for the CanZE Renault ZOE Q210 Android app over ADB.
.DESCRIPTION
    Reads gitignored secrets\canze-local.json, securely pushes it to the app's private
    files directory via `run-as` (no secrets left on /sdcard), triggers
    ConfigImportReceiver (which encrypts apiKey in EncryptedSharedPreferences and
    immediately deletes the staging file).
#>
param(
    [string]$ConfigPath = "$PSScriptRoot\secrets\canze-local.json",
    [string]$PackageName = "lu.fisch.canze",
    [string]$Serial = ""
)

$ErrorActionPreference = "Stop"

$adbArgs = @()
if (-not [string]::IsNullOrWhiteSpace($Serial)) {
    $adbArgs = @("-s", $Serial)
}

if (-not (Test-Path $ConfigPath)) {
    Write-Error "Config file not found: $ConfigPath`nCopy canze-config.example.json to secrets\canze-local.json or run deploy-zoe-telemetry.ps1 first."
    exit 1
}

# Validate JSON locally without printing secret values
$null = Get-Content -Raw -Encoding UTF8 $ConfigPath | ConvertFrom-Json

$devices = & adb devices | Select-String -Pattern "\tdevice$"
if (-not $devices) {
    Write-Error "No Android device connected via ADB. Enable USB debugging and connect your phone."
    exit 1
}

Write-Host "[1/3] Copying config securely into app private storage..." -ForegroundColor Cyan
$rawText = (Get-Content -Raw -Encoding UTF8 $ConfigPath).TrimStart([char]0xFEFF)
$rawBytes = [System.Text.UTF8Encoding]::new($false).GetBytes($rawText)
$b64 = [Convert]::ToBase64String($rawBytes)
& adb @adbArgs shell "run-as $PackageName sh -c 'mkdir -p files && echo $b64 | base64 -d > files/pending_config.json'"
if ($LASTEXITCODE -ne 0) {
    Write-Error "Failed to write pending_config.json via run-as. Make sure the debug build of $PackageName is installed."
    exit 1
}

Write-Host "[2/3] Triggering in-app encrypted import..." -ForegroundColor Cyan
& adb @adbArgs shell am broadcast --include-stopped-packages -a lu.fisch.canze.IMPORT_CONFIG -n "$PackageName/.config.ConfigImportReceiver"
if ($LASTEXITCODE -ne 0) {
    & adb @adbArgs shell "run-as $PackageName rm -f files/pending_config.json" | Out-Null
    Write-Error "Broadcast failed. Staging file cleaned up."
    exit 1
}

Write-Host "[3/3] Done! Staging file automatically removed inside app; secrets are encrypted in Android Keystore." -ForegroundColor Green
