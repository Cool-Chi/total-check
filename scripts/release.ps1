<#
.SYNOPSIS
    TotalCheck 半自動發版與 RC 分發腳本 (release.ps1)

.DESCRIPTION
    固化 docs/PLAYBOOKS.md SOP 5 之機械步驟：
      1. 前置檢查（分支、versionCode 嚴格遞增、重用 verify-guards.ps1 檢查版號與 CHANGELOG）
      2. 完整驗證矩陣（verify-guards.ps1 + cleanTestDebugUnitTest testDebugUnitTest）
      3. 敏感字掃描（呼叫 scripts/test-sensitive-words.ps1）與顯式路徑原子提交
      4. 分級分支合併（--no-ff）與 Annotated Tag（傳入 -RcBuild 時自動略過合併／打標／推送）
      5. 互動確認後兩段式推送 origin（絕不自動 push）
      6. 簽章 Release APK 建置、apksigner 驗簽、aapt2 badging 版號比對、簽章指紋比對、本機 MD5、
         Google Drive 上傳、退避重試查詢 (20/60/120s)、Option B 下載校驗 MD5，全過才輪替保留最新 3 份

    預設為 DryRun 模式（僅唯讀檢查與預覽）；須明確傳入 -Execute 才實際執行寫入與發佈。
    可傳入 -VerifyApkOnly 對現有 app-release.apk 執行唯讀簽章／版號／指紋／MD5 驗證。
