<#
.SYNOPSIS
    TotalCheck /goal invariant snapshot recorder (goal-snapshot.ps1)

.DESCRIPTION
    Snapshots current branch, all refs/remotes/origin, tag list, and SHA-256
    hashes of version-bearing files into .local-plans/goal-snapshot.json.
#>
[CmdletBinding()]
param(
    [string]$SnapshotPath = ".local-plans/goal-snapshot.json"
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$repoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $repoRoot

try {
    $branch = (git branch --show-current).Trim()
    if (-not $branch) {
        throw "Unable to resolve current Git branch (detached HEAD?)."
    }

    $originRefs = @(git for-each-ref refs/remotes/origin --format='%(refname:short) %(objectname)' | Where-Object { $_ } | Sort-Object)
    $tags = @(git for-each-ref refs/tags --format='%(refname:short) %(objectname)' | Where-Object { $_ } | Sort-Object)

    $versionFiles = @(
        "app/build.gradle.kts",
        "PROJECT_STATE.md",
        "CHANGELOG.md"
    )
    $hashes = [ordered]@{}
    foreach ($vf in $versionFiles) {
        $fullPath = Join-Path $repoRoot $vf
        if (-not (Test-Path $fullPath -PathType Leaf)) {
            throw "Missing version file: $vf"
        }
        $hashes[$vf] = (Get-FileHash -Path $fullPath -Algorithm SHA256).Hash.ToUpperInvariant()
    }

    $outPath = if ([System.IO.Path]::IsPathRooted($SnapshotPath)) { $SnapshotPath } else { Join-Path $repoRoot $SnapshotPath }
    $outDir = Split-Path -Parent $outPath
    if (-not (Test-Path $outDir)) {
        New-Item -ItemType Directory -Force -Path $outDir | Out-Null
    }

    $snapshot = [ordered]@{
        createdAt         = (Get-Date).ToString("o")
        branch            = $branch
        originRefs        = $originRefs
        tags              = $tags
        versionFileHashes = $hashes
    }
    $json = $snapshot | ConvertTo-Json -Depth 4
    [System.IO.File]::WriteAllText($outPath, $json, [System.Text.UTF8Encoding]::new($false))

    Write-Host ("[SNAPSHOT] Saved -> {0} (branch={1}, originRefs={2}, tags={3})" -f $SnapshotPath, $branch, $originRefs.Count, $tags.Count) -ForegroundColor Green
    exit 0
} finally {
    Pop-Location
}
