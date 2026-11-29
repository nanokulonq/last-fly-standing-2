$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
if (!(Get-Command node -ErrorAction SilentlyContinue)) { throw 'Install Node.js 22.12+ or 24 LTS from https://nodejs.org first.' }
$toolsDirectory = Join-Path $PSScriptRoot '.tools'
New-Item -ItemType Directory -Force -Path $toolsDirectory | Out-Null
$localJdk = Get-ChildItem -LiteralPath $toolsDirectory -Directory -Filter 'jdk-25*' | Select-Object -First 1
if (!$localJdk) {
    Write-Host 'Downloading Eclipse Temurin JDK 25 into .tools (no system changes)...'
    $jdkArchive = Join-Path $toolsDirectory 'jdk.zip'
    & curl.exe -L --fail --retry 3 --max-time 1200 -o $jdkArchive 'https://api.adoptium.net/v3/binary/latest/25/ga/windows/x64/jdk/hotspot/normal/eclipse'
    if ($LASTEXITCODE) { throw 'JDK download failed.' }
    Expand-Archive -LiteralPath $jdkArchive -DestinationPath $toolsDirectory -Force
}
Write-Host 'Ready. Run .\start.ps1 to build and launch the game.'
