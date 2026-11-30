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
    # npm ci deletes node_modules, including native modules that a running Vite
    # process may have loaded. Reuse a completed install for unchanged manifests.
    $dependencyStamp = Join-Path $PSScriptRoot 'frontend/node_modules/.lfs-dependencies.sha256'
    $dependencyHash = (Get-FileHash -LiteralPath frontend/package.json -Algorithm SHA256).Hash + ':' + (Get-FileHash -LiteralPath frontend/package-lock.json -Algorithm SHA256).Hash
    $dependenciesReady = (Test-Path -LiteralPath $dependencyStamp) -and
        ((Get-Content -LiteralPath $dependencyStamp -Raw).Trim() -eq $dependencyHash) -and
        (Test-Path -LiteralPath frontend/node_modules/.package-lock.json) -and
        (Test-Path -LiteralPath frontend/node_modules/.bin/tsc.cmd) -and
        (Test-Path -LiteralPath frontend/node_modules/.bin/vite.cmd)
    if (!$dependenciesReady) {
        if (Test-Path -LiteralPath $dependencyStamp) { Remove-Item -LiteralPath $dependencyStamp }
        & npm.cmd --prefix frontend ci
        if ($LASTEXITCODE) { throw 'Dependency installation failed. Stop this project''s Vite/dev server (Ctrl+C in its terminal), then retry .\start.ps1. For an existing build, use .\start.ps1 -SkipBuild.' }
        Set-Content -LiteralPath $dependencyStamp -Value $dependencyHash -Encoding Ascii
    } else {
        Write-Host 'Frontend dependencies are current; reusing node_modules.'
    }
    & npm.cmd --prefix frontend run build
    if ($LASTEXITCODE) { throw 'Client build failed.' }
    # javac resolves every parent directory when opening classpath entries.
    # A temporary drive keeps restricted profile ancestors out of those paths.
    $occupiedDrives = [System.Environment]::GetLogicalDrives()
    $gradleDrive = 90..68 | ForEach-Object { '{0}:' -f [char]$_ } |
        Where-Object { $occupiedDrives -notcontains "$_\" } | Select-Object -First 1
    if (!$gradleDrive) { throw 'No free drive letter is available for the server build.' }
    & subst.exe $gradleDrive $PSScriptRoot
    if ($LASTEXITCODE) { throw 'Could not create a temporary drive for the server build.' }
    try {
        # Gradle canonicalizes the project path, so explicitly remap the compiler
        # classpath too. The single-use daemon exits before the drive is removed.
        & .\gradlew.bat --no-daemon --gradle-user-home .tools/gradle-home -I gradle/windows-classpath.gradle "-Dlfs.buildDrive=$gradleDrive" :backend:bootJar
        $gradleExitCode = $LASTEXITCODE
    } finally {
        & subst.exe $gradleDrive /D
        if ($LASTEXITCODE) { Write-Warning "Could not remove temporary build drive $gradleDrive" }
    }
    if ($gradleExitCode) { throw 'Server build failed. See the Gradle error above.' }
}
$jar = Get-ChildItem -LiteralPath backend/build/libs -Filter '*.jar' | Where-Object Name -NotLike '*-plain.jar' | Select-Object -First 1
if (!$jar) { throw 'Build the project first (run without -SkipBuild).' }
$env:PORT = "$Port"
Write-Host "Last Fly Standing: http://localhost:$Port/"
Write-Host 'Share http://YOUR-LAN-IP:PORT/ with friends on your network. Press Ctrl+C to stop.'
& java -jar $jar.FullName
