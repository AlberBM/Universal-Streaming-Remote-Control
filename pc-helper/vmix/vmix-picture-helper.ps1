# OBS Remote - vMix picture helper
# vMix cannot send pictures over the network, so this small program asks vMix for a
# snapshot of an input (vMix's own SnapshotInput command), makes it small and sends it
# to the phone app. Nothing is installed; close this window to stop it.
#
#   GET /ping                    -> "obs-remote-vmix-helper 8"
#   GET /update                  -> gets the newest helper from the Stream Control GitHub releases (only
#                                   from there), replaces this file and restarts (local network only)
#   GET /obs                     -> OBS's WebSocket port|password from OBS's settings (local network only)
#   GET /apps                    -> pc|NAME, then obs|installed|open and vmix|installed|open (1 or 0)
#   GET /open?app=obs (or vmix)  -> opens OBS or vMix on this PC (only these two programs);
#                                   vMix opens with the preset that was used last
#   GET /screens                 -> this PC's screens, one per line: number|width|height|main
#   GET /show?screen=2           -> vMix Fullscreen on, on screen 2, full size, always on top
#   GET /snap?input=KEY&w=640    -> JPEG of that vMix input (KEY = vMix input key or number)
#   GET /snap?input=output&w=640 -> JPEG of vMix's output (Program with its overlays)
#
# Several pictures are made at the same time (Program, Preview and the small input
# pictures), so none of them waits for the others.
param([int]$Port = 8098, [string]$Vmix = "http://127.0.0.1:8088", [int]$Workers = 6,
      [string]$ObsExe = "", [string]$VmixExe = "", [int]$WaitPid = 0,
      [string]$ReleaseBase = "https://github.com/AlberBM/Universal-Streaming-Remote-Control/releases/latest/download")

# This helper's version. The phone and watch apps ask older helpers to update themselves (/update).
$HelperVersion = 8

$ErrorActionPreference = "Stop"
$Host.UI.RawUI.WindowTitle = "Stream Control - PC helper"

# ---- where OBS and vMix are installed (so the phone can open them) ----------------------
function Find-Obs {
    foreach ($k in "HKLM:\SOFTWARE\OBS Studio", "HKLM:\SOFTWARE\WOW6432Node\OBS Studio") {
        $d = (Get-ItemProperty $k -ErrorAction SilentlyContinue).'(default)'
        if ($d -and (Test-Path (Join-Path $d "bin\64bit\obs64.exe"))) { return (Join-Path $d "bin\64bit\obs64.exe") }
    }
    $p = Join-Path $env:ProgramFiles "obs-studio\bin\64bit\obs64.exe"
    if (Test-Path $p) { return $p }
    return ""
}
function Find-Vmix {
    foreach ($k in "HKLM:\SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall\*", "HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall\*") {
        foreach ($e in Get-ItemProperty $k -ErrorAction SilentlyContinue) {
            if ($e.DisplayName -eq "vMix" -and $e.InstallLocation -and (Test-Path (Join-Path $e.InstallLocation "vMix64.exe"))) {
                return (Join-Path $e.InstallLocation "vMix64.exe")
            }
        }
    }
    foreach ($d in ${env:ProgramFiles(x86)}, $env:ProgramFiles) {
        if ($d -and (Test-Path (Join-Path $d "vMix\vMix64.exe"))) { return (Join-Path $d "vMix\vMix64.exe") }
    }
    return ""
}
if (-not $ObsExe) { $ObsExe = Find-Obs }
if (-not $VmixExe) { $VmixExe = Find-Vmix }
$apps = @{ obs = $ObsExe; vmix = $VmixExe }

# Moving vMix's Fullscreen window ("vMix Screen 1") to the screen chosen on the phone,
# full size and always on top. Real pixel sizes, also on scaled (125%, 150%) screens.
Add-Type -AssemblyName System.Windows.Forms
Add-Type @"
using System; using System.Text; using System.Runtime.InteropServices;
public static class VmixScreen {
    delegate bool EnumProc(IntPtr h, IntPtr l);
    [DllImport("user32.dll")] static extern bool EnumWindows(EnumProc p, IntPtr l);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern int GetWindowTextW(IntPtr h, StringBuilder s, int n);
    [DllImport("user32.dll")] static extern uint GetWindowThreadProcessId(IntPtr h, out uint p);
    [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr h);
    [DllImport("user32.dll")] static extern bool SetWindowPos(IntPtr h, IntPtr after, int x, int y, int w, int hh, uint f);
    [DllImport("user32.dll")] static extern bool SetProcessDpiAwarenessContext(IntPtr c);
    [DllImport("user32.dll")] static extern bool SetProcessDPIAware();

