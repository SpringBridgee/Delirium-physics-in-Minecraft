param([string]$ConfigDir)
$ErrorActionPreference = 'Stop'
$project = Join-Path (Split-Path -Parent $PSScriptRoot) 'forge'
if (!$ConfigDir) { $ConfigDir = Join-Path $project 'run/config/activeragdoll' }
$config = (Resolve-Path -LiteralPath $ConfigDir).Path
$fixture = Join-Path $project 'build/persistence-acceptance'
$targetConfig = Join-Path $fixture 'config/activeragdoll'
New-Item -ItemType Directory -Force -Path $targetConfig | Out-Null
Get-ChildItem -LiteralPath $config | ForEach-Object { Copy-Item -LiteralPath $_.FullName -Destination $targetConfig -Recurse -Force }
Set-Content -LiteralPath (Join-Path $fixture 'eula.txt') -Encoding ascii -Value 'eula=true'
@(
    'server-ip=127.0.0.1', 'server-port=25575', 'online-mode=false',
    'level-name=acceptance-world', 'level-type=minecraft:flat',
    'generate-structures=false', 'view-distance=2', 'simulation-distance=2',
    'max-tick-time=120000'
) | Set-Content -LiteralPath (Join-Path $fixture 'server.properties') -Encoding ascii
Push-Location -LiteralPath $project
try {
    foreach ($stage in @('write','read')) {
        $marker = if ($stage -eq 'write') { 'acceptance-write.passed' } else { 'acceptance-restart-and-chunk-reload.passed' }
        foreach ($file in @($marker,'acceptance.failed')) {
            $path = Join-Path $fixture $file
            if (Test-Path -LiteralPath $path) { Remove-Item -LiteralPath $path }
        }
        & ./gradlew.bat --offline "-PpersistenceAcceptance=$stage" runServer *> "integration-persistence-$stage.log"
        if ($LASTEXITCODE -ne 0 -or !(Test-Path -LiteralPath (Join-Path $fixture $marker)) -or
            (Test-Path -LiteralPath (Join-Path $fixture 'acceptance.failed'))) {
            throw "Persistence $stage failed; inspect integration-persistence-$stage.log"
        }
    }
} finally { Pop-Location }
