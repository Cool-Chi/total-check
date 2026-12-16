<#
.SYNOPSIS
    TotalCheck 靜態守門檢查腳本 (verify-guards.ps1)

.DESCRIPTION
    零外部依賴的 Windows PowerShell 靜態防回歸守門腳本，檢查以下 8 項規則：
      Guard 1: 純離線權限守門（AndroidManifest.xml 不得出現 INTERNET）
      Guard 2: 三語系鍵值 100% 對齊（values / values-zh / values-b+zh+Hant）
      Guard 3: ui/main/ 硬編碼色票守門（僅豁免 ThemeColorPickerModal.kt）
      Guard 4: 桌面小工具原生直出守門（禁用 Glance；setColorStateList 僅限 DirectWidgetRenderer.kt 且須 API 31+ 閘控）
      Guard 5: Room 無損遷移守門（禁見 fallbackToDestructiveMigration）
      Guard 6: Package 分層隔離守門（嚴格 0 豁免：data/ 禁見 ui.* / androidx.compose.*，data/parser/ 禁見 android.*）
      Guard 7: 治理文檔防殘留守門（8 份核心文檔不得出現 cell-studio / CellStudio）
      Guard 8: 版本號與 CHANGELOG 一致性守門（app/build.gradle.kts、PROJECT_STATE.md、CHANGELOG.md [vX.Y.Z]、AGENTS.md 與 6 份 docs/*.md 標頭對齊）
#>
[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

$repoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $repoRoot

try {
    $hasFail = $false

    function Write-GuardResult {
        param(
            [string]$Status,
            [string]$GuardName,
            [string]$Message
        )
        $color = switch ($Status) {
            "PASS" { "Green" }
            "DEBT" { "Yellow" }
            "FAIL" { "Red" }
            default { "Gray" }
        }
        Write-Host ("[{0}] {1}: {2}" -f $Status, $GuardName, $Message) -ForegroundColor $color
    }

    # ------------------------------------------------------------
    # Guard 1: 純離線權限守門
    # ------------------------------------------------------------
    $manifestPath = Join-Path $repoRoot "app/src/main/AndroidManifest.xml"
    if (-not (Test-Path $manifestPath)) {
        Write-GuardResult "FAIL" "Guard 1 (Offline Permissions)" "找不到 $manifestPath"
        $hasFail = $true
    } else {
        $manifestText = Get-Content -Path $manifestPath -Raw -Encoding UTF8
        if ($manifestText -match 'android\.permission\.INTERNET') {
            Write-GuardResult "FAIL" "Guard 1 (Offline Permissions)" "AndroidManifest.xml 偵測到禁止的 android.permission.INTERNET"
            $hasFail = $true
        } else {
            Write-GuardResult "PASS" "Guard 1 (Offline Permissions)" "純離線檢查通過（0 INTERNET 權限）"
        }
    }

    # ------------------------------------------------------------
    # Guard 2: 三語系鍵值 100% 對齊
    # ------------------------------------------------------------
    $localeFiles = @{
        "values"          = Join-Path $repoRoot "app/src/main/res/values/strings.xml"
        "values-zh"       = Join-Path $repoRoot "app/src/main/res/values-zh/strings.xml"
        "values-b+zh+Hant"= Join-Path $repoRoot "app/src/main/res/values-b+zh+Hant/strings.xml"
    }
    $localeKeys = @{}
    $localeMissingFile = $false
    foreach ($entry in $localeFiles.GetEnumerator()) {
        if (-not (Test-Path $entry.Value)) {
            Write-GuardResult "FAIL" "Guard 2 (i18n Key Parity)" "找不到語系檔: $($entry.Value)"
            $hasFail = $true
            $localeMissingFile = $true
            continue
        }
        [xml]$xml = Get-Content -Path $entry.Value -Raw -Encoding UTF8
        $keys = New-Object System.Collections.Generic.HashSet[string]
        foreach ($node in $xml.resources.string) {
            if ($null -ne $node -and $node.name) {
                [void]$keys.Add("string:$($node.name)")
            }
        }
        foreach ($node in $xml.resources.'string-array') {
            if ($null -ne $node -and $node.name) {
                [void]$keys.Add("string-array:$($node.name)")
            }
        }
        $localeKeys[$entry.Key] = $keys
    }

    if (-not $localeMissingFile) {
        $allKeys = New-Object System.Collections.Generic.HashSet[string]
        foreach ($set in $localeKeys.Values) {
            foreach ($k in $set) { [void]$allKeys.Add($k) }
        }
        $diffErrors = New-Object System.Collections.Generic.List[string]
        foreach ($entry in $localeKeys.GetEnumerator()) {
            foreach ($k in $allKeys) {
                if (-not $entry.Value.Contains($k)) {
                    $diffErrors.Add("$($entry.Key) 缺少 $k")
                }
            }
        }
        if ($diffErrors.Count -gt 0) {
            Write-GuardResult "FAIL" "Guard 2 (i18n Key Parity)" ("發現 {0} 處鍵值差集: {1}" -f $diffErrors.Count, ($diffErrors -join "; "))
            $hasFail = $true
        } else {
            Write-GuardResult "PASS" "Guard 2 (i18n Key Parity)" ("三語系 100% 對齊（各 {0} 鍵）" -f $allKeys.Count)
        }
    }

    # ------------------------------------------------------------
    # Guard 3: ui/main/ 硬編碼色票守門
    # ------------------------------------------------------------
    $uiMainDir = Join-Path $repoRoot "app/src/main/kotlin/com/example/totalcheck/ui/main"
    $uiMainFiles = Get-ChildItem -Path $uiMainDir -Filter "*.kt" -Recurse -File
    $colorViolations = New-Object System.Collections.Generic.List[string]
    foreach ($file in $uiMainFiles) {
        if ($file.Name -eq "ThemeColorPickerModal.kt") { continue }
        $hits = Select-String -Path $file.FullName -Pattern 'Color\(0x' -CaseSensitive
        foreach ($hit in $hits) {
            $colorViolations.Add("$($file.Name):$($hit.LineNumber)")
        }
    }
    if ($colorViolations.Count -gt 0) {
        Write-GuardResult "FAIL" "Guard 3 (No Hardcoded Colors)" ("ui/main/ 偵測到禁止的 Color(0x...): {0}" -f ($colorViolations -join ", "))
        $hasFail = $true
    } else {
        Write-GuardResult "PASS" "Guard 3 (No Hardcoded Colors)" "ui/main/ 無硬編碼 Color(0x...)（已豁免 ThemeColorPickerModal.kt）"
    }

    # ------------------------------------------------------------
    # Guard 4: 桌面小工具原生直出守門
    # ------------------------------------------------------------
    $kotlinRoot = Join-Path $repoRoot "app/src/main/kotlin"
    $glanceHits = Get-ChildItem -Path $kotlinRoot -Filter "*.kt" -Recurse -File |
        Select-String -Pattern 'androidx\.glance' -CaseSensitive
    $widgetDir = Join-Path $kotlinRoot "com/example/totalcheck/data/widget"
    $widgetFiles = Get-ChildItem -Path $widgetDir -Filter "*.kt" -Recurse -File
    $colorStateHits = $widgetFiles | Select-String -Pattern 'setColorStateList' -CaseSensitive
    $widgetViolations = New-Object System.Collections.Generic.List[string]

    foreach ($hit in $glanceHits) {
        $widgetViolations.Add("禁止引入 androidx.glance -> $($hit.Filename):$($hit.LineNumber)")
    }
    foreach ($hit in $colorStateHits) {
        if ($hit.Filename -ne "DirectWidgetRenderer.kt") {
            $widgetViolations.Add("setColorStateList 僅限 DirectWidgetRenderer.kt -> $($hit.Filename):$($hit.LineNumber)")
        } else {
            $rendererText = Get-Content -Path $hit.Path -Raw -Encoding UTF8
            if ($rendererText -notmatch 'Build\.VERSION_CODES\.S') {
                $widgetViolations.Add("DirectWidgetRenderer.kt 使用 setColorStateList 但缺少 Build.VERSION_CODES.S 閘控")
            }
        }
    }
    if ($widgetViolations.Count -gt 0) {
        Write-GuardResult "FAIL" "Guard 4 (Native Widget Engine)" ($widgetViolations -join "; ")
        $hasFail = $true
    } else {
        Write-GuardResult "PASS" "Guard 4 (Native Widget Engine)" "無 Glance 依賴且 setColorStateList 符合 API 31+ 閘控"
    }

    # ------------------------------------------------------------
    # Guard 5: Room 無損遷移守門
    # ------------------------------------------------------------
    $dataLocalDir = Join-Path $kotlinRoot "com/example/totalcheck/data/local"
    $destructiveHits = Get-ChildItem -Path $dataLocalDir -Filter "*.kt" -Recurse -File |
        Select-String -Pattern 'fallbackToDestructiveMigration' -CaseSensitive
    if ($destructiveHits) {
        $locs = ($destructiveHits | ForEach-Object { "$($_.Filename):$($_.LineNumber)" }) -join ", "
        Write-GuardResult "FAIL" "Guard 5 (Room Lossless Migration)" "偵測到禁止的 fallbackToDestructiveMigration: $locs"
        $hasFail = $true
    } else {
        Write-GuardResult "PASS" "Guard 5 (Room Lossless Migration)" "data/local/ 無破壞性遷移呼叫"
    }

    # ------------------------------------------------------------
    # Guard 6: Package 分層隔離守門（基線防新增回歸）
    # ------------------------------------------------------------
    $dataDir = Join-Path $kotlinRoot "com/example/totalcheck/data"
    $dataUiDebtWhitelist = @()
    $dataFiles = Get-ChildItem -Path $dataDir -Filter "*.kt" -Recurse -File
    $dataUiNewViolations = New-Object System.Collections.Generic.List[string]
    $dataUiDebtFound = New-Object System.Collections.Generic.HashSet[string]

    foreach ($file in $dataFiles) {
        $hits = Select-String -Path $file.FullName -Pattern 'com\.example\.totalcheck\.ui\.|androidx\.compose\.' -CaseSensitive
        if ($hits) {
            if ($file.Name -in $dataUiDebtWhitelist) {
                [void]$dataUiDebtFound.Add($file.Name)
            } else {
                $dataUiNewViolations.Add($file.Name)
            }
        }
    }

    $parserDir = Join-Path $dataDir "parser"
    $parserAndroidWhitelist = @()
    $parserFiles = Get-ChildItem -Path $parserDir -Filter "*.kt" -Recurse -File
    $parserNewViolations = New-Object System.Collections.Generic.List[string]
    $parserDebtFound = New-Object System.Collections.Generic.HashSet[string]

    foreach ($file in $parserFiles) {
        $hits = Select-String -Path $file.FullName -Pattern '^\s*import\s+android\.' -CaseSensitive
        if ($hits) {
            if ($file.Name -in $parserAndroidWhitelist) {
                [void]$parserDebtFound.Add($file.Name)
            } else {
                $parserNewViolations.Add($file.Name)
            }
        }
    }

    if ($dataUiDebtFound.Count -gt 0) {
        Write-GuardResult "DEBT" "Guard 6 (Layer Isolation - data->ui)" ("已知待解耦白名單 ({0} 支): {1}" -f $dataUiDebtFound.Count, (($dataUiDebtFound | Sort-Object) -join ", "))
    }
    if ($parserDebtFound.Count -gt 0) {
        Write-GuardResult "DEBT" "Guard 6 (Layer Isolation - parser->android)" ("已知待解耦白名單 ({0} 支): {1}" -f $parserDebtFound.Count, (($parserDebtFound | Sort-Object) -join ", "))
    }

    if ($dataUiNewViolations.Count -gt 0 -or $parserNewViolations.Count -gt 0) {
        $msgs = New-Object System.Collections.Generic.List[string]
        if ($dataUiNewViolations.Count -gt 0) {
            $msgs.Add("新增 data->ui/compose 違規: $($dataUiNewViolations -join ', ')")
        }
        if ($parserNewViolations.Count -gt 0) {
            $msgs.Add("新增 data/parser->android 違規: $($parserNewViolations -join ', ')")
        }
        Write-GuardResult "FAIL" "Guard 6 (Layer Isolation)" ($msgs -join "; ")
        $hasFail = $true
    } else {
        Write-GuardResult "PASS" "Guard 6 (Layer Isolation)" "無新增跨層依賴回歸"
    }

    # ------------------------------------------------------------
    # Guard 7: 治理文檔防殘留守門
    # ------------------------------------------------------------
    $govDocs = @(
        "AGENTS.md",
        "PROJECT_STATE.md",
        "docs/ARCHITECTURE.md",
        "docs/DATA_CONTRACTS.md",
        "docs/DECISIONS.md",
        "docs/DESIGN_SYSTEM.md",
        "docs/COMPONENTS.md",
        "docs/PLAYBOOKS.md"
    )
    $docResidualHits = New-Object System.Collections.Generic.List[string]
    foreach ($relPath in $govDocs) {
        $fullPath = Join-Path $repoRoot $relPath
        if (-not (Test-Path $fullPath)) {
            $docResidualHits.Add("缺少核心治理文檔: $relPath")
            continue
        }
        $hits = Select-String -Path $fullPath -Pattern 'cell-studio|CellStudio'
        foreach ($hit in $hits) {
            $docResidualHits.Add("$($relPath):$($hit.LineNumber)")
        }
    }
    if ($docResidualHits.Count -gt 0) {
        Write-GuardResult "FAIL" "Guard 7 (Governance Docs Hygiene)" ($docResidualHits -join "; ")
        $hasFail = $true
    } else {
        Write-GuardResult "PASS" "Guard 7 (Governance Docs Hygiene)" "8 份核心治理文檔無跨專案殘留字眼"
    }

    # ------------------------------------------------------------
    # Guard 8: 版本號與 CHANGELOG 一致性守門
    # ------------------------------------------------------------
    $gradleBuildPath = Join-Path $repoRoot "app/build.gradle.kts"
    $projectStatePath = Join-Path $repoRoot "PROJECT_STATE.md"
    $changelogPath = Join-Path $repoRoot "CHANGELOG.md"
    $versionErrors = New-Object System.Collections.Generic.List[string]
    $gradleVersionName = $null

    if (-not (Test-Path $gradleBuildPath)) {
        $versionErrors.Add("找不到 app/build.gradle.kts")
    } else {
        $gradleText = Get-Content -Path $gradleBuildPath -Raw -Encoding UTF8
        if ($gradleText -match 'versionName\s*=\s*"([^"]+)"') {
            $gradleVersionName = $Matches[1]
        } else {
            $versionErrors.Add("app/build.gradle.kts 找不到 versionName 宣告")
        }
    }

    if ($gradleVersionName) {
        if (-not (Test-Path $projectStatePath)) {
            $versionErrors.Add("找不到 PROJECT_STATE.md")
        } else {
            $stateHeader = (Get-Content -Path $projectStatePath -TotalCount 20 -Encoding UTF8) -join "`n"
            $escapedVer = [regex]::Escape($gradleVersionName)
            if ($stateHeader -notmatch "目前版本[^\r\n]*v$escapedVer\b") {
                $versionErrors.Add("PROJECT_STATE.md 標頭版本與 versionName=$gradleVersionName 不一致")
            }
        }

        if (-not (Test-Path $changelogPath)) {
            $versionErrors.Add("找不到 CHANGELOG.md")
        } else {
            $changelogText = Get-Content -Path $changelogPath -Raw -Encoding UTF8
            $escapedVer = [regex]::Escape($gradleVersionName)
            if ($changelogText -notmatch "(?m)^##\s+\[v$escapedVer\](\s|$)") {
                $versionErrors.Add("CHANGELOG.md 缺少對應區段 ## [v$gradleVersionName]")
            }
        }

        $headerVersionDocs = @(
            "AGENTS.md",
            "docs/ARCHITECTURE.md",
            "docs/COMPONENTS.md",
            "docs/DATA_CONTRACTS.md",
            "docs/DECISIONS.md",
            "docs/DESIGN_SYSTEM.md",
            "docs/PLAYBOOKS.md"
        )
        foreach ($relDoc in $headerVersionDocs) {
            $docPath = Join-Path $repoRoot $relDoc
            if (-not (Test-Path $docPath)) {
                $versionErrors.Add("找不到 $relDoc")
            } else {
                $docHeader = (Get-Content -Path $docPath -TotalCount 20 -Encoding UTF8) -join "`n"
                if ($docHeader -notmatch "基準版本[^\r\n]*v$escapedVer\b") {
                    $versionErrors.Add("$relDoc 頂部基準版本與 versionName=$gradleVersionName 不一致")
                }
            }
        }
    }

    if ($versionErrors.Count -gt 0) {
        Write-GuardResult "FAIL" "Guard 8 (Version & CHANGELOG Parity)" ($versionErrors -join "; ")
        $hasFail = $true
    } else {
        Write-GuardResult "PASS" "Guard 8 (Version & CHANGELOG Parity)" "Gradle、PROJECT_STATE、CHANGELOG [v$gradleVersionName]、AGENTS 與 6 份 docs 標頭版本一致 (v$gradleVersionName)"
    }

    Write-Host ""
    if ($hasFail) {
        Write-Host "靜態守門檢查失敗，請修正以上 [FAIL] 項目。" -ForegroundColor Red
        exit 1
    } else {
        Write-Host "全部 8 項靜態守門檢查通過。" -ForegroundColor Green
        exit 0
    }
} finally {
    Pop-Location
}
