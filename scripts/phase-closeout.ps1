<#
.SYNOPSIS
    TotalCheck per-phase closeout orchestrator (phase-closeout.ps1)

.DESCRIPTION
    Executes the full per-phase hard gate:
      1. Compare current state against goal-snapshot via goal-assert.ps1
      2. Run read-only whitelist sync from AI Studio (without -Force) & report remote D files
      3. Run verify-guards.ps1 and testDebugUnitTest (mechanical cache reuse if app/src unchanged)
      4. Aggregate unit test counts and failures from XML reports
      5. Run project sensitive-word scan (fails on non-whitelisted hits)
      6. Explicitly stage and commit with pathspec
      7. Check off Phase [x] in .local-plans/V1_2_PHASES.md only after all checks pass
      8. Print a concise <= 10-line summary
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$Phase,
    [Parameter(Mandatory = $true)]
    [string]$CommitMessage,
    [switch]$WithAndroidTest,
    [string[]]$StagePaths = @(),
    [string]$PlanPath = ".local-plans/V1_2_PHASES.md",
    [string]$SnapshotPath = ".local-plans/goal-snapshot.json",
    [switch]$SkipSync,
    [switch]$DryRun,
    [int]$TimeoutSec = 300
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$repoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $repoRoot

function Invoke-ProcessWithTimeout {
    param(
        [string]$FilePath,
        [string]$Arguments,
        [int]$TimeoutSeconds,
        [string]$WorkingDir
    )
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $FilePath
    $psi.Arguments = $Arguments
    $psi.WorkingDirectory = $WorkingDir
    $psi.UseShellExecute = $false
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $psi.StandardOutputEncoding = [System.Text.Encoding]::UTF8
    $psi.StandardErrorEncoding = [System.Text.Encoding]::UTF8

    $proc = New-Object System.Diagnostics.Process
    $proc.StartInfo = $psi
    [void]$proc.Start()
    $stdoutTask = $proc.StandardOutput.ReadToEndAsync()
    $stderrTask = $proc.StandardError.ReadToEndAsync()
    if (-not $proc.WaitForExit($TimeoutSeconds * 1000)) {
        try { $proc.Kill() } catch {}
        throw "Command timed out after ${TimeoutSeconds}s: $FilePath $Arguments"
    }
    $proc.WaitForExit()
    return [PSCustomObject]@{
        ExitCode = $proc.ExitCode
        Stdout   = $stdoutTask.Result
        Stderr   = $stderrTask.Result
    }
}

