# Build from the 1.21.1 branch. Only -Install changes a game instance.
param([switch]$Install, [switch]$AssembleOnly, [string]$StandaloneSdkZip,
      [string]$CowSdkJar, [string]$CowSdkDll, [switch]$Offline)
$ErrorActionPreference = 'Stop'
$local = Join-Path $PSScriptRoot 'local.ps1'
if (Test-Path -LiteralPath $local) { . $local }
if (!$env:JAVA_HOME) { throw 'Set JAVA_HOME to a JDK 21 directory.' }
if ($env:ACTIVERAGDOLL_GRADLE_HOME) { $env:GRADLE_USER_HOME = $env:ACTIVERAGDOLL_GRADLE_HOME }
if ($Install -and !$env:ACTIVERAGDOLL_NEOFORGE_MODS) { throw 'Set ACTIVERAGDOLL_NEOFORGE_MODS to your NeoForge 1.21.1 mods directory.' }
$root = Split-Path -Parent $PSScriptRoot
$tasks = @('assemble', 'verifyPublicJar', '--console=plain')
if (!$AssembleOnly) { $tasks += @('test','verifyPhysics') }
if ($Offline) { $tasks += '--offline' }
if ($CowSdkJar) { $tasks += "-PcowSdkJar=$((Resolve-Path -LiteralPath $CowSdkJar).Path)" }
if ($CowSdkDll) { $tasks += "-PcowSdkDll=$((Resolve-Path -LiteralPath $CowSdkDll).Path)" }
if ($StandaloneSdkZip) { $tasks += "-PstandaloneSdkZip=$((Resolve-Path -LiteralPath $StandaloneSdkZip).Path)" }
Push-Location -LiteralPath $root
try {
    & .\gradlew.bat @tasks
    if ($LASTEXITCODE -ne 0) { throw "NeoForge build failed ($LASTEXITCODE)" }
    $props = ConvertFrom-StringData (Get-Content -Raw -LiteralPath 'neoforge\gradle.properties')
    $name = "$($props.archives_base_name)-$($props.minecraft_version)-$($props.mod_version).jar"
    $jar = Get-Item -LiteralPath (Join-Path $root "neoforge\build\libs\$name")
    Write-Output $jar.FullName
    if ($Install) {
        & (Join-Path $PSScriptRoot 'install-neoforge.ps1') -JarPath $jar.FullName -ModsDirectory $env:ACTIVERAGDOLL_NEOFORGE_MODS
    }
} finally { Pop-Location }