    public static void DpiAware() {
        try { if (SetProcessDpiAwarenessContext(new IntPtr(-4))) return; } catch {}   // per monitor v2
        try { SetProcessDPIAware(); } catch {}
    }

    /** vMix's Fullscreen output window of one of these vMix processes, or zero. */
    public static IntPtr Find(uint[] pids) {
        IntPtr found = IntPtr.Zero;
        EnumWindows((h, l) => {
            uint p; GetWindowThreadProcessId(h, out p);
            if (Array.IndexOf(pids, p) < 0 || !IsWindowVisible(h)) return true;
            var t = new StringBuilder(256); GetWindowTextW(h, t, 256);
            if (t.ToString().StartsWith("vMix Screen")) { found = h; return false; }
            return true;
        }, IntPtr.Zero);
        return found;
    }

    [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern int GetClassNameW(IntPtr h, StringBuilder s, int n);
    [DllImport("user32.dll")] static extern bool EnumChildWindows(IntPtr parent, EnumProc p, IntPtr l);
    [DllImport("user32.dll")] static extern IntPtr SendMessageW(IntPtr h, uint msg, IntPtr w, IntPtr l);

    static string Text(IntPtr h) { var t = new StringBuilder(512); GetWindowTextW(h, t, 512); return t.ToString(); }

    /** vMix asks "change the current Video Format to match this preset?" when a preset is opened.
        Nobody is at the PC when the phone opens vMix, so press Yes (load the preset as it was saved).
        Only that one question is answered. True when it was found and answered. */
    public static bool AnswerFormatQuestion(uint[] pids) {
        bool done = false;
        EnumWindows((h, l) => {
            uint p; GetWindowThreadProcessId(h, out p);
            if (Array.IndexOf(pids, p) < 0 || !IsWindowVisible(h)) return true;
            var c = new StringBuilder(64); GetClassNameW(h, c, 64);
            if (c.ToString() != "#32770") return true;           // a Windows message box
            bool isFormat = false; IntPtr yes = IntPtr.Zero;
            EnumChildWindows(h, (ch, l2) => {
                string t = Text(ch);
                if (t.IndexOf("Video Format", StringComparison.OrdinalIgnoreCase) >= 0) isFormat = true;
                if (t == "&Yes" || t == "Yes") yes = ch;
                return true;
            }, IntPtr.Zero);
            if (isFormat && yes != IntPtr.Zero) { SendMessageW(yes, 0x00F5, IntPtr.Zero, IntPtr.Zero); done = true; return false; }  // BM_CLICK
            return true;
        }, IntPtr.Zero);
        return done;
    }

    /** Fill this area and stay above every other window. */
    public static bool Place(IntPtr h, int x, int y, int w, int hh) {
        // HWND_TOPMOST, SWP_SHOWWINDOW
        return SetWindowPos(h, new IntPtr(-1), x, y, w, hh, 0x0040);
    }
}
"@
[VmixScreen]::DpiAware()

$dir = Join-Path $env:TEMP "obs-remote-vmix"
New-Item -ItemType Directory -Force $dir | Out-Null
Get-ChildItem $dir -Filter *.jpg -ErrorAction SilentlyContinue | Remove-Item -Force -ErrorAction SilentlyContinue

# ---- one request, run on its own worker thread ----------------------------------------
$handler = {
    param($client, [string]$Vmix, [string]$dir, $gate, $apps, $self)
    Add-Type -AssemblyName System.Drawing

    function Send($stream, [int]$code, [string]$type, [byte[]]$body) {
        $reason = @{ 200 = "OK"; 404 = "Not Found"; 503 = "Unavailable" }[$code]
        $head = "HTTP/1.1 $code $reason`r`nContent-Type: $type`r`nContent-Length: $($body.Length)`r`nCache-Control: no-store`r`nConnection: close`r`n`r`n"
        $h = [System.Text.Encoding]::ASCII.GetBytes($head)
        $stream.Write($h, 0, $h.Length)
        $stream.Write($body, 0, $body.Length)
    }

    function Get-Snapshot([string]$inp, [int]$width) {
        # every request gets its own file, so pictures made at the same time never mix up
        $safe = ($inp -replace '[^A-Za-z0-9-]', '_')
        $file = Join-Path $dir ("{0}-{1}.jpg" -f $safe, [guid]::NewGuid().ToString("N").Substring(0, 8))
        if ($inp -eq "output") {
            # vMix's finished picture, with overlays (logos, titles) on it
            $url = "$Vmix/api/?Function=Snapshot&Value=" + [uri]::EscapeDataString($file)
        } else {
            $url = "$Vmix/api/?Function=SnapshotInput&Input=" + [uri]::EscapeDataString($inp) + "&Value=" + [uri]::EscapeDataString($file)
        }
        # vMix makes only one snapshot at a time (others asked at the same moment are lost),
        # so ask vMix one by one; shrinking the pictures below still runs side by side
        $src = $null
        [void]$gate.Wait()
        try {
            $web = New-Object System.Net.WebClient
            try { [void]$web.DownloadString($url) } finally { $web.Dispose() }
            # vMix writes the file itself: wait until it is complete and can be read
            for ($i = 0; $i -lt 150 -and -not $src; $i++) {
                if ([System.IO.File]::Exists($file)) {
                    try {
                        $bytes = [System.IO.File]::ReadAllBytes($file)
                        $src = [System.Drawing.Image]::FromStream((New-Object System.IO.MemoryStream(, $bytes)), $false, $false)
                    } catch { $src = $null }
                }
                if (-not $src) { [System.Threading.Thread]::Sleep(5) }
            }
        } finally {
            [void]$gate.Release()
            try { [System.IO.File]::Delete($file) } catch {}
        }
        if (-not $src) { return $null }
        try {
            $w = [Math]::Max(80, [Math]::Min($width, $src.Width))
            $h = [int]($src.Height * $w / $src.Width)
            $bmp = New-Object System.Drawing.Bitmap($w, $h)
            $g = [System.Drawing.Graphics]::FromImage($bmp)
            $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::Bilinear
            $g.CompositingQuality = [System.Drawing.Drawing2D.CompositingQuality]::HighSpeed
            $g.DrawImage($src, 0, 0, $w, $h)
            $g.Dispose()
            $jpeg = [System.Drawing.Imaging.ImageCodecInfo]::GetImageEncoders() | Where-Object { $_.MimeType -eq "image/jpeg" }
            $p = New-Object System.Drawing.Imaging.EncoderParameters(1)
            $p.Param[0] = New-Object System.Drawing.Imaging.EncoderParameter([System.Drawing.Imaging.Encoder]::Quality, [long]60)
            $out = New-Object System.IO.MemoryStream
            $bmp.Save($out, $jpeg, $p)
            $bmp.Dispose()
            return , $out.ToArray()
        } finally { $src.Dispose() }
    }

    try {
        $client.ReceiveTimeout = 3000; $client.SendTimeout = 5000
        $stream = $client.GetStream()
        $reader = New-Object System.IO.StreamReader($stream, [System.Text.Encoding]::ASCII, $false, 1024, $true)
        $line = $reader.ReadLine()
        while ($true) { $l = $reader.ReadLine(); if ($l -eq $null -or $l -eq "") { break } }
        $target = if ($line) { $line.Split(" ")[1] } else { "/" }
        $path = $target.Split("?")[0]
        $query = @{}
        if ($target.Contains("?")) {
            foreach ($kv in $target.Split("?", 2)[1].Split("&")) {
                $pair = $kv.Split("=", 2)
                if ($pair.Count -eq 2) { $query[$pair[0]] = [uri]::UnescapeDataString($pair[1]) }
            }
        }
        if ($path -eq "/ping") {
            Send $stream 200 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("obs-remote-vmix-helper " + $self.version))
            return 0
        } elseif ($path -eq "/apps") {
            # which of the two programs this PC has, and whether each is open now
            $lines = @("pc|" + $env:COMPUTERNAME) + @(foreach ($a in "obs", "vmix") {
                $exe = $apps[$a]
                $open = $exe -and @(Get-Process -Name ([System.IO.Path]::GetFileNameWithoutExtension($exe)) -ErrorAction SilentlyContinue).Count -gt 0
                "{0}|{1}|{2}" -f $a, $(if ($exe) { 1 } else { 0 }), $(if ($open) { 1 } else { 0 })
            })
            Send $stream 200 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes($lines -join "`n"))
            return 0
        } elseif ($path -eq "/update") {
            # Newest helper from the Stream Control releases on GitHub (fixed address, nothing the
            # phone sends is used), then restart in a new window. Local network only.
            $from = $client.Client.RemoteEndPoint.Address
            if ($from.IsIPv4MappedToIPv6) { $from = $from.MapToIPv4() }
            $b = $from.GetAddressBytes()
            $local = [System.Net.IPAddress]::IsLoopback($from) -or $b[0] -eq 10 -or ($b[0] -eq 192 -and $b[1] -eq 168) -or
                     ($b[0] -eq 172 -and $b[1] -ge 16 -and $b[1] -le 31) -or ($b[0] -eq 100 -and $b[1] -ge 64 -and $b[1] -le 127)
            if (-not $local) { Send $stream 403 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("local network only")); return 0 }
            try {
                [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
                $wc = New-Object System.Net.WebClient
                $info = $wc.DownloadString($self.base + "/version.json") | ConvertFrom-Json
                $latest = [int]$info.helper
                if ($latest -le [int]$self.version) {
                    Send $stream 200 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("current " + $self.version)); return 0
                }
                $tmp = Join-Path $env:TEMP ("stream-control-helper-" + [guid]::NewGuid().ToString("N"))
                New-Item -ItemType Directory -Force $tmp | Out-Null
                $wc.DownloadFile($self.base + "/OBS-Remote-PC-Helper.zip", (Join-Path $tmp "h.zip"))
                Add-Type -AssemblyName System.IO.Compression.FileSystem
                [System.IO.Compression.ZipFile]::ExtractToDirectory((Join-Path $tmp "h.zip"), (Join-Path $tmp "x"))
                $new = Join-Path $tmp "x\pc-helper.ps1"
                $text = [System.IO.File]::ReadAllText($new)
                if ($text -notmatch ('\$HelperVersion = ' + $latest + '\b')) { throw "the download is not helper $latest" }
                Copy-Item -LiteralPath $self.script -Destination ($self.script + ".previous") -Force
                Copy-Item -LiteralPath $new -Destination $self.script -Force
                Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
            } catch {
                Send $stream 500 "text/plain" ([System.Text.Encoding]::UTF8.GetBytes("update failed: " + $_.Exception.Message)); return 0
            }
            [Console]::WriteLine((" {0}  Updating the helper to version {1} (asked by {2})..." -f (Get-Date -Format HH:mm:ss), $latest, $from))
            Send $stream 200 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("updating $latest"))
            $stream.Close(); $client.Close()
            # the new helper starts in its own window once this one has closed and freed the port
            $a = '-NoProfile -ExecutionPolicy Bypass -File "{0}" -Port {1} -Vmix "{2}" -WaitPid {3}' -f $self.script, $self.port, $Vmix, $self.pid
            Start-Process powershell -ArgumentList $a -WorkingDirectory (Split-Path $self.script)
            Start-Sleep -Milliseconds 300
            [Environment]::Exit(0)
        } elseif ($path -eq "/obs") {
            # OBS's remote-control settings (Tools > WebSocket Server Settings), so the phone and the
            # watch connect without typing the password: "port|password" ("4455|" = no password).
            # Only for devices on the local network.
            $from = $client.Client.RemoteEndPoint.Address
            if ($from.IsIPv4MappedToIPv6) { $from = $from.MapToIPv4() }
            $b = $from.GetAddressBytes()
            $local = [System.Net.IPAddress]::IsLoopback($from) -or $b[0] -eq 10 -or ($b[0] -eq 192 -and $b[1] -eq 168) -or
                     ($b[0] -eq 172 -and $b[1] -ge 16 -and $b[1] -le 31) -or ($b[0] -eq 100 -and $b[1] -ge 64 -and $b[1] -le 127)
            if (-not $local) { Send $stream 403 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("local network only")); return 0 }
            $cfgs = @(Join-Path $env:APPDATA "obs-studio\plugin_config\obs-websocket\config.json")
            if ($apps.obs) {
                $root = Split-Path (Split-Path (Split-Path $apps.obs))
                if (Test-Path (Join-Path $root "portable_mode.txt")) {
                    $cfgs = @(Join-Path $root "config\obs-studio\plugin_config\obs-websocket\config.json") + $cfgs
                }
            }
            $cfg = $cfgs | Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
            if (-not $cfg) { Send $stream 404 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("no OBS settings")); return 0 }
            $j = Get-Content -Raw -LiteralPath $cfg | ConvertFrom-Json
            $obsPort = if ($j.server_port) { [int]$j.server_port } else { 4455 }
            $pw = if ($j.auth_required) { [string]$j.server_password } else { "" }
            [Console]::WriteLine((" {0}  Gave the OBS connection to {1}" -f (Get-Date -Format HH:mm:ss), $from))
            Send $stream 200 "text/plain; charset=utf-8" ([System.Text.Encoding]::UTF8.GetBytes("$obsPort|$pw"))
            return 0
        } elseif ($path -eq "/open" -and $apps.ContainsKey([string]$query["app"])) {
            # only OBS or vMix, from where they are installed; nothing the phone sends is run
            $exe = $apps[[string]$query["app"]]
            if (-not $exe) { Send $stream 404 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("not installed")); return 0 }
            if (@(Get-Process -Name ([System.IO.Path]::GetFileNameWithoutExtension($exe)) -ErrorAction SilentlyContinue).Count -gt 0) {
                Send $stream 200 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("already open")); return 0
            }
            $dir0 = Split-Path $exe
            if ($query["app"] -eq "obs") {
                # OBS must start in its own folder; skip the "OBS did not close properly" question,
                # nobody is at the PC to answer it
                $args0 = @("--disable-shutdown-check")
                if (Test-Path (Join-Path $dir0 "..\..\portable_mode.txt")) { $args0 += "--portable" }
                Start-Process -FilePath $exe -WorkingDirectory $dir0 -ArgumentList $args0
            } else {
                # vMix starts with an empty project; open the preset used last instead, like OBS does.
                # vMix keeps its recent presets in its settings file, newest at the end.
                $preset = ""
                try {
                    $cfg = Get-ChildItem (Join-Path $env:LOCALAPPDATA "StudioCoast_Pty_Ltd") -Recurse -Filter user.config -ErrorAction SilentlyContinue |
                        Where-Object { $_.FullName -match '\\vMix(64)?\.exe_' } | Sort-Object LastWriteTime -Descending | Select-Object -First 1
                    if ($cfg) {
                        $x = [xml](Get-Content -Raw -LiteralPath $cfg.FullName)
                        $list = @($x.SelectNodes("//setting[@name='RecentPresets']/value/ArrayOfString/string") | ForEach-Object { $_.InnerText } |
                            Where-Object { $_ -and (Test-Path -LiteralPath $_) })
                        if ($list.Count -gt 0) { $preset = $list[-1] }
                    }
                } catch { $preset = "" }
                if ($preset) {
                    Start-Process -FilePath $exe -WorkingDirectory $dir0 -ArgumentList ('"' + $preset + '"')
                    Write-Host (" {0}  vMix preset: {1}" -f (Get-Date -Format HH:mm:ss), $preset) -ForegroundColor DarkGray
                } else {
                    Start-Process -FilePath $exe -WorkingDirectory $dir0
                }
            }
            Write-Host (" {0}  opened {1} (asked by the phone)" -f (Get-Date -Format HH:mm:ss), $(if ($query["app"] -eq "obs") { "OBS" } else { "vMix" })) -ForegroundColor Cyan
            Send $stream 200 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("opening"))
            if ($query["app"] -eq "vmix") {
                # when the preset was saved with another video format, vMix asks whether to switch to it:
                # nobody is at the PC, so answer Yes (the preset loads as it was saved)
                $client.Close()
                for ($i = 0; $i -lt 180; $i++) {
                    [System.Threading.Thread]::Sleep(500)
                    $pids = [uint32[]]@(Get-Process vMix64, vMix -ErrorAction SilentlyContinue | ForEach-Object Id)
                    if ($pids.Count -gt 0 -and [VmixScreen]::AnswerFormatQuestion($pids)) { break }
                    # loaded already (no question): its window title then ends with the preset's file name
                    if ($preset -and (Get-Process vMix64, vMix -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowTitle -like ("*" + (Split-Path $preset -Leaf)) })) { break }
                }
            }
            return 0
        } elseif ($path -eq "/screens") {
            # one line per screen: number|width|height|main   (number = Windows' display number)
            $lines = foreach ($s in [System.Windows.Forms.Screen]::AllScreens) {
                $n = ($s.DeviceName -replace '\D', '')
                "{0}|{1}|{2}|{3}" -f $n, $s.Bounds.Width, $s.Bounds.Height, $(if ($s.Primary) { 1 } else { 0 })
            }
            Send $stream 200 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes(($lines | Sort-Object) -join "`n"))
            return 0
        } elseif ($path -eq "/show" -and $query["screen"]) {
            # vMix Fullscreen on, then move it to that screen, full size, on top of everything
            $screen = [System.Windows.Forms.Screen]::AllScreens | Where-Object { ($_.DeviceName -replace '\D', '') -eq $query["screen"] } | Select-Object -First 1
            if (-not $screen) { Send $stream 404 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("no such screen")); return 0 }
            $web = New-Object System.Net.WebClient
            try { [void]$web.DownloadString("$Vmix/api/?Function=FullscreenOn") } finally { $web.Dispose() }
            $pids = [uint32[]]@(Get-Process vMix64, vMix -ErrorAction SilentlyContinue | ForEach-Object Id)
            $b = $screen.Bounds
            $placed = $false
            for ($i = 0; $i -lt 60; $i++) {
                $h = [VmixScreen]::Find($pids)
                if ($h -ne [IntPtr]::Zero) {
                    [void][VmixScreen]::Place($h, $b.X, $b.Y, $b.Width, $b.Height)
                    if ($placed) { break }
                    $placed = $true
                    [System.Threading.Thread]::Sleep(400)   # vMix may move it once more as it opens: place it again
                } else { [System.Threading.Thread]::Sleep(50) }
            }
            if ($placed) { Send $stream 200 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("ok")) }
            else { Send $stream 503 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("vMix Fullscreen window not found")) }
            return 0
        } elseif ($path -eq "/snap" -and $query["input"]) {
            $w = 640; if ($query["w"]) { $w = [int]$query["w"] }
            $img = $null
            try { $img = Get-Snapshot $query["input"] $w } catch { $img = $null }
            if ($img) {
                Send $stream 200 "image/jpeg" $img
                return 1
            }
            Send $stream 503 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("vMix did not give a picture"))
            return 0
        } else {
            Send $stream 404 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("not found"))
            return 0
        }
    } catch {
        return 0
    } finally {
        $client.Close()
    }
}

