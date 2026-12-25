<#
.SYNOPSIS
    TotalCheck 靜態守門檢查腳本 (verify-guards.ps1)

.DESCRIPTION
    零外部依賴的 Windows PowerShell 靜態防回歸守門腳本，檢查以下 8 項規則：
      Guard 1: 純離線權限守門（AndroidManifest.xml 僅允許 8 項離線權限，0 INTERNET；-CheckMergedManifest 驗最新合併檔）
      Guard 2: 三語系鍵值 100% 對齊、非空值與格式化佔位符一致（values / values-zh / values-b+zh+Hant）
      Guard 3: ui/main/ 硬編碼色票守門（排除註解，涵蓋數值/具名參數/命名色，僅豁免 ThemeColorPickerModal.kt）
      Guard 4: 桌面小工具原生直出守門（排除註解，KT 與 Gradle/libs 禁用 Glance；setColorStateList 僅限 DirectWidgetRenderer.kt API 31+）
      Guard 5: Room 無損遷移守門（排除註解，禁見 fallbackToDestructiveMigration）
      Guard 6: Package 分層隔離守門（排除註解，0 豁免 0 債務：data/ 禁見 ui.* / androidx.compose.*，data/parser/ 禁見任何 android.*）
      Guard 7: 核心治理文檔存在性守門（8 份核心治理文檔必須存在且非空）
      Guard 8: 版本號與 CHANGELOG 一致性守門（僅 -Release 模式執行：比對 versionName/versionCode、PROJECT_STATE 與 CHANGELOG）
