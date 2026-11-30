param([int]$Port = 8090, [switch]$SkipBuild)
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
$localJdk = Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot '.tools') -Directory -Filter 'jdk-25*' -ErrorAction SilentlyContinue | Select-Object -First 1
if ($localJdk) {
    $env:JAVA_HOME = $localJdk.FullName
    $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
}
# Java writes its version to stderr even on success. Capture it directly so
# Windows PowerShell 5.1 does not turn it into a terminating NativeCommandError.
$javaInfo = New-Object System.Diagnostics.ProcessStartInfo
$javaInfo.FileName = (Get-Command java -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
$javaInfo.Arguments = '-version'
$javaInfo.UseShellExecute = $false
$javaInfo.RedirectStandardOutput = $true
$javaInfo.RedirectStandardError = $true
$javaInfo.CreateNoWindow = $true
$javaProcess = [System.Diagnostics.Process]::Start($javaInfo)
try {
    $javaVersion = $javaProcess.StandardOutput.ReadToEnd() + $javaProcess.StandardError.ReadToEnd()
    $javaProcess.WaitForExit()
    $javaExitCode = $javaProcess.ExitCode
} finally {
    $javaProcess.Dispose()
}
if ($javaExitCode -ne 0 -or $javaVersion -notmatch 'version "25[.\"]') { throw 'Java 25 is required. Install a JDK 25 and set JAVA_HOME, or run .\setup.ps1.' }
if (!$SkipBuild) {
    & npm.cmd --prefix frontend ci
    if ($LASTEXITCODE) { throw 'Dependency installation failed.' }
    & npm.cmd --prefix frontend run build
    if ($LASTEXITCODE) { throw 'Client build failed.' }
    & .\gradlew.bat --gradle-user-home .tools/gradle-home :backend:bootJar
    if ($LASTEXITCODE) { throw 'Server build failed.' }
}
$jar = Get-ChildItem -LiteralPath backend/build/libs -Filter '*.jar' | Where-Object Name -NotLike '*-plain.jar' | Select-Object -First 1
if (!$jar) { throw 'Build the project first (run without -SkipBuild).' }
$env:PORT = "$Port"
Write-Host "Last Fly Standing: http://localhost:$Port/"
Write-Host 'Share http://YOUR-LAN-IP:PORT/ with friends on your network. Press Ctrl+C to stop.'
& java -jar $jar.FullName
