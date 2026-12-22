# Adds the OBS Remote helper script to OBS, in every scene collection.
# Run "Install OBS Remote helper.cmd" (it runs this file). Safe to run again.
param([string]$ConfigDir = "$env:APPDATA\obs-studio", [switch]$NoPrompt)
$ErrorActionPreference = "Stop"
$utf8 = New-Object System.Text.UTF8Encoding $false

function Say($text, $color = "Gray") { Write-Host $text -ForegroundColor $color }

Say ""
Say "OBS Remote helper - lets the phone app hide (close) projector windows" White
Say ""

$scenes = Join-Path $ConfigDir "basic\scenes"
if (-not (Test-Path $scenes)) {
    Say "Could not find OBS settings in $ConfigDir" Red
    Say "Open OBS once on this PC, then run this again." Red
    exit 1
}
$source = Join-Path $PSScriptRoot "obs-remote-projectors.lua"
if (-not (Test-Path $source)) { Say "obs-remote-projectors.lua is missing next to this file." Red; exit 1 }

# OBS rewrites its scene files when it closes, so it has to be closed first.
$running = @(Get-Process obs64 -ErrorAction SilentlyContinue)
$reopen = $null
if ($running.Count -gt 0) {
    $reopen = $running[0].Path
    if (-not $NoPrompt) {
        Say "OBS is open. It has to close for a moment and will open again after." Yellow
        $answer = Read-Host "Close OBS now? (Y/N)"
        if ($answer -notmatch '^[Yy]') { Say "Nothing was changed." ; exit 1 }
    }
    foreach ($p in $running) { [void]$p.CloseMainWindow() }
    Say "Waiting for OBS to close (answer OBS if it asks something)..."
    Say "If OBS is hidden in the taskbar tray: right-click its icon and choose Exit."
    foreach ($p in $running) {
        if (-not $p.WaitForExit(120000)) {
            Say "OBS did not close. Close it yourself, then run this again. Nothing was changed." Red
            exit 1
        }
    }
}

# 1. the script file
$scriptsDir = Join-Path $ConfigDir "scripts"
New-Item -ItemType Directory -Force $scriptsDir | Out-Null
$target = Join-Path $scriptsDir "obs-remote-projectors.lua"
Copy-Item $source $target -Force
$jsonPath = ($target -replace '\\', '/') -replace '"', '\"'
$entry = '{"path": "' + $jsonPath + '", "settings": {}}'

# 2. list it in every scene collection (a small text insert, the rest is left as it is)
function Insert($text, $pattern, $replacement) {
    $re = New-Object System.Text.RegularExpressions.Regex $pattern
    if (-not $re.IsMatch($text)) { return $null }
    return $re.Replace($text, [System.Text.RegularExpressions.MatchEvaluator] { param($m) $replacement }, 1)
}

$changed = 0
foreach ($file in Get-ChildItem $scenes -Filter *.json) {
    $text = [System.IO.File]::ReadAllText($file.FullName, $utf8)
    if ($text -match 'obs-remote-projectors\.lua') { Say "  $($file.BaseName): already has it" ; continue }
    $parsesBefore = $true
    try { $null = $text | ConvertFrom-Json } catch { $parsesBefore = $false }

    $new = Insert $text '"scripts-tool"\s*:\s*\[\s*\]' ('"scripts-tool": [' + $entry + ']')
    if (-not $new) { $new = Insert $text '"scripts-tool"\s*:\s*\[' ('"scripts-tool": [' + $entry + ', ') }
    if (-not $new) { $new = Insert $text '"modules"\s*:\s*\{\s*\}' ('"modules": {"scripts-tool": [' + $entry + ']}') }
    if (-not $new) { $new = Insert $text '"modules"\s*:\s*\{' ('"modules": {"scripts-tool": [' + $entry + '], ') }
    if (-not $new) { $new = Insert $text '^\s*\{' ('{"modules": {"scripts-tool": [' + $entry + ']}, ') }

    if ($parsesBefore) {
        try { $null = $new | ConvertFrom-Json } catch { Say "  $($file.BaseName): skipped (could not edit it safely)" Red; continue }
    }
    Copy-Item $file.FullName ($file.FullName + ".before-obsremote") -Force
    [System.IO.File]::WriteAllText($file.FullName, $new, $utf8)
    Say "  $($file.BaseName): added" Green
    $changed++
}

Say ""
Say "Done. The phone can now hide projectors and listen to this OBS." Green
Say "(To remove it later: OBS > Tools > Scripts, select obs-remote-projectors.lua, press the minus button.)"

if ($reopen) {
    Say "Opening OBS again..."
    Start-Process -FilePath $reopen -WorkingDirectory (Split-Path $reopen)
}
exit 0
