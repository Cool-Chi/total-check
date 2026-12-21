<#
.SYNOPSIS
    TotalCheck /goal invariant assertion script (goal-assert.ps1)

.DESCRIPTION
    Compares current branch, refs/remotes/origin, tag list, and version-file
    SHA-256 hashes against .local-plans/goal-snapshot.json. Exits non-zero on
    any mismatch. Must pass before declaring /goal complete.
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
    $snapFull = if ([System.IO.Path]::IsPathRooted($SnapshotPath)) { $SnapshotPath } else { Join-Path $repoRoot $SnapshotPath }
    if (-not (Test-Path $snapFull -PathType Leaf)) {
        Write-Host ("[ASSERT FAIL] Snapshot file not found: {0}" -f $SnapshotPath) -ForegroundColor Red
        exit 1
    }

    $snap = Get-Content -Path $snapFull -Raw -Encoding UTF8 | ConvertFrom-Json
    $failures = New-Object System.Collections.Generic.List[string]

    $curBranch = (git branch --show-current).Trim()
    if ($curBranch -ne [string]$snap.branch) {
        $failures.Add("branch changed: expected '$($snap.branch)', got '$curBranch'")
    }

    $curOriginRefs = @(git for-each-ref refs/remotes/origin --format='%(refname:short) %(objectname)' | Where-Object { $_ } | Sort-Object)
    $snapOriginRefs = @($snap.originRefs | Where-Object { $_ } | Sort-Object)
    if (($curOriginRefs -join "`n") -ne ($snapOriginRefs -join "`n")) {
        $failures.Add("refs/remotes/origin changed: expected [$($snapOriginRefs -join '; ')], got [$($curOriginRefs -join '; ')]")
    }

    $curTags = @(git for-each-ref refs/tags --format='%(refname:short) %(objectname)' | Where-Object { $_ } | Sort-Object)
    $snapTags = @($snap.tags | Where-Object { $_ } | Sort-Object)
    if (($curTags -join "`n") -ne ($snapTags -join "`n")) {
        $failures.Add("tags changed: expected [$($snapTags -join '; ')], got [$($curTags -join '; ')]")
    }

    foreach ($prop in $snap.versionFileHashes.PSObject.Properties) {
        $vf = $prop.Name
        $expectedHash = ([string]$prop.Value).ToUpperInvariant()
        $vfFull = Join-Path $repoRoot $vf
        if (-not (Test-Path $vfFull -PathType Leaf)) {
            $failures.Add("version file missing: $vf")
            continue
        }
        $actualHash = (Get-FileHash -Path $vfFull -Algorithm SHA256).Hash.ToUpperInvariant()
        if ($actualHash -ne $expectedHash) {
            $failures.Add("version file hash mismatch ($vf): expected $expectedHash, got $actualHash")
        }
    }

    if ($failures.Count -gt 0) {
        foreach ($f in $failures) {
            Write-Host ("[ASSERT FAIL] {0}" -f $f) -ForegroundColor Red
        }
        exit 1
    }

    Write-Host ("[ASSERT PASS] branch={0} | originRefs={1} | tags={2} | versionFiles=3 match" -f $curBranch, $curOriginRefs.Count, $curTags.Count) -ForegroundColor Green
    exit 0
} finally {
    Pop-Location
}
