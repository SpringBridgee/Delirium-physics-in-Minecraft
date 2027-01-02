param(
    [Parameter(Mandatory = $true, Position = 0)]
    [string] $OtherRoot
)

$ErrorActionPreference = 'Stop'
$core = 'src/main/java/dev/ragdoll'
$loaderPackage = "$core/forge"
$roots = @{}
foreach ($root in @((Split-Path -Parent $PSScriptRoot), (Get-Item -LiteralPath $OtherRoot).FullName)) {
    $loaders = @('forge', 'neoforge' | Where-Object { Test-Path -LiteralPath "$root/$_/$loaderPackage" -PathType Container })
    if ($loaders.Count -ne 1 -or $roots.ContainsKey($loaders[0])) {
        throw "Expected one Forge and one NeoForge worktree. Check $root"
    }
    $roots[$loaders[0]] = $root
}

# The SDK bindings and body commands currently differ between platforms.
$platformSpecific = @('nm/NmLib.java', 'nm/NmBody.java')
$coreFiles = @('entity/PoseSource.java') + $platformSpecific
foreach ($root in $roots.Values) {
    foreach ($dir in 'nm', 'physics', 'pose') {
        $base = Get-Item -LiteralPath "$root/$core/$dir"
        $coreFiles += Get-ChildItem -LiteralPath $base.FullName -File -Filter '*.java' -Recurse |
            ForEach-Object { "$dir/" + $_.FullName.Substring($base.FullName.Length + 1).Replace('\', '/') }
    }
}
$coreFiles = @($coreFiles | Sort-Object -CaseSensitive -Unique)
$helpers = @(
    'body/AnimationFrames.java', 'body/BloodRunoff.java', 'body/BodyIO.java',
    'body/CombatMotion.java', 'body/CorpseSteps.java', 'body/DropWorld.java',
    'body/GunHits.java', 'body/GunImpact.java', 'body/ImpactMaterial.java',
    'body/ImpactWounds.java', 'body/ItemVolume.java', 'body/PhysicsExecutor.java', 'body/PoseUpdates.java',
    'body/ResidentMotion.java', 'body/SuspendedPose.java',
    'client/ClientBodies.java', 'client/RunPose.java', 'client/WaterBloodFade.java'
)

function Compare-SourcePair($relativePath, $forgeDir, $neoDir, [switch] $CoreFile) {
    $files = @("$forgeDir/$relativePath", "$neoDir/$relativePath")
    $sources = @()
    foreach ($file in $files) {
        if (!(Test-Path -LiteralPath $file -PathType Leaf)) {
            "Missing file: $file"
            continue
        }
        $text = [IO.File]::ReadAllText($file).Replace("`r`n", "`n")
        if ($CoreFile -and $text -match '\b(net\.(minecraft|minecraftforge|neoforged|fabricmc)|dev\.ragdoll\.(forge|fabric)|com\.mojang\.blaze3d)\.') {
            "Platform reference in core: $file ($($Matches[0]))"
        }
        $sources += $text
    }
    if ($sources.Count -eq 2 -and $relativePath -cnotin $platformSpecific -and
        ![string]::Equals($sources[0], $sources[1], [StringComparison]::Ordinal)) {
        "Sources differ: $relativePath"
    }
}

$issues = @(
    Compare-SourcePair 'tools/check-shared-sources.ps1' $roots.forge $roots.neoforge
    foreach ($path in $coreFiles) {
        Compare-SourcePair $path "$($roots.forge)/$core" "$($roots.neoforge)/$core" -CoreFile
    }
    foreach ($path in $helpers) {
        Compare-SourcePair $path "$($roots.forge)/forge/$loaderPackage" "$($roots.neoforge)/neoforge/$loaderPackage"
    }
)
if ($issues.Count) {
    throw ($issues -join [Environment]::NewLine)
}
Write-Output "Shared source check passed: $($coreFiles.Count) core files ($($platformSpecific.Count) allowed to differ), $($helpers.Count) helpers and the check script."
