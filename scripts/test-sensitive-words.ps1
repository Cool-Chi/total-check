<#
.SYNOPSIS
    TotalCheck sensitive keyword scanner (test-sensitive-words.ps1)

.DESCRIPTION
    Single authoritative project definition for the sensitive-word scan regex.
    Scans given file paths or staged files, filters out whitelisted harmless
    identifiers from scripts/sensitive-scan-whitelist.txt, prints up to 20
    violating lines, and exits non-zero on any non-whitelisted match.
#>
[CmdletBinding()]
param(
    [string[]]$Paths = @(),
    [switch]$Staged,
    [string]$WhitelistPath = "",
    [int]$MaxPrintLines = 20
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

# Canonical sensitive keyword pattern (defined in ONE script only)
$SensitivePattern = '(?i)(password|secret|api_key|private_key|keystore|bearer)'

$repoRoot = Split-Path -Parent $PSScriptRoot
if (-not $WhitelistPath) {
    $WhitelistPath = Join-Path $PSScriptRoot "sensitive-scan-whitelist.txt"
}

$whitelistRegexes = New-Object System.Collections.Generic.List[regex]
if (Test-Path -Path $WhitelistPath -PathType Leaf) {
    foreach ($rawLine in (Get-Content -Path $WhitelistPath -Encoding UTF8)) {
        $trimmed = $rawLine.Trim()
        if (-not $trimmed -or $trimmed.StartsWith("#")) { continue }
        $whitelistRegexes.Add([regex]::new($trimmed, [System.Text.RegularExpressions.RegexOptions]::IgnoreCase))
    }
}

$targetFiles = New-Object System.Collections.Generic.List[string]
if ($Staged) {
    Push-Location $repoRoot
    try {
        $stagedList = @(git diff --cached --name-only --diff-filter=ACMR)
        foreach ($rel in $stagedList) {
            if ($rel) { $targetFiles.Add($rel.Trim()) }
        }
    } finally {
        Pop-Location
    }
}
foreach ($p in $Paths) {
    foreach ($part in ($p -split ',')) {
        $trimmedPart = $part.Trim()
        if ($trimmedPart -and -not $targetFiles.Contains($trimmedPart)) {
            $targetFiles.Add($trimmedPart)
        }
    }
}

if ($targetFiles.Count -eq 0) {
    Write-Host "[SecretScan] CLEAN (0 target files)" -ForegroundColor Green
    exit 0
}

$hits = New-Object System.Collections.Generic.List[string]
Push-Location $repoRoot
try {
    foreach ($relPath in $targetFiles) {
        $fullPath = if ([System.IO.Path]::IsPathRooted($relPath)) { $relPath } else { Join-Path $repoRoot $relPath }
        if (-not (Test-Path -Path $fullPath -PathType Leaf)) { continue }
        # Never scan gitignored local signing or credential files even if passed by mistake
        $norm = $relPath.Replace('\', '/')
        if ($norm -eq "keystore.properties" -or $norm -eq "scripts/sensitive-scan-whitelist.txt" -or $norm -match '\.(jks|keystore|p12|pepk)$') { continue }

        $lines = Get-Content -Path $fullPath -Encoding UTF8
        for ($i = 0; $i -lt $lines.Count; $i++) {
            $lineText = $lines[$i]
            if ($lineText -match $SensitivePattern) {
                $isWhitelisted = $false
                foreach ($wr in $whitelistRegexes) {
                    if ($wr.IsMatch($lineText)) {
                        $isWhitelisted = $true
                        break
                    }
                }
                if (-not $isWhitelisted) {
                    $snippet = $lineText.Trim()
                    if ($snippet.Length -gt 140) { $snippet = $snippet.Substring(0, 140) + "..." }
                    $hits.Add(("{0}:{1}: {2}" -f $norm, ($i + 1), $snippet))
                }
            }
        }
    }
} finally {
    Pop-Location
}

if ($hits.Count -gt 0) {
    Write-Host ("[SecretScan] FAIL: {0} non-whitelisted match(es):" -f $hits.Count) -ForegroundColor Red
    $limit = [Math]::Min($MaxPrintLines, $hits.Count)
    for ($k = 0; $k -lt $limit; $k++) {
        Write-Host ("  {0}" -f $hits[$k]) -ForegroundColor Red
    }
    if ($hits.Count -gt $MaxPrintLines) {
        Write-Host ("  ... ({0} more omitted)" -f ($hits.Count - $MaxPrintLines)) -ForegroundColor Yellow
    }
    exit 1
}

Write-Host ("[SecretScan] CLEAN ({0} file(s), 0 non-whitelisted hits)" -f $targetFiles.Count) -ForegroundColor Green
exit 0