#>
[CmdletBinding()]
param(
    [switch]$Execute,
    [switch]$VerifyApkOnly,
    [string]$RcBuild = "",
    [string[]]$StagePaths = @(),
    [string]$CommitMessage = "",
    [string]$TagMessage = "",
    [string]$DriveFolderId = "",
    [string]$ExpectedSignerSha256 = "",
    [switch]$SkipPush,
    [switch]$SkipDrive,
    [int]$TimeoutSec = 600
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

function Resolve-AndroidBuildToolsDir {
    $sdkRoot = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { Join-Path $env:LOCALAPPDATA "Android/Sdk" }
    $btRoot = Join-Path $sdkRoot "build-tools"
    if (-not (Test-Path $btRoot -PathType Container)) {
        throw "找不到 Android SDK build-tools 目錄: $btRoot"
    }
    $latest = Get-ChildItem -Path $btRoot -Directory | Sort-Object Name -Descending | Select-Object -First 1
    if (-not $latest) {
        throw "build-tools 目錄下無可用版本: $btRoot"
    }
    return $latest.FullName
}

function Verify-BuiltApk {
    param(
        [string]$ApkPath,
        [string]$ExpectedVersionName,
        [int]$ExpectedVersionCode,
        [string]$ExpectedSha256
    )
    if (-not (Test-Path $ApkPath -PathType Leaf)) {
        throw "找不到 APK 檔案: $ApkPath"
    }
    $btDir = Resolve-AndroidBuildToolsDir
    $apksigner = Join-Path $btDir "apksigner.bat"
    if (-not (Test-Path $apksigner -PathType Leaf)) {
        $apksigner = Join-Path $btDir "apksigner"
    }
    $aaptBin = Join-Path $btDir "aapt2.exe"
    if (-not (Test-Path $aaptBin -PathType Leaf)) {
        $aaptBin = Join-Path $btDir "aapt.exe"
    }
    if (-not (Test-Path $apksigner -PathType Leaf)) { throw "找不到 apksigner: $btDir" }
    if (-not (Test-Path $aaptBin -PathType Leaf)) { throw "找不到 aapt/aapt2: $btDir" }

    # 1. apksigner verify (fail immediately on non-zero)
    $sigRes = Invoke-ProcessWithTimeout -FilePath $apksigner -Arguments "verify --print-certs `"$ApkPath`"" -TimeoutSeconds 60 -WorkingDir $repoRoot
    if ($sigRes.ExitCode -ne 0) {
        throw "apksigner verify 失敗 (ExitCode=$($sigRes.ExitCode)): $($sigRes.Stdout) $($sigRes.Stderr)"
    }
    Write-Host "[PASS] apksigner verify 通過" -ForegroundColor Green

    # 2. aapt dump badging vs app/build.gradle.kts versionName/versionCode
    $badgingRes = Invoke-ProcessWithTimeout -FilePath $aaptBin -Arguments "dump badging `"$ApkPath`"" -TimeoutSeconds 60 -WorkingDir $repoRoot
    if ($badgingRes.ExitCode -ne 0) {
        throw "aapt dump badging 失敗 (ExitCode=$($badgingRes.ExitCode)): $($badgingRes.Stderr)"
    }
    $pkgLine = ($badgingRes.Stdout -split "`r?`n" | Where-Object { $_ -match '^package:' } | Select-Object -First 1)
    if (-not $pkgLine -or $pkgLine -notmatch "versionCode='(\d+)'" ) {
        throw "無法從 aapt badging 解析 versionCode。"
    }
    $apkCode = [int]$Matches[1]
    if ($pkgLine -notmatch "versionName='([^']+)'") {
        throw "無法從 aapt badging 解析 versionName。"
    }
    $apkVer = $Matches[1]
    if ($apkCode -ne $ExpectedVersionCode -or $apkVer -ne $ExpectedVersionName) {
        throw "APK 版號與 build.gradle.kts 不符: APK=($apkVer, code=$apkCode), 預期=($ExpectedVersionName, code=$ExpectedVersionCode)"
    }
    Write-Host "[PASS] aapt badging 版號對齊: versionName='$apkVer', versionCode='$apkCode'" -ForegroundColor Green

    # 3. Record & compare signer SHA-256 fingerprint
    if ($sigRes.Stdout -notmatch 'Signer #1 certificate SHA-256 digest:\s*([0-9a-fA-F]+)') {
        throw "無法從 apksigner 輸出解析 Signer #1 SHA-256 指紋。"
    }
    $actualSha256 = $Matches[1].ToLowerInvariant()
    Write-Host "Signer #1 SHA-256: $actualSha256" -ForegroundColor Gray
    if (-not $ExpectedSha256) {
        throw "缺少預期簽章指紋 (請設定 .aistudio-relay.json expectedSignerSha256 或傳入 -ExpectedSignerSha256)。"
    }
    if ($actualSha256 -ne $ExpectedSha256.Trim().ToLowerInvariant()) {
        throw "簽章指紋不符! 實際=$actualSha256, 預期=$($ExpectedSha256.Trim().ToLowerInvariant())"
    }
    Write-Host "[PASS] 簽章 SHA-256 指紋比對通過" -ForegroundColor Green

    # 4. Compute local MD5 & byte length
    $localMd5 = (Get-FileHash -Path $ApkPath -Algorithm MD5).Hash.ToUpperInvariant()
    $localSize = (Get-Item -Path $ApkPath).Length
    Write-Host ("本機 APK MD5: {0} | Size: {1} bytes" -f $localMd5, $localSize) -ForegroundColor Cyan

    return [PSCustomObject]@{
        Md5        = $localMd5
        Size       = $localSize
        SignerSha  = $actualSha256
        Version    = $apkVer
        VersionCode= $apkCode
    }
}

function Invoke-GdriveWithBackoff {
    param(
        [string]$Arguments,
        [int]$TimeoutSeconds = 120
    )
    $backoffs = @(20, 60, 120)
    $maxAttempts = 1 + $backoffs.Count
    for ($attempt = 1; $attempt -le $maxAttempts; $attempt++) {
        $res = Invoke-ProcessWithTimeout -FilePath "gdrive" -Arguments $Arguments -TimeoutSeconds $TimeoutSeconds -WorkingDir $repoRoot
        if ($res.ExitCode -eq 0) {
            return $res
        }
        $combined = "$($res.Stdout) $($res.Stderr)"
        if ($combined -match '403|rateLimitExceeded|userRateLimitExceeded' -and $attempt -le $backoffs.Count) {
            $waitSec = $backoffs[$attempt - 1]
            Write-Host "[WARN] Google Drive 403 限流，第 $attempt 次退避等待 ${waitSec}s 後重試..." -ForegroundColor Yellow
            Start-Sleep -Seconds $waitSec
            continue
        }
        throw "gdrive 指令失敗 (ExitCode=$($res.ExitCode)): $combined"
    }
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
    $relayConfigPath = Join-Path $repoRoot ".aistudio-relay.json"
    $relayJson = $null
    if (Test-Path $relayConfigPath -PathType Leaf) {
        $relayJson = Get-Content -Path $relayConfigPath -Raw -Encoding UTF8 | ConvertFrom-Json
    }

    $resolvedExpectedSha = if ($ExpectedSignerSha256) {
        $ExpectedSignerSha256
    } elseif ($relayJson -and $relayJson.expectedSignerSha256) {
        [string]$relayJson.expectedSignerSha256
    } else {
        ""
    }

    # Parse app/build.gradle.kts versionName and versionCode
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
    $rcSuffix = if ($RcBuild) { $RcBuild.Trim() } else { "" }
    $expectedApkVersionName = if ($rcSuffix) { "$versionName-$rcSuffix" } else { $versionName }

    if ($VerifyApkOnly) {
        Write-StepHeader "APK 唯讀驗證模式 (-VerifyApkOnly)"
        $builtApk = Join-Path $repoRoot "app/build/outputs/apk/release/app-release.apk"
        $null = Verify-BuiltApk -ApkPath $builtApk -ExpectedVersionName $expectedApkVersionName -ExpectedVersionCode $versionCode -ExpectedSha256 $resolvedExpectedSha
        exit 0
    }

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
        throw "目前分支 '$currentBranch' 不符合 AGENTS.md 分級分支命名（main / feat/vX.Y-* / fix/vX.Y-* / refactor/vX.Y-*）。"
    }
    Write-Host "目前分支: $currentBranch"

    # 檢查 versionCode 是否嚴格大於上一個 Tag（RC 建置略過錯誤僅提示）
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
                if ($isDryRun -or $rcSuffix) {
                    Write-Host "[WARN] 目前 versionCode ($versionCode) 尚未大於前版 Tag $prevTag ($prevCode)；正式發版前必須遞增。" -ForegroundColor Yellow
                } else {
                    throw "versionCode ($versionCode) 未嚴格大於前版 Tag $prevTag ($prevCode)。"
                }
            } else {
                Write-Host "版號基準: v$expectedApkVersionName (versionCode=$versionCode > $prevTag=$prevCode)"
            }
        }
    } else {
        Write-Host "版號基準: v$expectedApkVersionName (versionCode=$versionCode)"
    }

    $guardsScript = Join-Path $PSScriptRoot "verify-guards.ps1"
    $gRes = Invoke-ProcessWithTimeout -FilePath "powershell.exe" `
        -Arguments "-NoProfile -NonInteractive -ExecutionPolicy Bypass -File `"$guardsScript`"" `
        -TimeoutSeconds 120 -WorkingDir $repoRoot
    Write-Host $gRes.Stdout.TrimEnd()
    if ($gRes.ExitCode -ne 0) {
        throw "scripts/verify-guards.ps1 檢查未通過，中止發版。"
    }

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
    Invoke-CheckedCommand "執行 .\gradlew cleanTestDebugUnitTest testDebugUnitTest (逾時 ${TimeoutSec}s)" {
        $gr = Invoke-ProcessWithTimeout -FilePath (Join-Path $repoRoot "gradlew.bat") -Arguments "cleanTestDebugUnitTest testDebugUnitTest" -TimeoutSeconds $TimeoutSec -WorkingDir $repoRoot
        if ($gr.ExitCode -ne 0) { throw "testDebugUnitTest 失敗:`n$($gr.Stdout)`n$($gr.Stderr)" }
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
            $scanScript = Join-Path $PSScriptRoot "test-sensitive-words.ps1"
            $scanOut = & $scanScript -Staged
            $scanOut | ForEach-Object { Write-Host $_ }
            if ($LASTEXITCODE -ne 0) {
                throw "敏感字掃描命中未白名單內容，中止發版。"
            }
        } else {
            Write-Host "[DRY-RUN] 將呼叫 scripts/test-sensitive-words.ps1 -Staged 執行敏感字掃描" -ForegroundColor Yellow
        }
        Invoke-CheckedCommand "原子提交: git commit -m `"$CommitMessage`" -- $($StagePaths -join ' ')" {
            git commit -m $CommitMessage -- @StagePaths
        }
    } else {
        Write-Host "未指定 -StagePaths，略過自動 git add / commit。"
    }

    # ------------------------------------------------------------
    # Step 4 & 5: 分支合併、Tag 與推送（RC 建置自動略過）
    # ------------------------------------------------------------
    if ($rcSuffix) {
        Write-StepHeader "Step 4-5: RC 模式 (-RcBuild=$rcSuffix)，略過合併 main、打標與遠端推送"
    } else {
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
    }

    # ------------------------------------------------------------
    # Step 6: Release APK 建置、驗簽、指紋/MD5 校驗、Drive 上傳與輪替
    # ------------------------------------------------------------
    Write-StepHeader "Step 6: Release APK 建置、校驗與 Google Drive 分發"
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

        $targetFolderId = if ($DriveFolderId) {
            $DriveFolderId
        } elseif ($relayJson -and $relayJson.gdriveApkFolderId) {
            [string]$relayJson.gdriveApkFolderId
        } else {
            ""
        }
        if (-not $targetFolderId) {
            throw "未指定 -DriveFolderId 且 .aistudio-relay.json 缺少 gdriveApkFolderId。"
        }

        $timestamp = Get-Date -Format "MMdd-HHmm"
        $renamedApkName = "TotalCheck-v$expectedApkVersionName-$timestamp.apk"
        $stagedApkPath = Join-Path $env:TEMP $renamedApkName
        $gradleArgs = if ($rcSuffix) { ":app:assembleRelease -PrcBuild=$rcSuffix" } else { ":app:assembleRelease" }

        Invoke-CheckedCommand "建置簽章 Release APK (.\gradlew $gradleArgs)" {
            $br = Invoke-ProcessWithTimeout -FilePath (Join-Path $repoRoot "gradlew.bat") -Arguments $gradleArgs -TimeoutSeconds $TimeoutSec -WorkingDir $repoRoot
            if ($br.ExitCode -ne 0) { throw "assembleRelease 失敗:`n$($br.Stdout)`n$($br.Stderr)" }
        }
        Invoke-CheckedCommand "複製產物至 $stagedApkPath" {
            $builtApk = Join-Path $repoRoot "app/build/outputs/apk/release/app-release.apk"
            if (-not (Test-Path $builtApk)) {
                throw "找不到建置產物: $builtApk"
            }
            Copy-Item -Path $builtApk -Destination $stagedApkPath -Force
        }

        if ($isDryRun) {
            Write-Host "[DRY-RUN] 將依序執行：" -ForegroundColor Yellow
            Write-Host "  1) apksigner verify --print-certs" -ForegroundColor Yellow
            Write-Host "  2) aapt dump badging 比對版號 ($expectedApkVersionName / code=$versionCode)" -ForegroundColor Yellow
            Write-Host "  3) 比對簽章 SHA-256 指紋 ($resolvedExpectedSha)" -ForegroundColor Yellow
            Write-Host "  4) 計算本機 MD5" -ForegroundColor Yellow
            Write-Host "  5) gdrive mutate upload $stagedApkPath --parent $targetFolderId" -ForegroundColor Yellow
            Write-Host "  6) gdrive readonly ls (403 退避 20/60/120s) + 下載回本機比對 MD5 (失敗輸出「已上傳，輪替待處理」)" -ForegroundColor Yellow
            Write-Host "  7) 全數通過才輪替保留最新 3 份 TotalCheck-*.apk (gdrive mutate trash)" -ForegroundColor Yellow
        } else {
            # 前置驗簽、版號、指紋與本機 MD5（全部通過才上傳）
            $apkMeta = Verify-BuiltApk -ApkPath $stagedApkPath -ExpectedVersionName $expectedApkVersionName -ExpectedVersionCode $versionCode -ExpectedSha256 $resolvedExpectedSha

            # 上傳
            Write-Host "[EXEC] 上傳 $renamedApkName 至 Google Drive ($targetFolderId)..." -ForegroundColor Green
            $upRes = Invoke-GdriveWithBackoff -Arguments "mutate upload `"$stagedApkPath`" --parent $targetFolderId --json" -TimeoutSeconds $TimeoutSec
            $uploadedId = ""
            try {
                $upObj = $upRes.Stdout | ConvertFrom-Json
                if ($upObj.id) { $uploadedId = [string]$upObj.id }
            } catch {
                $uploadedId = ""
            }

            # 查詢（403 退避 20/60/120s）＋ Option B 下載比對 MD5（失敗即停並輸出「已上傳，輪替待處理」）
            $driveItems = $null
            $uploadedItem = $null
            try {
                $lsRes = Invoke-GdriveWithBackoff -Arguments "readonly ls $targetFolderId --json" -TimeoutSeconds 120
                $driveItems = @($lsRes.Stdout | ConvertFrom-Json)
                if ($uploadedId) {
                    $uploadedItem = $driveItems | Where-Object { $_.id -eq $uploadedId } | Select-Object -First 1
                }
                if (-not $uploadedItem) {
                    $uploadedItem = $driveItems | Where-Object { $_.name -eq $renamedApkName } | Sort-Object -Property modifiedTime -Descending | Select-Object -First 1
                }
                if (-not $uploadedItem) {
                    throw "查詢結果找不到剛上傳的檔案: $renamedApkName"
                }
                if ([int64]$uploadedItem.size -ne [int64]$apkMeta.Size) {
                    throw "遠端檔案大小不符: remote=$($uploadedItem.size), local=$($apkMeta.Size)"
                }

                # 若未來 gdrive CLI 暴露 md5Checksum 則優先直比，否則依決策 B 下載至 $env:TEMP 校驗 MD5
                $remoteMd5 = ""
                if ($uploadedItem.PSObject.Properties.Name -contains "md5Checksum" -and $uploadedItem.md5Checksum) {
                    $remoteMd5 = ([string]$uploadedItem.md5Checksum).ToUpperInvariant()
                } else {
                    $dlVerifyPath = Join-Path $env:TEMP ("verify-" + $renamedApkName)
                    try {
                        $null = Invoke-GdriveWithBackoff -Arguments "readonly download $($uploadedItem.id) --out `"$dlVerifyPath`"" -TimeoutSeconds $TimeoutSec
                        if (-not (Test-Path $dlVerifyPath -PathType Leaf)) {
                            throw "下載驗證檔失敗: $dlVerifyPath"
                        }
                        $remoteMd5 = (Get-FileHash -Path $dlVerifyPath -Algorithm MD5).Hash.ToUpperInvariant()
                    } finally {
                        if (Test-Path $dlVerifyPath -PathType Leaf) {
                            Remove-Item -Path $dlVerifyPath -Force -ErrorAction SilentlyContinue
                        }
                    }
                }
                if ($remoteMd5 -ne $apkMeta.Md5) {
                    throw "MD5 校驗不符: remote=$remoteMd5, local=$($apkMeta.Md5)"
                }
                Write-Host "[PASS] Drive 上傳後查詢與 MD5 校驗全數通過 ($($apkMeta.Md5))" -ForegroundColor Green
            } catch {
                Write-Host "已上傳，輪替待處理" -ForegroundColor Red
                Write-Error $_
                exit 1
            }

            # 全部通過後才輪替：全部 TotalCheck-*.apk 僅保留最新 3 份（trash 可還原）
            $apkItems = @($driveItems | Where-Object { $_.name -like "TotalCheck-*.apk" })
            $sortedApks = @($apkItems | Sort-Object -Property modifiedTime -Descending)
            if ($sortedApks.Count -gt 3) {
                for ($i = 3; $i -lt $sortedApks.Count; $i++) {
                    $oldItem = $sortedApks[$i]
                    Write-Host "[EXEC] 移至垃圾桶 (保留最新 3 份): $($oldItem.name) ($($oldItem.id))" -ForegroundColor Yellow
                    $null = Invoke-GdriveWithBackoff -Arguments "mutate trash $($oldItem.id)" -TimeoutSeconds 60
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