#>
[CmdletBinding()]
param(
    [switch]$CheckMergedManifest,
    [switch]$Release,
    [int]$TimeoutSec = 120
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$sw = [System.Diagnostics.Stopwatch]::StartNew()

function Assert-WithinTimeout {
    if ($sw.Elapsed.TotalSeconds -gt $TimeoutSec) {
        throw "verify-guards.ps1 timed out after ${TimeoutSec}s."
    }
}

# Strip Kotlin // and /* ... */ comments while preserving string literals and exact line numbers
$script:KotlinCommentRegex = [regex]::new('(?s)"""(?:\\.|.)*?"""|"(?:\\.|[^"\\\r\n])*"|''(?:\\.|[^''\\\r\n])*''|/\*.*?\*/|//[^\r\n]*')
function Remove-KotlinComments {
    param([string]$Code)
    if ([string]::IsNullOrEmpty($Code)) { return "" }
    return $script:KotlinCommentRegex.Replace($Code, {
        param($m)
        $v = $m.Value
        if ($v.StartsWith("//") -or $v.StartsWith("/*")) {
            return [regex]::Replace($v, '[^\r\n]', ' ')
        }
        return $v
    })
}

function Get-ManifestUsesPermissions {
    param([string]$Path)
    [xml]$doc = Get-Content -Path $Path -Raw -Encoding UTF8
    $nsMgr = New-Object System.Xml.XmlNamespaceManager($doc.NameTable)
    $nsMgr.AddNamespace("android", "http://schemas.android.com/apk/res/android")
    $nodes = $doc.SelectNodes("//uses-permission | //uses-permission-sdk-23")
    $perms = New-Object System.Collections.Generic.List[string]
    if ($null -ne $nodes) {
        foreach ($node in $nodes) {
            $nameAttr = $node.GetAttribute("name", "http://schemas.android.com/apk/res/android")
            if (-not $nameAttr) { $nameAttr = $node.GetAttribute("android:name") }
            if ($nameAttr) { [void]$perms.Add($nameAttr.Trim()) }
        }
    }
    return @($perms)
}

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
            "SKIP" { "DarkGray" }
            "FAIL" { "Red" }
            default { "Gray" }
        }
        Write-Host ("[{0}] {1}: {2}" -f $Status, $GuardName, $Message) -ForegroundColor $color
    }

    # ------------------------------------------------------------
    # Guard 1: 純離線權限守門（原始 Manifest 嚴格 8 項白名單 + 可選最新合併 Manifest 檢查）
    # ------------------------------------------------------------
    $allowedSourcePermissions = @(
        "android.permission.POST_NOTIFICATIONS",
        "android.permission.POST_PROMOTED_NOTIFICATIONS",
        "android.permission.SCHEDULE_EXACT_ALARM",
        "android.permission.USE_EXACT_ALARM",
        "android.permission.RECEIVE_BOOT_COMPLETED",
        "android.permission.WAKE_LOCK",
        "android.permission.VIBRATE",
        "android.permission.RECORD_AUDIO"
    )
    # AndroidX Core injects this signature-level internal permission during manifest merge
    $allowedMergedExtraPermissions = @(
        "com.example.totalcheck.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
    )

    $manifestPath = Join-Path $repoRoot "app/src/main/AndroidManifest.xml"
    $guard1Errors = New-Object System.Collections.Generic.List[string]
    if (-not (Test-Path $manifestPath -PathType Leaf)) {
        $guard1Errors.Add("找不到 $manifestPath")
    } else {
        $declaredPerms = Get-ManifestUsesPermissions -Path $manifestPath
        $unexpected = @($declaredPerms | Where-Object { $_ -notin $allowedSourcePermissions })
        if ($unexpected.Count -gt 0) {
            $guard1Errors.Add("AndroidManifest.xml 出現未核准權限: $($unexpected -join ', ')")
        }
    }

    $mergedSummary = ""
    if ($CheckMergedManifest) {
        $mergedManifestPath = Join-Path $repoRoot "app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml"
        if (-not (Test-Path $mergedManifestPath -PathType Leaf)) {
            $guard1Errors.Add("找不到合併 Manifest ($mergedManifestPath)，請先執行 .\gradlew :app:processReleaseMainManifest")
        } else {
            $mergedTime = (Get-Item -Path $mergedManifestPath).LastWriteTimeUtc
            $freshnessInputs = @(
                "app/src/main/AndroidManifest.xml",
                "app/build.gradle.kts",
                "gradle/libs.versions.toml"
            )
            $staleSources = New-Object System.Collections.Generic.List[string]
            foreach ($inRel in $freshnessInputs) {
                $inFull = Join-Path $repoRoot $inRel
                if ((Test-Path $inFull -PathType Leaf) -and ((Get-Item -Path $inFull).LastWriteTimeUtc -gt $mergedTime)) {
                    $staleSources.Add($inRel)
                }
            }
            if ($staleSources.Count -gt 0) {
                $guard1Errors.Add("合併 Manifest 已過期 (落後於 $($staleSources -join ', '))，嚴禁沿用舊檔，請先重新執行 .\gradlew :app:processReleaseMainManifest")
            } else {
                $mergedPerms = Get-ManifestUsesPermissions -Path $mergedManifestPath
                $allowedMergedAll = $allowedSourcePermissions + $allowedMergedExtraPermissions
                $mergedUnexpected = @($mergedPerms | Where-Object { $_ -notin $allowedMergedAll })
                if ($mergedUnexpected.Count -gt 0) {
                    $guard1Errors.Add("合併 Manifest 出現未核准權限: $($mergedUnexpected -join ', ')")
                } else {
                    $androidMergedCount = @($mergedPerms | Where-Object { $_.StartsWith("android.permission.") }).Count
                    $mergedSummary = "；合併 Manifest 驗證通過 ($androidMergedCount 項系統離線權限，0 INTERNET)"
                }
            }
        }
    }

    if ($guard1Errors.Count -gt 0) {
        Write-GuardResult "FAIL" "Guard 1 (Offline Permissions)" ($guard1Errors -join "; ")
        $hasFail = $true
    } else {
        Write-GuardResult "PASS" "Guard 1 (Offline Permissions)" ("純離線白名單通過（原始 $($declaredPerms.Count) 項，0 INTERNET）$mergedSummary")
    }

    # ------------------------------------------------------------
    # Guard 2: 三語系鍵值 100% 對齊、非空值與格式化佔位符一致
    # ------------------------------------------------------------
    $localeFiles = [ordered]@{
        "values"           = Join-Path $repoRoot "app/src/main/res/values/strings.xml"
        "values-zh"        = Join-Path $repoRoot "app/src/main/res/values-zh/strings.xml"
        "values-b+zh+Hant" = Join-Path $repoRoot "app/src/main/res/values-b+zh+Hant/strings.xml"
    }
    $localeKeys = @{}
    $localeValues = @{}
    $localeFormattedFlag = @{}
    $localeMissingFile = $false
    foreach ($entry in $localeFiles.GetEnumerator()) {
        if (-not (Test-Path $entry.Value -PathType Leaf)) {
            Write-GuardResult "FAIL" "Guard 2 (i18n Key Parity)" "找不到語系檔: $($entry.Value)"
            $hasFail = $true
            $localeMissingFile = $true
            continue
        }
        [xml]$xml = Get-Content -Path $entry.Value -Raw -Encoding UTF8
        $keys = New-Object System.Collections.Generic.HashSet[string]
        $vals = @{}
        $fmtFlags = @{}
        foreach ($node in @($xml.resources.string)) {
            if ($null -ne $node -and $node.name) {
                $k = "string:$($node.name)"
                [void]$keys.Add($k)
                $vals[$k] = [string]$node.InnerText
                $fmtAttr = $node.GetAttribute("formatted")
                $fmtFlags[$k] = ($fmtAttr -ne "false")
            }
        }
        foreach ($node in @($xml.resources.'string-array')) {
            if ($null -ne $node -and $node.name) {
                $k = "string-array:$($node.name)"
                [void]$keys.Add($k)
                $items = @($node.item | ForEach-Object {
                    if ($_ -is [System.Xml.XmlElement]) { [string]$_.InnerText } else { [string]$_ }
                })
                $vals[$k] = $items
            }
        }
        $localeKeys[$entry.Key] = $keys
        $localeValues[$entry.Key] = $vals
        $localeFormattedFlag[$entry.Key] = $fmtFlags
    }

    if (-not $localeMissingFile) {
        $allKeys = New-Object System.Collections.Generic.HashSet[string]
        foreach ($set in $localeKeys.Values) {
            foreach ($k in $set) { [void]$allKeys.Add($k) }
        }
        $i18nErrors = New-Object System.Collections.Generic.List[string]
        foreach ($entry in $localeKeys.GetEnumerator()) {
            foreach ($k in $allKeys) {
                if (-not $entry.Value.Contains($k)) {
                    $i18nErrors.Add("$($entry.Key) 缺少 $k")
                }
            }
        }

        # Non-empty & format placeholder consistency checks
        $fmtSpecRegex = [regex]'%(?:[1-9]\d*\$)?[-#+0,(]*\d*(?:\.\d+)?[bBhHsScCdoxXeEfgGaA]'
        $baseVals = $localeValues["values"]
        $baseFmtFlags = $localeFormattedFlag["values"]
        foreach ($k in $allKeys) {
            foreach ($loc in $localeFiles.Keys) {
                if (-not $localeValues[$loc].ContainsKey($k)) { continue }
                $v = $localeValues[$loc][$k]
                if ($k.StartsWith("string:")) {
                    if ([string]::IsNullOrWhiteSpace([string]$v)) {
                        $i18nErrors.Add("$loc/$k 為空字串")
                    } elseif ($loc -ne "values" -and $baseVals.ContainsKey($k) -and $baseFmtFlags[$k] -and $localeFormattedFlag[$loc][$k]) {
                        $baseClean = ([string]$baseVals[$k]) -replace '%%', ''
                        $locClean  = ([string]$v) -replace '%%', ''
                        $baseSpecs = @($fmtSpecRegex.Matches($baseClean) | ForEach-Object { $_.Value } | Sort-Object) -join '|'
                        $locSpecs  = @($fmtSpecRegex.Matches($locClean)  | ForEach-Object { $_.Value } | Sort-Object) -join '|'
                        if ($baseSpecs -ne $locSpecs) {
                            $i18nErrors.Add("$k ($loc) 佔位符不符: values=[$baseSpecs] vs $loc=[$locSpecs]")
                        }
                    }
                } else {
                    $arr = @($v)
                    if ($arr.Count -eq 0) {
                        $i18nErrors.Add("$loc/$k 陣列為空")
                    } else {
                        for ($idx = 0; $idx -lt $arr.Count; $idx++) {
                            if ([string]::IsNullOrWhiteSpace([string]$arr[$idx])) {
                                $i18nErrors.Add("$loc/$k[$idx] 項目為空")
                            }
                        }
                    }
                    if ($loc -ne "values" -and $baseVals.ContainsKey($k)) {
                        $baseArr = @($baseVals[$k])
                        if ($arr.Count -ne $baseArr.Count) {
                            $i18nErrors.Add("$k ($loc) 陣列長度不符: values=$($baseArr.Count) vs $loc=$($arr.Count)")
                        }
                    }
                }
            }
        }

        if ($i18nErrors.Count -gt 0) {
            $preview = @($i18nErrors | Select-Object -First 8) -join "; "
            $extra = if ($i18nErrors.Count -gt 8) { " ... (共 $($i18nErrors.Count) 處)" } else { "" }
            Write-GuardResult "FAIL" "Guard 2 (i18n Key Parity)" ("發現 {0} 處違規: {1}{2}" -f $i18nErrors.Count, $preview, $extra)
            $hasFail = $true
        } else {
            Write-GuardResult "PASS" "Guard 2 (i18n Key Parity)" ("三語系 100% 對齊且非空/佔位符一致（各 {0} 鍵）" -f $allKeys.Count)
        }
    }

    # ------------------------------------------------------------
    # Guard 3: ui/main/ 硬編碼色票守門
    #   - 合法語意值: Color.Transparent, Color.Unspecified (另保留遮罩/HSV 用 Color.Black, Color.White 與 android.graphics.Color.TRANSPARENT)
    #   - 唯一色盤白名單: ui/main/colorpicker/ThemeColorPickerModal.kt
    #   - 排除單行與區塊註解後，攔截 Color(0x...), Color(數字...), Color(red/green/blue/alpha/color=...) 及硬編碼命名色 Color.Red 等
    # ------------------------------------------------------------
    $uiMainDir = Join-Path $repoRoot "app/src/main/kotlin/com/example/totalcheck/ui/main"
    $uiMainFiles = @(Get-ChildItem -Path $uiMainDir -Filter "*.kt" -Recurse -File)
    $colorWhitelist = @("ThemeColorPickerModal.kt")
    $hardcodedColorCtorRegex = [regex]::new('(?i)\bColor\s*\(\s*(?:0x[0-9a-f_]+[ul]*|\d+(?:\.\d+)?[fdul]*|(?:red|green|blue|alpha|color)\s*=)')
    $hardcodedNamedColorRegex = [regex]::new('\bColor\.(?:Red|Green|Blue|Yellow|Cyan|Magenta|Gray|LightGray|DarkGray)\b')
    $colorViolations = New-Object System.Collections.Generic.List[string]

    foreach ($file in $uiMainFiles) {
        if ($file.Name -in $colorWhitelist) { continue }
        $stripped = Remove-KotlinComments -Code (Get-Content -Path $file.FullName -Raw -Encoding UTF8)
        $lines = @($stripped -split "`r?`n")
        for ($i = 0; $i -lt $lines.Count; $i++) {
            $line = $lines[$i]
            if ($hardcodedColorCtorRegex.IsMatch($line) -or $hardcodedNamedColorRegex.IsMatch($line)) {
                $colorViolations.Add("$($file.Name):$($i + 1)")
            }
        }
    }
    if ($colorViolations.Count -gt 0) {
        Write-GuardResult "FAIL" "Guard 3 (No Hardcoded Colors)" ("ui/main/ 偵測到禁止的硬編碼色票: {0}" -f ($colorViolations -join ", "))
        $hasFail = $true
    } else {
        Write-GuardResult "PASS" "Guard 3 (No Hardcoded Colors)" "ui/main/ 無硬編碼色票（已排除註解；僅豁免 ThemeColorPickerModal.kt）"
    }

    # ------------------------------------------------------------
    # Guard 4: 桌面小工具原生直出守門（排除註解，含 Gradle/libs 禁 Glance）
    # ------------------------------------------------------------
    $kotlinRoot = Join-Path $repoRoot "app/src/main/kotlin"
    $allKotlinFiles = @(Get-ChildItem -Path $kotlinRoot -Filter "*.kt" -Recurse -File)
    $widgetViolations = New-Object System.Collections.Generic.List[string]

    foreach ($file in $allKotlinFiles) {
        $stripped = Remove-KotlinComments -Code (Get-Content -Path $file.FullName -Raw -Encoding UTF8)
        $lines = @($stripped -split "`r?`n")
        for ($i = 0; $i -lt $lines.Count; $i++) {
            if ($lines[$i] -cmatch 'androidx\.glance') {
                $widgetViolations.Add("禁止引入 androidx.glance -> $($file.Name):$($i + 1)")
            }
        }
    }

    $gradleBuildForGlance = Join-Path $repoRoot "app/build.gradle.kts"
    if (Test-Path $gradleBuildForGlance -PathType Leaf) {
        $strippedGradle = Remove-KotlinComments -Code (Get-Content -Path $gradleBuildForGlance -Raw -Encoding UTF8)
        $gLines = @($strippedGradle -split "`r?`n")
        for ($i = 0; $i -lt $gLines.Count; $i++) {
            if ($gLines[$i] -match 'androidx\.glance|glance-appwidget|glance-material') {
                $widgetViolations.Add("禁止引入 Glance 依賴 -> app/build.gradle.kts:$($i + 1)")
            }
        }
    }

    $libsTomlPath = Join-Path $repoRoot "gradle/libs.versions.toml"
    if (Test-Path $libsTomlPath -PathType Leaf) {
        $tomlLines = @(Get-Content -Path $libsTomlPath -Encoding UTF8)
        for ($i = 0; $i -lt $tomlLines.Count; $i++) {
            $cleanTomlLine = ([string]$tomlLines[$i]) -replace '#.*$', ''
            if ($cleanTomlLine -match 'androidx\.glance|glance-appwidget|glance-material') {
                $widgetViolations.Add("禁止引入 Glance 依賴 -> gradle/libs.versions.toml:$($i + 1)")
            }
        }
    }

    $widgetDir = Join-Path $kotlinRoot "com/example/totalcheck/data/widget"
    $widgetFiles = @(Get-ChildItem -Path $widgetDir -Filter "*.kt" -Recurse -File)
    foreach ($file in $widgetFiles) {
        $stripped = Remove-KotlinComments -Code (Get-Content -Path $file.FullName -Raw -Encoding UTF8)
        $lines = @($stripped -split "`r?`n")
        $hitLines = New-Object System.Collections.Generic.List[int]
        for ($i = 0; $i -lt $lines.Count; $i++) {
            if ($lines[$i] -cmatch '\bsetColorStateList\b') {
                $hitLines.Add($i + 1)
            }
        }
        if ($hitLines.Count -gt 0) {
            if ($file.Name -ne "DirectWidgetRenderer.kt") {
                foreach ($ln in $hitLines) {
                    $widgetViolations.Add("setColorStateList 僅限 DirectWidgetRenderer.kt -> $($file.Name):$ln")
                }
            } elseif ($stripped -notmatch 'Build\.VERSION_CODES\.S') {
                $widgetViolations.Add("DirectWidgetRenderer.kt 使用 setColorStateList 但缺少 Build.VERSION_CODES.S 閘控")
            }
        }
    }

    if ($widgetViolations.Count -gt 0) {
        Write-GuardResult "FAIL" "Guard 4 (Native Widget Engine)" ($widgetViolations -join "; ")
        $hasFail = $true
    } else {
        Write-GuardResult "PASS" "Guard 4 (Native Widget Engine)" "無 Glance 依賴（含 Gradle/libs）且 setColorStateList 符合 API 31+ 閘控"
    }

    # ------------------------------------------------------------
    # Guard 5: Room 無損遷移守門（排除註解）
    # ------------------------------------------------------------
    $dataLocalDir = Join-Path $kotlinRoot "com/example/totalcheck/data/local"
    $dataLocalFiles = @(Get-ChildItem -Path $dataLocalDir -Filter "*.kt" -Recurse -File)
    $destructiveLocs = New-Object System.Collections.Generic.List[string]
    foreach ($file in $dataLocalFiles) {
        $stripped = Remove-KotlinComments -Code (Get-Content -Path $file.FullName -Raw -Encoding UTF8)
        $lines = @($stripped -split "`r?`n")
        for ($i = 0; $i -lt $lines.Count; $i++) {
            if ($lines[$i] -cmatch '\bfallbackToDestructiveMigration') {
                $destructiveLocs.Add("$($file.Name):$($i + 1)")
            }
        }
    }
    if ($destructiveLocs.Count -gt 0) {
        Write-GuardResult "FAIL" "Guard 5 (Room Lossless Migration)" "偵測到禁止的 fallbackToDestructiveMigration: $($destructiveLocs -join ', ')"
        $hasFail = $true
    } else {
        Write-GuardResult "PASS" "Guard 5 (Room Lossless Migration)" "data/local/ 無破壞性遷移呼叫（已排除註解）"
    }

    # ------------------------------------------------------------
    # Guard 6: Package 分層隔離守門（嚴格 0 豁免 0 債務，排除註解，含 data/parser/ 全名 android. 呼叫）
    # ------------------------------------------------------------
    Assert-WithinTimeout
    $dataDir = Join-Path $kotlinRoot "com/example/totalcheck/data"
    $dataFiles = @(Get-ChildItem -Path $dataDir -Filter "*.kt" -Recurse -File)
    $dataUiViolations = New-Object System.Collections.Generic.List[string]

    foreach ($file in $dataFiles) {
        $stripped = Remove-KotlinComments -Code (Get-Content -Path $file.FullName -Raw -Encoding UTF8)
        $lines = @($stripped -split "`r?`n")
        for ($i = 0; $i -lt $lines.Count; $i++) {
            if ($lines[$i] -cmatch 'com\.example\.totalcheck\.ui\.|androidx\.compose\.') {
                $dataUiViolations.Add("$($file.Name):$($i + 1)")
                break
            }
        }
    }

    $parserDir = Join-Path $dataDir "parser"
    $parserFiles = @(Get-ChildItem -Path $parserDir -Filter "*.kt" -Recurse -File)
    $parserViolations = New-Object System.Collections.Generic.List[string]

    foreach ($file in $parserFiles) {
        $stripped = Remove-KotlinComments -Code (Get-Content -Path $file.FullName -Raw -Encoding UTF8)
        $lines = @($stripped -split "`r?`n")
        for ($i = 0; $i -lt $lines.Count; $i++) {
            if ($lines[$i] -cmatch '(?<![A-Za-z0-9_])android\.') {
                $parserViolations.Add("$($file.Name):$($i + 1)")
                break
            }
        }
    }

    if ($dataUiViolations.Count -gt 0 -or $parserViolations.Count -gt 0) {
        $msgs = New-Object System.Collections.Generic.List[string]
        if ($dataUiViolations.Count -gt 0) {
            $msgs.Add("data->ui/compose 違規: $($dataUiViolations -join ', ')")
        }
        if ($parserViolations.Count -gt 0) {
            $msgs.Add("data/parser->android 違規: $($parserViolations -join ', ')")
        }
        Write-GuardResult "FAIL" "Guard 6 (Layer Isolation)" ($msgs -join "; ")
        $hasFail = $true
    } else {
        Write-GuardResult "PASS" "Guard 6 (Layer Isolation)" "0 跨層依賴違規（0 豁免 0 債務，已排除註解）"
    }

    # ------------------------------------------------------------
    # Guard 7: 核心治理文檔存在性守門（保留 8 份核心文件存在且非空檢查）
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
    $docMissing = New-Object System.Collections.Generic.List[string]
    foreach ($relPath in $govDocs) {
        $fullPath = Join-Path $repoRoot $relPath
        if (-not (Test-Path $fullPath -PathType Leaf)) {
            $docMissing.Add("缺少核心治理文檔: $relPath")
            continue
        }
        if ((Get-Item -Path $fullPath).Length -eq 0) {
            $docMissing.Add("核心治理文檔為空: $relPath")
        }
    }
    if ($docMissing.Count -gt 0) {
        Write-GuardResult "FAIL" "Guard 7 (Governance Docs Existence)" ($docMissing -join "; ")
        $hasFail = $true
    } else {
        Write-GuardResult "PASS" "Guard 7 (Governance Docs Existence)" "8 份核心治理文檔齊備且非空"
    }

    # ------------------------------------------------------------
    # Guard 8: 版本號與 CHANGELOG 一致性守門（僅 -Release 模式執行）
    # ------------------------------------------------------------
    if ($Release) {
        $gradleBuildPath = Join-Path $repoRoot "app/build.gradle.kts"
        $projectStatePath = Join-Path $repoRoot "PROJECT_STATE.md"
        $changelogPath = Join-Path $repoRoot "CHANGELOG.md"
        $versionErrors = New-Object System.Collections.Generic.List[string]
        $gradleVersionName = $null
        $gradleVersionCode = $null

        if (-not (Test-Path $gradleBuildPath -PathType Leaf)) {
            $versionErrors.Add("找不到 app/build.gradle.kts")
        } else {
            $gradleText = Get-Content -Path $gradleBuildPath -Raw -Encoding UTF8
            if ($gradleText -match 'versionName\s*=\s*"([^"]+)"') {
                $gradleVersionName = $Matches[1]
            } else {
                $versionErrors.Add("app/build.gradle.kts 找不到 versionName 宣告")
            }
            if ($gradleText -match 'versionCode\s*=\s*(\d+)') {
                $gradleVersionCode = $Matches[1]
            } else {
                $versionErrors.Add("app/build.gradle.kts 找不到 versionCode 宣告")
            }
        }

        if ($gradleVersionName -and $gradleVersionCode) {
            if (-not (Test-Path $projectStatePath -PathType Leaf)) {
                $versionErrors.Add("找不到 PROJECT_STATE.md")
            } else {
                $stateHeader = (@(Get-Content -Path $projectStatePath -TotalCount 20 -Encoding UTF8)) -join "`n"
                $escapedVer = [regex]::Escape($gradleVersionName)
                if ($stateHeader -notmatch "目前版本[^\r\n]*v$escapedVer\b") {
                    $versionErrors.Add("PROJECT_STATE.md 標頭版本與 versionName=$gradleVersionName 不一致")
                }
                if ($stateHeader -notmatch "目前版本[^\r\n]*versionCode\s*=\s*$gradleVersionCode\b") {
                    $versionErrors.Add("PROJECT_STATE.md 標頭與 versionCode=$gradleVersionCode 不一致")
                }
            }

            if (-not (Test-Path $changelogPath -PathType Leaf)) {
                $versionErrors.Add("找不到 CHANGELOG.md")
            } else {
                $changelogText = Get-Content -Path $changelogPath -Raw -Encoding UTF8
                $escapedVer = [regex]::Escape($gradleVersionName)
                if ($changelogText -notmatch "(?m)^##\s+\[v$escapedVer\](\s|$)") {
                    $versionErrors.Add("CHANGELOG.md 缺少對應區段 ## [v$gradleVersionName]")
                }
            }
        }

        if ($versionErrors.Count -gt 0) {
            Write-GuardResult "FAIL" "Guard 8 (Version & CHANGELOG Parity)" ($versionErrors -join "; ")
            $hasFail = $true
        } else {
            Write-GuardResult "PASS" "Guard 8 (Version & CHANGELOG Parity)" "Gradle、PROJECT_STATE 與 CHANGELOG [v$gradleVersionName] 版本一致 (v$gradleVersionName, versionCode=$gradleVersionCode)"
        }
    } else {
        Write-GuardResult "SKIP" "Guard 8 (Version & CHANGELOG Parity)" "日常模式略過（發版檢核請加 -Release）"
    }

    Write-Host ""
    if ($hasFail) {
        Write-Host "靜態守門檢查失敗，請修正以上 [FAIL] 項目。" -ForegroundColor Red
        exit 1
    } else {
        if ($Release) {
            Write-Host "全部 8 項靜態守門檢查通過（含 -Release 版本一致檢核）。" -ForegroundColor Green
        } else {
            Write-Host "全部 7 項日常靜態守門檢查通過（Guard 8 請於發版時加 -Release 執行）。" -ForegroundColor Green
        }
        exit 0
    }
} finally {
    Pop-Location
}
