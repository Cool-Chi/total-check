<#
.SYNOPSIS
    雙 Remote 無關歷史白名單安全回流腳本 (sync_from_aistudio.ps1)

.DESCRIPTION
    從獨立的 AI Studio GitHub Remote (預設 aistudio/main) 抓取最新樹狀快照，
    透過 `git diff --name-status --no-renames HEAD "$Remote/$Branch"` 進行無關歷史樹狀比對
    （嚴格禁止使用 `...` 三點比較或 `git merge`），並僅將白名單內狀態為 A (新增) 或 M (修改)
    的檔案透過 `git restore --source="$Remote/$Branch" --worktree -- <files>` 增量拉回本地工作區。

.PARAMETER Remote
    AI Studio 綁定之 Git Remote 名稱（預設 "aistudio"）。

.PARAMETER Branch
    遠端分支名稱（預設 "main"）。

.PARAMETER IncludeGradle
    開關參數；傳入時才額外將 `app/build.gradle.kts` 與 `gradle/libs.versions.toml` 納入白名單。

.PARAMETER Force
    開關參數；預設於本地有未提交變更（髒工作區）時拒絕執行以保護本地修改，傳入 `-Force` 才允許覆寫工作區。
#>
[CmdletBinding()]
param(
    [string]$Remote = "aistudio",
    [string]$Branch = "main",
    [switch]$IncludeGradle,
    [switch]$Force
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$remoteRef = "$Remote/$Branch"

Write-Host "============================================================" -ForegroundColor Cyan
Write-Host " [1/5] 檢查本地工作區狀態並執行 git fetch $Remote $Branch ..." -ForegroundColor Cyan
Write-Host "============================================================" -ForegroundColor Cyan

$dirtyLines = @(git status --porcelain)
if ($dirtyLines.Count -gt 0 -and -not $Force) {
    Write-Host "  [阻斷] 偵測到本地工作區尚有未提交的變更：" -ForegroundColor Red
    foreach ($d in $dirtyLines) {
        Write-Host ("    {0}" -f $d) -ForegroundColor Yellow
    }
    Write-Error "為防止覆蓋本地未提交修改，已中止同步。請先 commit / stash，或明確傳入 -Force 參數強制覆寫。"
    exit 1
}

$remotes = @(git remote)
if ($remotes -notcontains $Remote) {
    Write-Error "找不到名為 '$Remote' 的 Git Remote。目前掛載的 Remote: $($remotes -join ', ')"
    exit 1
}

git fetch $Remote $Branch
if ($LASTEXITCODE -ne 0) {
    Write-Error "git fetch $Remote $Branch 失敗 (ExitCode: $LASTEXITCODE)。"
    exit $LASTEXITCODE
}

# 絕對禁區（無論任何參數皆嚴禁覆寫或觸碰）
$hardBlockedExact = @(
    "keystore.properties",
    "local.properties"
)

function Test-IsHardBlocked {
    param([string]$Path)
    $norm = $Path.Replace('\', '/').TrimStart('/')
    if ($norm -in $hardBlockedExact) { return $true }
    if ($norm.StartsWith(".git/") -or $norm -eq ".git") { return $true }
    if ($norm -match '\.(jks|keystore|p12|pepk)$') { return $true }
    return $false
}

function Test-IsWhitelisted {
    param([string]$Path)
    $norm = $Path.Replace('\', '/').TrimStart('/')
    if (Test-IsHardBlocked -Path $norm) { return $false }

    if ($norm.StartsWith("app/src/")) { return $true }
    if ($norm.StartsWith("docs/archive/")) { return $false }
    if ($norm.StartsWith("docs/")) { return $true }
    if ($norm -in @("AGENTS.md", "PROJECT_STATE.md")) { return $true }

    if ($IncludeGradle -and ($norm -in @("app/build.gradle.kts", "gradle/libs.versions.toml"))) {
        return $true
    }
    return $false
}

Write-Host ""
Write-Host "============================================================" -ForegroundColor Cyan
Write-Host " [2/5] 無關歷史樹狀比對: git diff --name-status HEAD $remoteRef" -ForegroundColor Cyan
Write-Host "============================================================" -ForegroundColor Cyan

$rawDiffLines = @(git -c core.quotepath=false diff --name-status --no-renames HEAD "$remoteRef")
if ($LASTEXITCODE -ne 0) {
    Write-Error "git diff --name-status HEAD $remoteRef 執行失敗。"
    exit $LASTEXITCODE
}

$whitelistedPullFiles = New-Object System.Collections.Generic.List[string]
$whitelistedDeletedFiles = New-Object System.Collections.Generic.List[string]
$nonWhitelistedEntries = New-Object System.Collections.Generic.List[string]

foreach ($line in $rawDiffLines) {
    if ([string]::IsNullOrWhiteSpace($line)) { continue }
    $parts = $line -split "`t", 2
    if ($parts.Count -lt 2) { continue }

    $status = $parts[0].Trim()
    $filePath = $parts[1].Trim().Replace('\', '/')
    $statusCode = $status.Substring(0, 1).ToUpperInvariant()

    if (Test-IsWhitelisted -Path $filePath) {
        switch ($statusCode) {
            "A" {
                Write-Host ("  [白名單-新增] {0}`t{1}" -f $status, $filePath) -ForegroundColor Green
                $whitelistedPullFiles.Add($filePath)
            }
            "M" {
                Write-Host ("  [白名單-修改] {0}`t{1}" -f $status, $filePath) -ForegroundColor Yellow
                $whitelistedPullFiles.Add($filePath)
            }
            "D" {
                Write-Host ("  [白名單-遠端缺失/刪除] {0}`t{1}" -f $status, $filePath) -ForegroundColor Magenta
                $whitelistedDeletedFiles.Add($filePath)
            }
            default {
                Write-Host ("  [白名單-其他({0})] {1}" -f $status, $filePath) -ForegroundColor Gray
            }
        }
    } else {
        $nonWhitelistedEntries.Add("$status`t$filePath")
    }
}

if ($nonWhitelistedEntries.Count -gt 0) {
    Write-Host ""
    Write-Host "  [非白名單差異檔案（已自動攔截排除，如雲端沙盒產物或本機設定）]:" -ForegroundColor DarkYellow
    foreach ($entry in $nonWhitelistedEntries) {
        Write-Host ("    [已略過] {0}" -f $entry) -ForegroundColor DarkGray
    }
}

Write-Host ""
Write-Host "============================================================" -ForegroundColor Cyan
Write-Host " [3/5] 白名單增量拉取 (僅 A / M 檔案)" -ForegroundColor Cyan
Write-Host "============================================================" -ForegroundColor Cyan

if ($whitelistedPullFiles.Count -eq 0) {
    Write-Host "  無任何白名單新增 (A) 或修改 (M) 檔案需要拉取。" -ForegroundColor Green
} else {
    Write-Host ("  準備自 {0} 拉取 {1} 個白名單檔案（僅更新工作區 --worktree，不自動 stage）..." -f $remoteRef, $whitelistedPullFiles.Count) -ForegroundColor Cyan
    # 分批執行 git restore --source="$remoteRef" --worktree -- <files> 防止命令列過長且避免污染暫存區
    $batchSize = 40
    for ($i = 0; $i -lt $whitelistedPullFiles.Count; $i += $batchSize) {
        $end = [Math]::Min($i + $batchSize - 1, $whitelistedPullFiles.Count - 1)
        $batch = $whitelistedPullFiles[$i..$end]
        git restore --source="$remoteRef" --worktree -- @batch
        if ($LASTEXITCODE -ne 0) {
            Write-Error "git restore --source=$remoteRef --worktree 失敗。"
            exit $LASTEXITCODE
        }
    }
    Write-Host ("  已成功將 {0} 個白名單檔案拉回本地工作區！" -f $whitelistedPullFiles.Count) -ForegroundColor Green
}

Write-Host ""
Write-Host "============================================================" -ForegroundColor Cyan
Write-Host " [4/5] 遠端刪除 (D) 狀態安全檢查（不自動刪除）" -ForegroundColor Cyan
Write-Host "============================================================" -ForegroundColor Cyan

if ($whitelistedDeletedFiles.Count -eq 0) {
    Write-Host "  白名單內無遠端刪除 (D) 之檔案。" -ForegroundColor Green
} else {
    Write-Host "  [注意] 以下白名單檔案於遠端 ($remoteRef) 為 D（不存在或已刪除）狀態：" -ForegroundColor Magenta
    Write-Host "         為保護本地檔案安全，腳本未自動刪除，請人工確認是否需要移除：" -ForegroundColor Magenta
    foreach ($delFile in $whitelistedDeletedFiles) {
        Write-Host ("    - {0}" -f $delFile) -ForegroundColor Magenta
    }
}

Write-Host ""
Write-Host "============================================================" -ForegroundColor Cyan
Write-Host " [5/5] 本地工作區狀態摘要 (git status -s & git diff --stat)" -ForegroundColor Cyan
Write-Host "============================================================" -ForegroundColor Cyan

Write-Host "--- git status -s ---" -ForegroundColor Yellow
git status -s

Write-Host ""
Write-Host "--- git diff --stat ---" -ForegroundColor Yellow
git diff --stat