# ---- Windows Firewall: let the phone reach this helper ----------------------------------
# Adds one rule, "Stream Control helper" (TCP $Port in, all networks). Windows asks for
# permission once; later starts find the rule and ask nothing.
function Invoke-Admin([string]$command) {
    $encoded = [Convert]::ToBase64String([System.Text.Encoding]::Unicode.GetBytes($command))
    try {
        Start-Process powershell -Verb RunAs -WindowStyle Hidden -Wait -ArgumentList "-NoProfile -ExecutionPolicy Bypass -EncodedCommand $encoded"
        return $true
    } catch { return $false }   # the person pressed No
}
if (Get-Command Get-NetFirewallRule -ErrorAction SilentlyContinue) {
    $fwName = "Stream Control helper"
    $hasRule = { [bool](Get-NetFirewallRule -DisplayName $fwName -ErrorAction SilentlyContinue | Where-Object { $_.Enabled -eq "True" -and $_.Action -eq "Allow" }) }
    if (-not (& $hasRule)) {
        Write-Host ""
        Write-Host " Allowing the phone through Windows Firewall (port $Port)." -ForegroundColor Yellow
        Write-Host " Windows will ask for permission once: press Yes." -ForegroundColor Yellow
        [void](Invoke-Admin ("Remove-NetFirewallRule -DisplayName '$fwName' -ErrorAction SilentlyContinue; " +
            "New-NetFirewallRule -DisplayName '$fwName' -Description 'Lets the Stream Control phone app reach the PC helper (pictures, open OBS/vMix).' " +
            "-Direction Inbound -Protocol TCP -LocalPort $Port -Action Allow -Profile Any | Out-Null"))
        if (& $hasRule) { Write-Host " Done: the phone can reach this PC." -ForegroundColor Green }
        else { Write-Host " Not allowed: the phone may get no pictures. Close this window and start the helper again, then press Yes." -ForegroundColor Red }
    }
    # A "block" rule for PowerShell beats any "allow" rule. Windows makes one when its firewall
    # question was answered with Cancel. Offer to switch those off (they can be switched on again
    # in Windows Defender Firewall > Advanced settings > Inbound Rules).
    $blocks = @(Get-NetFirewallRule -Direction Inbound -Action Block -Enabled True -ErrorAction SilentlyContinue | Where-Object {
        ($_ | Get-NetFirewallApplicationFilter -ErrorAction SilentlyContinue).Program -match '\\(Windows)?PowerShell\\v1\.0\\powershell\.exe$|\\pwsh\.exe$' })
    if ($blocks.Count -gt 0) {
        Write-Host ""
        Write-Host " Windows Firewall is BLOCKING PowerShell, so the phone cannot reach this helper:" -ForegroundColor Red
        $blocks | ForEach-Object { Write-Host ("   - {0} ({1})" -f $_.DisplayName, $_.Profile) -ForegroundColor Red }
        $answer = Read-Host " Switch these block rules off? (Y/N)"
        if ($answer -match '^[Yy]') {
            $names = ($blocks | ForEach-Object { "'" + ($_.Name -replace "'", "''") + "'" }) -join ","
            [void](Invoke-Admin "Disable-NetFirewallRule -Name $names")
            $left = @($blocks | ForEach-Object { Get-NetFirewallRule -Name $_.Name -ErrorAction SilentlyContinue } | Where-Object { $_.Enabled -eq "True" })
            if ($left.Count -eq 0) { Write-Host " Done: switched off." -ForegroundColor Green }
            else { Write-Host " Still blocked (Windows did not allow it)." -ForegroundColor Red }
        }
    }
}

