<#
.SYNOPSIS
    TotalCheck Markdown 引用驗證腳本 (check-audit-refs.ps1)

.DESCRIPTION
    機械驗證任一 Markdown 文件內的 file:line 引用、ADR-XX 與 Guard N 存在性。
    僅輸出失敗項、歧義項與統計摘要，有失敗時以非 0 exit code 結束。
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true, Position = 0)]
    [ValidateNotNullOrEmpty()]
    [string]$Path,
    [int]$TimeoutSec = 120
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$sw = [System.Diagnostics.Stopwatch]::StartNew()
if ([string]::IsNullOrWhiteSpace($Path)) {
    Write-Error "Missing required -Path parameter."
    exit 1
}

$repoRoot = Split-Path -Parent $PSScriptRoot
$targetPath = if ([System.IO.Path]::IsPathRooted($Path)) { $Path } else { Join-Path $repoRoot $Path }

if (-not (Test-Path -Path $targetPath -PathType Leaf)) {
    Write-Host "[FAIL] 找不到目標檔案: $targetPath" -ForegroundColor Red
    exit 1
}

Push-Location $repoRoot
try {
    # 1. 建立工作區檔案索引（排除建置與版本控制目錄）
    $excludedDirPattern = '[\\/](\.git|build|\.gradle|\.kotlin|\.idea)[\\/]'
    $allFiles = Get-ChildItem -Path $repoRoot -Recurse -File | Where-Object {
        $_.FullName -notmatch $excludedDirPattern
    }

    $relPathMap = @{}
    $fileNameMap = @{}
    $rootPrefixLen = $repoRoot.TrimEnd('\', '/').Length + 1

    foreach ($f in $allFiles) {
        $rel = $f.FullName.Substring($rootPrefixLen).Replace('\', '/')
        $relPathMap[$rel] = $f.FullName
        if (-not $fileNameMap.ContainsKey($f.Name)) {
            $fileNameMap[$f.Name] = New-Object System.Collections.Generic.List[string]
        }
        [void]$fileNameMap[$f.Name].Add($rel)
    }

    # 2. 載入權威 ADR 與 Guard 清單
    $validAdrs = New-Object System.Collections.Generic.HashSet[string]
    $decisionsPath = Join-Path $repoRoot "docs/DECISIONS.md"
    if (Test-Path $decisionsPath) {
        $decisionsText = Get-Content -Path $decisionsPath -Raw -Encoding UTF8
        foreach ($m in [regex]::Matches($decisionsText, 'ADR-\d+')) {
            [void]$validAdrs.Add($m.Value)
        }
    }

    $validGuards = New-Object System.Collections.Generic.HashSet[string]
    $guardsScriptPath = Join-Path $repoRoot "scripts/verify-guards.ps1"
    if (Test-Path $guardsScriptPath) {
        $guardsText = Get-Content -Path $guardsScriptPath -Raw -Encoding UTF8
        foreach ($m in [regex]::Matches($guardsText, 'Guard\s+\d+')) {
            $normalized = ($m.Value -replace '\s+', ' ')
            [void]$validGuards.Add($normalized)
        }
    }

    # 3. 逐行掃描目標 Markdown
    $mdLines = Get-Content -Path $targetPath -Encoding UTF8
    $lineCountCache = @{}

    $totalRefs = 0
    $passCount = 0
    $failCount = 0
    $ambiguousCount = 0
    $unverifiableCount = 0

    $uniqueFiles = New-Object System.Collections.Generic.HashSet[string]
    $failures = New-Object System.Collections.Generic.List[string]
    $ambiguousItems = New-Object System.Collections.Generic.List[string]

    $fileRefRegex = [regex]'([A-Za-z0-9_./-]+\.[A-Za-z0-9]+):([0-9]+(?:-[0-9]+)?(?:,[0-9]+(?:-[0-9]+)?)*)'
    $unverifiableRegex = [regex]'（`?(\d+-\d+(?:,\s*\d+-\d+)*)`?）'
    $adrRegex = [regex]'ADR-(\d+)'
    $guardRegex = [regex]'Guard\s+(\d+)'

    for ($idx = 0; $idx -lt $mdLines.Count; $idx++) {
        if ($sw.Elapsed.TotalSeconds -gt $TimeoutSec) {
            throw "check-audit-refs.ps1 timed out after ${TimeoutSec}s."
        }
        $lineNo = $idx + 1
        $line = $mdLines[$idx]

        # 3a. 檢查 file:line 引用
        foreach ($m in $fileRefRegex.Matches($line)) {
            $totalRefs++
            $rawFile = $m.Groups[1].Value.Replace('\', '/')
            $lineSpec = $m.Groups[2].Value

            $resolvedRel = $null
            if ($rawFile.Contains('/')) {
                if ($relPathMap.ContainsKey($rawFile)) {
                    $resolvedRel = $rawFile
                } else {
                    # 嘗試後綴精準比對（如 data/local/AppDatabase.kt）
                    $suffix = '/' + $rawFile
                    $candidates = @($relPathMap.Keys | Where-Object { $_.EndsWith($suffix) })
                    if ($candidates.Count -eq 1) {
                        $resolvedRel = $candidates[0]
                    } elseif ($candidates.Count -gt 1) {
                        $ambiguousCount++
                        $ambiguousItems.Add("L${lineNo}: $rawFile (符合 $($candidates.Count) 支檔案: $($candidates -join ', '))")
                        continue
                    } else {
                        $failCount++
                        $failures.Add("L${lineNo}: 找不到檔案 '$rawFile'")
                        continue
                    }
                }
            } else {
                if (-not $fileNameMap.ContainsKey($rawFile)) {
                    $failCount++
                    $failures.Add("L${lineNo}: 找不到檔案 '$rawFile'")
                    continue
                }
                $candidates = $fileNameMap[$rawFile]
                if ($candidates.Count -gt 1) {
                    $ambiguousCount++
                    $ambiguousItems.Add("L${lineNo}: 縮寫檔名 '$rawFile' 對應多個檔案 ($($candidates -join ', '))")
                    continue
                }
                $resolvedRel = $candidates[0]
            }

            [void]$uniqueFiles.Add($resolvedRel)

            if (-not $lineCountCache.ContainsKey($resolvedRel)) {
                $fullPath = $relPathMap[$resolvedRel]
                $lineCountCache[$resolvedRel] = @(Get-Content -Path $fullPath -Encoding UTF8).Count
            }
            $maxLines = $lineCountCache[$resolvedRel]

            $rangeError = $null
            foreach ($part in ($lineSpec -split ',')) {
                if ($part -match '^(\d+)-(\d+)$') {
                    $s = [int]$Matches[1]
                    $e = [int]$Matches[2]
                    if ($s -lt 1 -or $e -lt $s -or $e -gt $maxLines) {
                        $rangeError = "行號區間 $part 超出範圍 (檔案共 $maxLines 行)"
                        break
                    }
                } elseif ($part -match '^(\d+)$') {
                    $n = [int]$Matches[1]
                    if ($n -lt 1 -or $n -gt $maxLines) {
                        $rangeError = "行號 $part 超出範圍 (檔案共 $maxLines 行)"
                        break
                    }
                }
            }

            if ($rangeError) {
                $failCount++
                $failures.Add("L${lineNo}: $($m.Value) -> $rangeError")
            } else {
                $passCount++
            }
        }

        # 3b. 檢查無法機械驗證之同檔續引（如 （31-58））
        foreach ($um in $unverifiableRegex.Matches($line)) {
            $unverifiableCount++
        }

        # 3c. 檢查 ADR-XX 存在性
        foreach ($am in $adrRegex.Matches($line)) {
            $totalRefs++
            $adrKey = $am.Value
            if ($validAdrs.Contains($adrKey)) {
                $passCount++
            } else {
                $failCount++
                $failures.Add("L${lineNo}: 無效或不存在的 $adrKey（未定義於 docs/DECISIONS.md）")
            }
        }

        # 3d. 檢查 Guard N 存在性
        foreach ($gm in $guardRegex.Matches($line)) {
            $totalRefs++
            $guardKey = ($gm.Value -replace '\s+', ' ')
            if ($validGuards.Contains($guardKey)) {
                $passCount++
            } else {
                $failCount++
                $failures.Add("L${lineNo}: 無效或不存在的 $guardKey（未定義於 scripts/verify-guards.ps1）")
            }
        }
    }

    # 4. 輸出失敗項、歧義項與統計
    if ($failures.Count -gt 0) {
        Write-Host "=== 失敗項目 ($($failures.Count)) ===" -ForegroundColor Red
        foreach ($item in $failures) {
            Write-Host "  [FAIL] $item" -ForegroundColor Red
        }
    }

    if ($ambiguousItems.Count -gt 0) {
        Write-Host "=== 歧義項目 ($($ambiguousItems.Count)) ===" -ForegroundColor Yellow
        foreach ($item in $ambiguousItems) {
            Write-Host "  [AMBIGUOUS] $item" -ForegroundColor Yellow
        }
    }

    Write-Host "=== 引用驗證統計 ($Path) ===" -ForegroundColor Cyan
    Write-Host ("總引用數: {0} | 通過: {1} | 失敗: {2} | 歧義: {3} | 無法機械驗證數: {4} | 不重複引用檔案數: {5}" -f `
        $totalRefs, $passCount, $failCount, $ambiguousCount, $unverifiableCount, $uniqueFiles.Count)

    if ($failCount -gt 0) {
        exit 1
    }
    exit 0
} finally {
    Pop-Location
}
