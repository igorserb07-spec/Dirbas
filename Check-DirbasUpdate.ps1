[CmdletBinding(SupportsShouldProcess)]
param(
    [Parameter(Mandatory)][string]$Apk,
    [Parameter(Mandatory)][string]$Serial,
    [string]$Sdk = "$env:LOCALAPPDATA\Android\Sdk",
    [string]$Backup,
    [switch]$Install
)
$ErrorActionPreference = 'Stop'
$Apk = (Resolve-Path -LiteralPath $Apk).Path
$adb = Join-Path $Sdk 'platform-tools\adb.exe'
$tools = Get-ChildItem -LiteralPath (Join-Path $Sdk 'build-tools') -Directory |
    Where-Object { (Test-Path (Join-Path $_.FullName 'aapt.exe')) -and (Test-Path (Join-Path $_.FullName 'apksigner.bat')) } |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (!$tools) { throw 'Android SDK Build-Tools not found.' }
$aapt = Join-Path $tools.FullName 'aapt.exe'
$signer = Join-Path $tools.FullName 'apksigner.bat'

function ApkInfo([string]$path) {
    $badging = & $aapt dump badging $path
    if ($LASTEXITCODE -ne 0) { throw "Cannot inspect APK: $path" }
    $row = $badging | Where-Object { $_ -match '^package:' } | Select-Object -First 1
    if ($row -notmatch "^package: name='([^']+)' versionCode='([0-9]+)'") { throw 'Cannot read APK package and version.' }
    $id = $Matches[1]
    $version = [long]$Matches[2]
    $certOutput = & $signer verify --print-certs $path
    if ($LASTEXITCODE -ne 0) { throw "APK signature verification failed: $path" }
    $certs = @($certOutput | ForEach-Object {
        if ($_ -match '^\s*Signer #\d+ certificate SHA-256 digest:\s+([0-9a-fA-F]+)\s*$') {
            $Matches[1].ToLowerInvariant()
        }
    } | Sort-Object -Unique)
    if ($certs.Count -eq 0) { throw 'No signer certificate found.' }
    [pscustomobject]@{ Id = $id; Version = $version; Cert = $certs -join ',' }
}

$new = ApkInfo $Apk
if ($new.Id -cne 'io.github.Is.Dirbas') { throw 'This is not the Dirbas APK.' }
$apks = @(& $adb -s $Serial shell pm path $new.Id)
if ($LASTEXITCODE -ne 0 -or $apks.Count -ne 1 -or $apks[0] -notmatch '^package:(/\S+/base\.apk)$') {
    throw 'No single existing Dirbas APK was found. No installation attempted.'
}
$tmp = Join-Path ([IO.Path]::GetTempPath()) ("dirbas-check-" + [guid]::NewGuid() + ".apk")
try {
    & $adb -s $Serial pull $Matches[1] $tmp | Out-Host
    if ($LASTEXITCODE -ne 0) { throw 'Cannot inspect the installed APK.' }
    $old = ApkInfo $tmp
    if ($old.Id -cne $new.Id -or $old.Cert -cne $new.Cert) {
        throw 'APK package or signature differs. Do not uninstall Dirbas to make this APK install.'
    }
    if ($new.Version -lt $old.Version) { throw 'The candidate is older than the installed build.' }
    "Package and signing certificate match; versionCode $($old.Version) -> $($new.Version)."
    if (!$Install) { return }
    if (!$Backup) { throw 'Export a fresh full JSON backup and pass its path with -Backup.' }
    $file = Get-Item -LiteralPath $Backup
    if ($file.PSIsContainer -or $file.Length -gt 32MB -or $file.LastWriteTime -lt (Get-Date).AddHours(-24)) {
        throw 'Use a fresh, complete JSON backup.'
    }
    $state = Get-Content -Raw -LiteralPath $file.FullName -Encoding UTF8 | ConvertFrom-Json -ErrorAction Stop
    if ($state.schemaVersion -ne 1 -or $null -eq $state.lists -or
        @($state.lists | Where-Object { $null -eq $_.id -or $null -eq $_.words }).Count -ne 0) {
        throw 'The file does not look like a full Dirbas backup.'
    }
    if ($PSCmdlet.ShouldProcess($Serial, 'Update Dirbas in place (does not uninstall)')) {
        & $adb -s $Serial install -r $Apk
        if ($LASTEXITCODE -ne 0) { throw 'Android rejected the update. Do not uninstall the current app.' }
    }
} finally {
    if (Test-Path -LiteralPath $tmp -PathType Leaf) { Remove-Item -LiteralPath $tmp }
}