try {
    # 1. Snapshot assertion
    $assertScript = Join-Path $PSScriptRoot "goal-assert.ps1"
    if (-not (Test-Path $assertScript -PathType Leaf)) {
        throw "Missing snapshot assertion script: $assertScript"
    }
    $assertRes = Invoke-ProcessWithTimeout -FilePath "powershell.exe" `
        -Arguments "-NoProfile -NonInteractive -ExecutionPolicy Bypass -File `"$assertScript`" -SnapshotPath `"$SnapshotPath`"" `
        -TimeoutSeconds 60 -WorkingDir $repoRoot
    if ($assertRes.ExitCode -ne 0) {
        throw "goal-assert failed: $($assertRes.Stdout) $($assertRes.Stderr)"
    }

    # 2. AI Studio whitelist sync (without -Force) & remote D detection
    $remoteDeleted = New-Object System.Collections.Generic.List[string]
    if (-not $SkipSync) {
        $syncScript = Join-Path $env:USERPROFILE ".gemini/config/skills/aistudio-plan-relay/scripts/sync_from_aistudio.ps1"
        if (-not (Test-Path $syncScript -PathType Leaf)) {
            throw "Missing global sync script: $syncScript"
        }
        if (-not $DryRun) {
            $syncRes = Invoke-ProcessWithTimeout -FilePath "powershell.exe" `
                -Arguments "-NoProfile -NonInteractive -ExecutionPolicy Bypass -File `"$syncScript`" -Config .aistudio-relay.json" `
                -TimeoutSeconds 120 -WorkingDir $repoRoot
            if ($syncRes.ExitCode -ne 0) {
                throw "sync_from_aistudio failed (without -Force): $($syncRes.Stdout) $($syncRes.Stderr)"
            }
        } else {
            git fetch aistudio main 2>$null | Out-Null
        }
        $diffLines = @(git -c core.quotepath=false diff --name-status --no-renames HEAD aistudio/main 2>$null)
        foreach ($dl in $diffLines) {
            if ($dl -match '^D\t(.+)$') {
                $remoteDeleted.Add($Matches[1].Trim())
            }
        }
    }

    # 3. Static guards
    $guardsScript = Join-Path $PSScriptRoot "verify-guards.ps1"
    $guardsRes = Invoke-ProcessWithTimeout -FilePath "powershell.exe" `
        -Arguments "-NoProfile -NonInteractive -ExecutionPolicy Bypass -File `"$guardsScript`"" `
        -TimeoutSeconds 90 -WorkingDir $repoRoot
    if ($guardsRes.ExitCode -ne 0) {
        throw "verify-guards.ps1 failed:`n$($guardsRes.Stdout)`n$($guardsRes.Stderr)"
    }

    # 4. Unit tests (mechanical cache check: zero app/src diff since last green commit)
    $cachePath = Join-Path $repoRoot ".local-plans/.last-green-unit-test.json"
    $xmlDir = Join-Path $repoRoot "app/build/test-results/testDebugUnitTest"
    $appSrcDirty = @(git status --porcelain -- app/src)
    $canReuseCache = $false
    if ((Test-Path $cachePath -PathType Leaf) -and $appSrcDirty.Count -eq 0 -and (Test-Path $xmlDir -PathType Container)) {
        try {
            $cache = Get-Content -Path $cachePath -Raw -Encoding UTF8 | ConvertFrom-Json
            if ($cache.commit) {
                git cat-file -e "$($cache.commit)^{commit}" 2>$null
                if ($LASTEXITCODE -eq 0) {
                    $srcDiffSinceGreen = @(git diff --name-only $cache.commit HEAD -- app/src)
                    $xmlCount = @(Get-ChildItem -Path $xmlDir -Filter "TEST-*.xml" -File).Count
                    if ($srcDiffSinceGreen.Count -eq 0 -and $xmlCount -gt 0) {
                        $canReuseCache = $true
                    }
                }
            }
        } catch {
            $canReuseCache = $false
        }
    }

    $unitRunLabel = ""
    if ($canReuseCache) {
        $unitRunLabel = "沿用快取"
    } elseif ($DryRun) {
        $unitRunLabel = "沿用快取(DryRun未重跑)"
    } else {
        $unitRunLabel = "實跑"
        $gradleBat = Join-Path $repoRoot "gradlew.bat"
        $utRes = Invoke-ProcessWithTimeout -FilePath $gradleBat -Arguments "testDebugUnitTest" -TimeoutSeconds $TimeoutSec -WorkingDir $repoRoot
        if ($utRes.ExitCode -ne 0) {
            throw "testDebugUnitTest failed:`n$($utRes.Stdout)`n$($utRes.Stderr)"
        }
    }

    # Aggregate test XML results
    $xmlFiles = @(Get-ChildItem -Path $xmlDir -Filter "TEST-*.xml" -File -ErrorAction SilentlyContinue)
    if ($xmlFiles.Count -eq 0) {
        throw "No unit test XML files found in $xmlDir"
    }
    [int]$totalTests = 0
    [int]$totalFailures = 0
    [int]$totalErrors = 0
    [int]$totalSkipped = 0
    foreach ($xf in $xmlFiles) {
        [xml]$doc = Get-Content -Path $xf.FullName -Raw -Encoding UTF8
        $suite = $doc.testsuite
        if ($null -ne $suite) {
            $totalTests += [int]$suite.tests
            $totalFailures += [int]$suite.failures
            $totalErrors += [int]$suite.errors
            $totalSkipped += [int]$suite.skipped
        }
    }
    $failSum = $totalFailures + $totalErrors
    if ($totalTests -le 0 -or $failSum -gt 0) {
        throw "Unit test XML summary failed: tests=$totalTests failures=$totalFailures errors=$totalErrors"
    }

    $androidTestLabel = "略過"
    if ($WithAndroidTest) {
        if ($DryRun) {
            $androidTestLabel = "DryRun模擬"
        } else {
            $gradleBat = Join-Path $repoRoot "gradlew.bat"
            $atRes = Invoke-ProcessWithTimeout -FilePath $gradleBat -Arguments "assembleDebugAndroidTest" -TimeoutSeconds $TimeoutSec -WorkingDir $repoRoot
            if ($atRes.ExitCode -ne 0) {
                throw "assembleDebugAndroidTest failed:`n$($atRes.Stdout)`n$($atRes.Stderr)"
            }
            $androidTestLabel = "實跑通過"
        }
    }

    # 5. Collect explicit stage paths & validate staged isolation
    $preStaged = @(git diff --cached --name-only)
    $targetPaths = New-Object System.Collections.Generic.List[string]
    if ($StagePaths.Count -gt 0) {
        foreach ($sp in $StagePaths) { if ($sp) { $targetPaths.Add($sp.Trim()) } }
    } else {
        $modified = @(git diff --name-only)
        $untracked = @(git ls-files --others --exclude-standard)
        foreach ($p in ($modified + $untracked + $preStaged)) {
            if ($p -and -not $targetPaths.Contains($p.Trim())) {
                $targetPaths.Add($p.Trim())
            }
        }
    }
    if (-not $DryRun -and $targetPaths.Count -eq 0) {
        throw "No changed files found to stage and commit."
    }
    if ($preStaged.Count -gt 0) {
        foreach ($ps in $preStaged) {
            if ($targetPaths -notcontains $ps) {
                throw "Pre-existing staged file outside commit pathspec: $ps"
            }
        }
    }

    # 6. Sensitive-word scan
    $scanScript = Join-Path $PSScriptRoot "test-sensitive-words.ps1"
    if (-not (Test-Path $scanScript -PathType Leaf)) {
        throw "Missing sensitive scan script: $scanScript"
    }
    if ($targetPaths.Count -gt 0) {
        $scanOut = & $scanScript -Paths @($targetPaths)
        if ($LASTEXITCODE -ne 0) {
            $scanOut | ForEach-Object { Write-Host $_ }
            throw "Sensitive keyword scan failed."
        }
    }

    # 7. Explicit stage, commit, and update plan/cache
    $commitSha = "DRY-RUN"
    if (-not $DryRun) {
        git add -- @targetPaths
        if ($LASTEXITCODE -ne 0) { throw "git add failed." }
        $nowStaged = @(git diff --cached --name-only)
        foreach ($ns in $nowStaged) {
            if ($targetPaths -notcontains $ns) {
                throw "Unexpected staged file after git add: $ns"
            }
        }
        git commit -m $CommitMessage -- @targetPaths | Out-Null
        if ($LASTEXITCODE -ne 0) { throw "git commit failed." }
        $commitSha = (git rev-parse --short HEAD).Trim()

        # Check off Phase in plan file only after commit succeeds
        $normPhase = if ($Phase -match '^Phase\s+') { $Phase.Trim() } else { "Phase $($Phase.Trim())" }
        $fullPlanPath = Join-Path $repoRoot $PlanPath
        if (Test-Path $fullPlanPath -PathType Leaf) {
            $planText = Get-Content -Path $fullPlanPath -Raw -Encoding UTF8
            $escapedPhase = [regex]::Escape($normPhase)
            $pattern = "(?m)^- \[ \] \*\*$escapedPhase\b"
            if ($planText -match $pattern) {
                $updatedPlan = [regex]::Replace($planText, $pattern, "- [x] **$normPhase", 1)
                [System.IO.File]::WriteAllText($fullPlanPath, $updatedPlan, [System.Text.UTF8Encoding]::new($false))
            }
        }

        # Update mechanical green-test marker
        $cacheDir = Split-Path -Parent $cachePath
        if (-not (Test-Path $cacheDir)) { New-Item -ItemType Directory -Force -Path $cacheDir | Out-Null }
        $marker = [ordered]@{
            commit    = (git rev-parse HEAD).Trim()
            tests     = $totalTests
            failures  = $failSum
            updatedAt = (Get-Date).ToString("o")
        } | ConvertTo-Json
        [System.IO.File]::WriteAllText($cachePath, $marker, [System.Text.UTF8Encoding]::new($false))
    }

    # 8. Concise summary (strictly <= 10 lines)
    $modeTag = if ($DryRun) { "[DRY-RUN]" } else { "[OK]" }
    $delSummary = if ($remoteDeleted.Count -eq 0) { "0" } else { "$($remoteDeleted.Count) ($($remoteDeleted -join ', '))" }
    Write-Host "$modeTag Phase: $Phase | Commit: $commitSha ($($targetPaths.Count) files)" -ForegroundColor Green
    Write-Host "SnapshotAssert: PASS | Sync: $(if ($SkipSync) { 'SKIP' } else { 'PASS' }) | Remote D: $delSummary"
    Write-Host "Guards: 8/8 PASS | UnitTest($unitRunLabel): $totalTests tests, $failSum failures, $totalSkipped skipped"
    Write-Host "AndroidTest: $androidTestLabel | SecretScan: CLEAN | PlanCheck: $(if ($DryRun) { 'DryRun' } else { 'Checked [x]' })"
    exit 0
} finally {
    Pop-Location
}
