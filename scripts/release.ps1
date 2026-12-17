<#
.SYNOPSIS
    TotalCheck 半自動發版腳本 (release.ps1)

.DESCRIPTION
    固化 docs/PLAYBOOKS.md SOP 5 之機械步驟：
      1. 前置檢查（分支、versionCode 嚴格遞增、重用 verify-guards.ps1 檢查版號與 CHANGELOG）
      2. 完整驗證矩陣（verify-guards.ps1 + cleanTestDebugUnitTest testDebugUnitTest）
      3. 敏感字掃描與顯式路徑原子提交
      4. 分級分支合併（--no-ff）與 Annotated Tag
      5. 互動確認後兩段式推送 origin（絕不自動 push）
      6. 簽章 Release APK 建置、更名與 Google Drive 上傳輪替（僅保留最新 3 份）

    預設為 DryRun 模式（僅唯讀檢查與印出預計執行指令）；須明確傳入 -Execute 才實際執行寫入與發佈。
#>
[CmdletBinding()]
param(
    [switch]$Execute,
    [string[]]$StagePaths = @(),
    [string]$CommitMessage = "",
    [string]$TagMessage = "",
    [string]$DriveFolderId = "",
    [switch]$SkipPush,
    [switch]$SkipDrive
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$repoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $repoRoot

function Write-StepHeader {
    param([string]$Title)
    Write-Host ""
    Write-Host "=== $Title ===" -ForegroundColor Cyan
}

function Invoke-CheckedCommand {
    param(
        [string]$Description,
        [scriptblock]$Action
    )
    if (-not $Execute) {
        Write-Host "[DRY-RUN] $Description" -ForegroundColor Yellow
        return
    }
    Write-Host "[EXEC] $Description" -ForegroundColor Green
    & $Action
    if ($LASTEXITCODE -ne 0) {
        throw "步驟失敗 (ExitCode=$LASTEXITCODE): $Description"
    }
}

try {
    $isDryRun = (-not $Execute)
    if ($isDryRun) {
        Write-Host "[MODE] DRY-RUN（僅唯讀檢查與預覽，不會變更 Git、建置或 Drive 狀態；加入 -Execute 才實際執行）" -ForegroundColor Yellow
    } else {
        Write-Host "[MODE] EXECUTE（實際發版模式）" -ForegroundColor Green
    }

    # ------------------------------------------------------------
    # Step 1: 前置檢查（分支、版號與 Guard 1-8）
    # ------------------------------------------------------------
    Write-StepHeader "Step 1: 前置檢查與靜態守門"

    $currentBranch = (git branch --show-current).Trim()
    if (-not $currentBranch) {
        throw "無法取得目前 Git 分支（可能處於 detached HEAD）。"
    }
    $validBranch = ($currentBranch -eq "main") -or ($currentBranch -match '^(feat|fix|refactor)/v\d+\.\d+')
    if (-not $validBranch) {
        throw "目前分支 '$currentBranch' 不符合 AGENTS.md §6.3 分級分支命名（main / feat/vX.Y-* / fix/vX.Y-* / refactor/vX.Y-*）。"
    }
    Write-Host "目前分支: $currentBranch"

    # 解析 app/build.gradle.kts versionName 與 versionCode
    $gradlePath = Join-Path $repoRoot "app/build.gradle.kts"
    $gradleText = Get-Content -Path $gradlePath -Raw -Encoding UTF8
    if ($gradleText -notmatch 'versionName\s*=\s*"([^"]+)"') {
        throw "app/build.gradle.kts 找不到 versionName。"
    }
    $versionName = $Matches[1]
    if ($gradleText -notmatch 'versionCode\s*=\s*(\d+)') {
        throw "app/build.gradle.kts 找不到 versionCode。"
    }
    $versionCode = [int]$Matches[1]

    # 檢查 versionCode 是否嚴格大於上一個 Tag
    $prevTag = $null
    try {
        $prevTag = (git describe --tags --abbrev=0 2>$null)
        if ($LASTEXITCODE -ne 0) { $prevTag = $null }
    } catch {
        $prevTag = $null
    }
    if ($prevTag) {
        $prevTag = $prevTag.Trim()
        $prevGradle = (git show "${prevTag}:app/build.gradle.kts" 2>$null) -join "`n"
        if ($prevGradle -match 'versionCode\s*=\s*(\d+)') {
            $prevCode = [int]$Matches[1]
            if ($versionCode -le $prevCode) {
                if ($isDryRun) {
                    Write-Host "[WARN][DRY-RUN] 目前 versionCode ($versionCode) 尚未大於前版 Tag $prevTag ($prevCode)；正式發版前必須遞增。" -ForegroundColor Yellow
                } else {
                    throw "versionCode ($versionCode) 未嚴格大於前版 Tag $prevTag ($prevCode)。"
                }
            } else {
                Write-Host "版號基準: v$versionName (versionCode=$versionCode > $prevTag=$prevCode)"
            }
        }
    } else {
        Write-Host "版號基準: v$versionName (versionCode=$versionCode)"
    }

    # 重用 verify-guards.ps1 作為版號與 CHANGELOG 格式唯一權威
    & (Join-Path $PSScriptRoot "verify-guards.ps1")
    if ($LASTEXITCODE -ne 0) {
        throw "scripts/verify-guards.ps1 檢查未通過，中止發版。"
    }

    # 檢查工作區與暫存區狀態
    $statusLines = @(git status --short)
    $cachedFiles = @(git diff --cached --name-only)
    if ($statusLines.Count -gt 0) {
        Write-Host "工作區現況:" -ForegroundColor Gray
        $statusLines | ForEach-Object { Write-Host "  $_" -ForegroundColor Gray }
    }
    if ($Execute -and $cachedFiles.Count -gt 0 -and $StagePaths.Count -eq 0) {
        throw "偵測到已暫存檔案 ($($cachedFiles -join ', ')) 且未指定 -StagePaths，為避免誤提交非本任務檔案而中止。"
    }

    # ------------------------------------------------------------
    # Step 2: 完整驗證矩陣
    # ------------------------------------------------------------
    Write-StepHeader "Step 2: 單元測試總驗證"
    Invoke-CheckedCommand "執行 .\gradlew cleanTestDebugUnitTest testDebugUnitTest" {
        & (Join-Path $repoRoot "gradlew.bat") cleanTestDebugUnitTest testDebugUnitTest
    }

    # ------------------------------------------------------------
    # Step 3: 敏感字掃描與原子提交
    # ------------------------------------------------------------
    Write-StepHeader "Step 3: 敏感字掃描與原子提交"
    if ($StagePaths.Count -gt 0) {
        if (-not $CommitMessage) {
            $CommitMessage = "chore(release): prepare release v$versionName"
        }
        Invoke-CheckedCommand "顯式暫存路徑: $($StagePaths -join ', ')" {
            git add -- @StagePaths
        }
        if ($Execute) {
            $sensitiveHits = @(git diff --staged -i -G'password|secret|api_key|private_key|keystore|bearer' --name-only)
            if ($sensitiveHits.Count -gt 0) {
                throw "敏感字掃描命中暫存檔案 ($($sensitiveHits -join ', '))，請人工核查後手動處理。"
            }
        } else {
            Write-Host "[DRY-RUN] 將執行敏感字掃描 (password|secret|api_key|private_key|keystore|bearer)" -ForegroundColor Yellow
        }
        Invoke-CheckedCommand "原子提交: git commit -m `"$CommitMessage`" -- $($StagePaths -join ' ')" {
            git commit -m $CommitMessage -- @StagePaths
        }
    } else {
        Write-Host "未指定 -StagePaths，略過自動 git add / commit（假設發版前變更已提交）。"
    }

    # ------------------------------------------------------------
    # Step 4: 分支合併與 Annotated Tag
    # ------------------------------------------------------------
    Write-StepHeader "Step 4: 分支合併與 Annotated Tag"
    if ($currentBranch -ne "main") {
        Invoke-CheckedCommand "切換至 main 並以 --no-ff 合併 $currentBranch" {
            git checkout main
            if ($LASTEXITCODE -ne 0) { return }
            git merge --no-ff $currentBranch -m "merge: integrate $currentBranch"
        }
    }

    $tagName = "v$versionName"
    $existingTag = git tag -l $tagName
    if (-not $TagMessage) {
        $TagMessage = "Release $tagName"
    }
    if ($existingTag) {
        Write-Host "Tag $tagName 已存在，略過建立。" -ForegroundColor Gray
    } else {
        Invoke-CheckedCommand "建立 Annotated Tag: git tag -a $tagName -m `"$TagMessage`"" {
            git tag -a $tagName -m $TagMessage
        }
    }

    # ------------------------------------------------------------
    # Step 5: 兩段式推送確認（絕不自動 push）
    # ------------------------------------------------------------
    Write-StepHeader "Step 5: 兩段式推送至 origin"
    if ($SkipPush) {
        Write-Host "已指定 -SkipPush，略過遠端推送。" -ForegroundColor Gray
    } elseif ($isDryRun) {
        Write-Host "[DRY-RUN] 將先停下要求輸入 YES 確認，再依序執行：" -ForegroundColor Yellow
        Write-Host "  1) git push origin main" -ForegroundColor Yellow
        Write-Host "  2) git push origin $tagName" -ForegroundColor Yellow
    } else {
        $confirm = Read-Host "即將兩段式推送 main 與 $tagName 至 origin，請輸入大寫 YES 確認（其餘任意輸入將中止推送）"
        if ($confirm -ne "YES") {
            Write-Host "使用者取消推送，已安全停止於本地。" -ForegroundColor Yellow
            exit 0
        }
        Invoke-CheckedCommand "推送 main 至 origin" { git push origin main }
        Start-Sleep -Seconds 2
        Invoke-CheckedCommand "推送 Tag $tagName 至 origin" { git push origin $tagName }
    }

    # ------------------------------------------------------------
    # Step 6: Release APK 建置、更名與 Google Drive 輪替
    # ------------------------------------------------------------
    Write-StepHeader "Step 6: Release APK 建置與 Google Drive 分發"
    if ($SkipDrive) {
        Write-Host "已指定 -SkipDrive，略過 APK 建置與 Drive 上傳。" -ForegroundColor Gray
    } else {
        $keystoreProps = Join-Path $repoRoot "keystore.properties"
        if (-not (Test-Path $keystoreProps)) {
            if ($isDryRun) {
                Write-Host "[WARN][DRY-RUN] 根目錄未找到 keystore.properties，正式建置前須先配置。" -ForegroundColor Yellow
            } else {
                throw "根目錄找不到 keystore.properties，中止 Release APK 建置。"
            }
        } else {
            Write-Host "已偵測 keystore.properties（依安全規則不讀取及不輸出其內容）。" -ForegroundColor Gray
        }

        $targetFolderId = $DriveFolderId
        if (-not $targetFolderId) {
            $relayConfigPath = Join-Path $repoRoot ".aistudio-relay.json"
            if (Test-Path $relayConfigPath) {
                $relayJson = Get-Content -Path $relayConfigPath -Raw -Encoding UTF8 | ConvertFrom-Json
                if ($relayJson.gdriveApkFolderId) {
                    $targetFolderId = [string]$relayJson.gdriveApkFolderId
                }
            }
        }
        if (-not $targetFolderId) {
            throw "未指定 -DriveFolderId 且 .aistudio-relay.json 缺少 gdriveApkFolderId。"
        }

        $timestamp = Get-Date -Format "MMdd-HHmm"
        $renamedApkName = "TotalCheck-v$versionName-$timestamp.apk"
        $stagedApkPath = Join-Path $env:TEMP $renamedApkName

        Invoke-CheckedCommand "建置簽章 Release APK (.\gradlew :app:assembleRelease)" {
            & (Join-Path $repoRoot "gradlew.bat") :app:assembleRelease
        }
        Invoke-CheckedCommand "更名 APK 至 $stagedApkPath" {
            $builtApk = Join-Path $repoRoot "app/build/outputs/apk/release/app-release.apk"
            if (-not (Test-Path $builtApk)) {
                throw "找不到建置產物: $builtApk"
            }
            Copy-Item -Path $builtApk -Destination $stagedApkPath -Force
        }
        Invoke-CheckedCommand "上傳 $renamedApkName 至 Google Drive 資料夾 ($targetFolderId)" {
            gdrive mutate upload $stagedApkPath --parent $targetFolderId
        }

        # 輪替僅保留最新 3 份 TotalCheck-*.apk
        if ($isDryRun) {
            Write-Host "[DRY-RUN] 將查詢 gdrive readonly ls $targetFolderId --json 並將超過最新 3 份的舊 TotalCheck-*.apk 移至垃圾桶" -ForegroundColor Yellow
        } else {
            $lsJsonRaw = gdrive readonly ls $targetFolderId --json
            if ($LASTEXITCODE -ne 0) {
                throw "gdrive readonly ls 失敗。"
            }
            $driveItems = $lsJsonRaw | ConvertFrom-Json
            $apkItems = @($driveItems | Where-Object { $_.name -like "TotalCheck-*.apk" })
            $sortedApks = @($apkItems | Sort-Object -Property modifiedTime -Descending)
            if ($sortedApks.Count -gt 3) {
                for ($i = 3; $i -lt $sortedApks.Count; $i++) {
                    $oldItem = $sortedApks[$i]
                    Write-Host "[EXEC] 移至垃圾桶 (保留最新 3 份): $($oldItem.name) ($($oldItem.id))" -ForegroundColor Yellow
                    gdrive mutate trash $oldItem.id
                    if ($LASTEXITCODE -ne 0) {
                        throw "gdrive mutate trash 失敗: $($oldItem.id)"
                    }
                }
            } else {
                Write-Host "Drive 目錄目前共有 $($sortedApks.Count) 份 TotalCheck-*.apk（<= 3 份），無須清理。" -ForegroundColor Gray
            }
        }
    }

    Write-Host ""
    Write-Host "發版流程腳本執行完成。" -ForegroundColor Green
    exit 0
} finally {
    Pop-Location
}