# ---- listen and hand each request to a free worker --------------------------------------
if ($WaitPid) {
    # started by an update: wait until the old helper has closed and freed the port
    try { Wait-Process -Id $WaitPid -Timeout 15 -ErrorAction SilentlyContinue } catch {}
    Write-Host " Updated to helper version $HelperVersion." -ForegroundColor Green
}
$self = @{ version = $HelperVersion; script = $PSCommandPath; base = $ReleaseBase; pid = $PID; port = $Port }
$listener = New-Object System.Net.Sockets.TcpListener([System.Net.IPAddress]::Any, $Port)
try { $listener.Start() } catch {
    Write-Host "Port $Port is already in use. Is the helper already running?" -ForegroundColor Red
    Read-Host "Press Enter to close"; exit 1
}
$gate = New-Object System.Threading.SemaphoreSlim(1, 1)
$pool = [runspacefactory]::CreateRunspacePool(1, $Workers)
$pool.Open()

Write-Host ""
Write-Host " Stream Control - PC helper is running." -ForegroundColor Green
Write-Host " The phone can open OBS or vMix on this PC, and shows live pictures from vMix."
Write-Host (" OBS:  {0}" -f $(if ($apps.obs) { $apps.obs } else { "not installed" })) -ForegroundColor DarkGray
Write-Host (" vMix: {0}" -f $(if ($apps.vmix) { $apps.vmix } else { "not installed" })) -ForegroundColor DarkGray
Write-Host " Keep this window open (you can minimise it). Close it to stop."
Write-Host ""
if (Get-Command Get-NetIPAddress -ErrorAction SilentlyContinue) {
    $ips = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue | Where-Object { $_.IPAddress -notlike "127.*" -and $_.IPAddress -notlike "169.254.*" } | ForEach-Object IPAddress
    Write-Host " This PC: $($ips -join ', ')   (port $Port)" -ForegroundColor DarkGray
    $first = @($ips)[0]
    if ($first) { Write-Host " Test from the phone's browser: http://${first}:$Port/ping" -ForegroundColor DarkGray }
}

$running = New-Object System.Collections.ArrayList
$served = 0
$report = 500
while ($true) {
    $client = $listener.AcceptTcpClient()
    $ps = [powershell]::Create()
    $ps.RunspacePool = $pool
    [void]$ps.AddScript($handler).AddArgument($client).AddArgument($Vmix).AddArgument($dir).AddArgument($gate).AddArgument($apps).AddArgument($self)
    [void]$running.Add(@{ ps = $ps; job = $ps.BeginInvoke() })

    # tidy up finished requests
    for ($i = $running.Count - 1; $i -ge 0; $i--) {
        $r = $running[$i]
        if ($r.job.IsCompleted) {
            try { $n = $r.ps.EndInvoke($r.job); if ($n -and $n[-1] -eq 1) { $served++ } } catch {}
            $r.ps.Dispose()
            $running.RemoveAt($i)
            if ($served -ge $report) {
                Write-Host (" {0}  {1} pictures sent" -f (Get-Date -Format HH:mm:ss), $served) -ForegroundColor DarkGray
                $report += 500
            }
        }
    }
}
