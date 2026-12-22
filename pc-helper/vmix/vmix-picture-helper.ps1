# OBS Remote - vMix picture helper
# vMix cannot send pictures over the network, so this small program asks vMix for a
# snapshot of an input (vMix's own SnapshotInput command), makes it small and sends it
# to the phone app. Nothing is installed; close this window to stop it.
#
#   GET /ping                    -> "obs-remote-vmix-helper 9"
#   GET /update                  -> gets the newest helper from the Stream Control GitHub releases (only
#                                   from there), replaces this file and restarts (local network only)
#   GET /obs                     -> OBS's WebSocket port|password from OBS's settings (local network only)
#   GET /apps                    -> pc|NAME, then obs|installed|open and vmix|installed|open (1 or 0)
#   GET /open?app=obs (or vmix)  -> opens OBS or vMix on this PC (only these two programs);
#                                   vMix opens with the preset that was used last
#   GET /listen?app=vmix (or obs) -> live sound as an endless WAV, not compressed (local network only):
#                                   vmix = what vMix plays on this PC; obs = the stream's own audio
#                                   track, sent here by the OBS script (no monitoring needed)
#   GET /screens                 -> this PC's screens, one per line: number|width|height|main
#   GET /show?screen=2           -> vMix Fullscreen on, on screen 2, full size, always on top
#   GET /snap?input=KEY&w=640    -> JPEG of that vMix input (KEY = vMix input key or number)
#   GET /snap?input=output&w=640 -> JPEG of vMix's output (Program with its overlays)
#
# Several pictures are made at the same time (Program, Preview and the small input
# pictures), so none of them waits for the others.
param([int]$Port = 8098, [string]$Vmix = "http://127.0.0.1:8088", [int]$Workers = 10,
      [string]$ObsExe = "", [string]$VmixExe = "", [int]$WaitPid = 0,
      [string]$ReleaseBase = "https://github.com/AlberBM/Universal-Streaming-Remote-Control/releases/latest/download")

# This helper's version. The phone and watch apps ask older helpers to update themselves (/update).
$HelperVersion = 9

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

# ---- sound for the phone ----------------------------------------------------------------
Add-Type @"
using System; using System.Diagnostics; using System.IO; using System.Net; using System.Net.Sockets;
using System.Runtime.InteropServices; using System.Threading;
public static class PcAudio {
    [StructLayout(LayoutKind.Sequential, Pack = 2)] struct Wfx { public ushort tag, ch; public uint rate, bytes; public ushort align, bits, extra; }
    [StructLayout(LayoutKind.Sequential)] struct LoopParams { public int type; public uint pid; public int mode; }
    [StructLayout(LayoutKind.Sequential)] struct Blob { public ushort vt, r1, r2, r3; public int size; public IntPtr data; }

    [ComImport, Guid("72A22D78-CDE4-431D-B8CC-843A71199B6D"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IActivateOp { void GetActivateResult(out int hr, [MarshalAs(UnmanagedType.IUnknown)] out object o); }
    [ComImport, Guid("41D949AB-9862-444A-80F6-C261334DA5EB"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IActivateDone { void ActivateCompleted(IActivateOp op); }
    [ComImport, Guid("94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IAgileObject {}
    [ComImport, Guid("1CB9AD4C-DBFA-4C32-B178-C2F568A703B2"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IAudioClient {
        [PreserveSig] int Initialize(int share, uint flags, long buffer, long period, ref Wfx f, IntPtr session);
        [PreserveSig] int GetBufferSize(out uint n);
        [PreserveSig] int GetStreamLatency(out long l);
        [PreserveSig] int GetCurrentPadding(out uint n);
        [PreserveSig] int IsFormatSupported(int share, IntPtr f, IntPtr closest);
        [PreserveSig] int GetMixFormat(out IntPtr f);
        [PreserveSig] int GetDevicePeriod(out long a, out long b);
        [PreserveSig] int Start();
        [PreserveSig] int Stop();
        [PreserveSig] int Reset();
        [PreserveSig] int SetEventHandle(IntPtr h);
        [PreserveSig] int GetService(ref Guid id, [MarshalAs(UnmanagedType.IUnknown)] out object o);
    }
    [ComImport, Guid("C8ADBD64-E71E-48A0-A4DE-185C395CD317"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface ICapture {
        [PreserveSig] int GetBuffer(out IntPtr data, out uint frames, out uint flags, out ulong pos, out ulong qpc);
        [PreserveSig] int ReleaseBuffer(uint frames);
        [PreserveSig] int GetNextPacketSize(out uint frames);
    }
    [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")] class DeviceEnumerator {}
    [ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IEnumerator { void EnumAudioEndpoints(int flow, uint mask, out IntPtr list); void GetDefaultAudioEndpoint(int flow, int role, out IDevice d); }
    [ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    interface IDevice { void Activate(ref Guid id, uint ctx, IntPtr p, [MarshalAs(UnmanagedType.IUnknown)] out object o); }
    [DllImport("Mmdevapi.dll", ExactSpelling = true, PreserveSig = false)]
    static extern void ActivateAudioInterfaceAsync([MarshalAs(UnmanagedType.LPWStr)] string path, ref Guid id, IntPtr p, IActivateDone done, out IActivateOp op);

    class Done : IActivateDone, IAgileObject {
        public ManualResetEvent Ready = new ManualResetEvent(false);
        public void ActivateCompleted(IActivateOp op) { Ready.Set(); }
    }

    const int RATE = 48000;
    static int listeners = 0;

    static byte[] WavHeader() {
        var m = new MemoryStream(); var w = new BinaryWriter(m); var a = System.Text.Encoding.ASCII;
        w.Write(a.GetBytes("RIFF")); w.Write(-1); w.Write(a.GetBytes("WAVEfmt ")); w.Write(16);
        w.Write((short)1); w.Write((short)2); w.Write(RATE); w.Write(RATE * 4); w.Write((short)4); w.Write((short)16);
        w.Write(a.GetBytes("data")); w.Write(-1);
        return m.ToArray();
    }

    static IAudioClient Open(uint pid) {
        var f = new Wfx { tag = 1, ch = 2, rate = RATE, bytes = RATE * 4, align = 4, bits = 16, extra = 0 };
        var id = typeof(IAudioClient).GUID;
        const uint FLAGS = 0x00020000 | 0x80000000 | 0x08000000;     // loopback, convert to our format
        // only the sound of this program, on whichever sound card it plays (Windows 10 2004 and newer)
        try {
            var lp = new LoopParams { type = 1, pid = pid, mode = 0 };
            IntPtr a = Marshal.AllocHGlobal(12), b = Marshal.AllocHGlobal(Marshal.SizeOf(typeof(Blob)));
            try {
                Marshal.StructureToPtr(lp, a, false);
                Marshal.StructureToPtr(new Blob { vt = 65, size = 12, data = a }, b, false);
                var done = new Done(); IActivateOp op;
                ActivateAudioInterfaceAsync("VAD\\Process_Loopback", ref id, b, done, out op);
                if (done.Ready.WaitOne(3000)) {
                    int hr; object o; op.GetActivateResult(out hr, out o);
                    if (hr >= 0) { var c = (IAudioClient)o; if (c.Initialize(0, FLAGS, 2000000, 0, ref f, IntPtr.Zero) >= 0) return c; }
                }
            } finally { Marshal.FreeHGlobal(a); Marshal.FreeHGlobal(b); }
        } catch {}
        // older Windows: everything the PC plays on its default sound card
        IDevice d; object x;
        ((IEnumerator)new DeviceEnumerator()).GetDefaultAudioEndpoint(0, 0, out d);
        d.Activate(ref id, 23, IntPtr.Zero, out x);
        var e = (IAudioClient)x;
        Marshal.ThrowExceptionForHR(e.Initialize(0, FLAGS, 2000000, 0, ref f, IntPtr.Zero));
        return e;
    }

    /** What the program pid plays, sent until the phone hangs up. False: could not start (nothing was sent). */
    public static bool SendProgram(uint pid, Stream to, byte[] httpHead) {
        if (Interlocked.Increment(ref listeners) > 3) { Interlocked.Decrement(ref listeners); return false; }
        bool started = false;
        var t = new Thread(() => {
            IAudioClient c = null;
            try {
                c = Open(pid);
                object o; var id = typeof(ICapture).GUID;
                Marshal.ThrowExceptionForHR(c.GetService(ref id, out o));
                var cap = (ICapture)o;
                Marshal.ThrowExceptionForHR(c.Start());
                started = true;
                to.Write(httpHead, 0, httpHead.Length);
                var h = WavHeader(); to.Write(h, 0, h.Length);
                var clock = Stopwatch.StartNew(); long sent = 0; var buf = new byte[RATE * 4];
                while (true) {
                    int n = 0; uint frames;
                    while (n < buf.Length / 2 && cap.GetNextPacketSize(out frames) >= 0 && frames > 0) {
                        IntPtr p; uint flags; ulong a, b;
                        if (cap.GetBuffer(out p, out frames, out flags, out a, out b) != 0) break;
                        int len = Math.Min((int)frames * 4, buf.Length - n);
                        if ((flags & 2) != 0) Array.Clear(buf, n, len); else Marshal.Copy(p, buf, n, len);
                        n += len; cap.ReleaseBuffer(frames);
                    }
                    sent += n / 4;
                    // Windows gives nothing while the program is silent: send silence, so the phone stays in time
                    long due = clock.ElapsedMilliseconds * RATE / 1000 - RATE / 5;
                    if (n == 0 && sent < due) {
                        n = (int)Math.Min((due - sent) * 4, buf.Length); Array.Clear(buf, 0, n); sent += n / 4;
                    }
                    if (n > 0) to.Write(buf, 0, n); else Thread.Sleep(8);
                }
            } catch {}                                  // the phone hung up
            finally { try { if (c != null) { c.Stop(); Marshal.ReleaseComObject(c); } } catch {} }
        });
        t.SetApartmentState(ApartmentState.MTA); t.IsBackground = true; t.Start(); t.Join();
        Interlocked.Decrement(ref listeners);
        return started;
    }

    /** OBS's stream track: the OBS script connects to 127.0.0.1:port and sends a WAV; pass it on. */
    public static int SendObs(int port, Stream to, byte[] httpHead) {
        var l = new TcpListener(IPAddress.Loopback, port);
        try { l.Start(1); } catch { return -1; }        // somebody listens already
        try {
            to.Write(httpHead, 0, httpHead.Length);     // the phone now asks OBS to start sending
            for (int i = 0; i < 400 && !l.Pending(); i++) Thread.Sleep(20);
            if (!l.Pending()) return 0;
            using (var c = l.AcceptTcpClient()) {
                c.ReceiveTimeout = 5000;
                var s = c.GetStream(); var buf = new byte[32768]; int n;
                while ((n = s.Read(buf, 0, buf.Length)) > 0) to.Write(buf, 0, n);
            }
        } catch {} finally { l.Stop(); }
        return 1;
    }
}
"@

# ---- the OBS script (same as obs-remote-projectors.lua) ---------------------------------
# When it is installed in OBS, keep it the same as this one: OBS uses it from its next start.
$ObsScript = @'
--[[
OBS Remote helper: lets the Stream Control phone app close projector windows
and listen to the sound OBS streams.

OBS can open a projector when an app asks over obs-websocket, but it has no
way to close one. This script adds a hotkey, "OBS Remote: close projectors",
that closes every OBS projector window. The phone presses it over
obs-websocket (TriggerHotkeyByName), so no key needs to be assigned.

Listening: the hotkey "OBS Remote: listen" sends the stream's own audio track
to the PC helper on this same PC (127.0.0.1:8099), which passes it to the phone.
It does not use OBS's audio monitoring and changes nothing in the stream or in
OBS's settings. It stops by itself when the phone stops listening.
]]

obs = obslua
local ffi = require("ffi")

HOTKEY_NAME = "obsremote.close_projectors"
local hotkey_id = nil

ffi.cdef[[
typedef void* HWND;
typedef unsigned int UINT;
typedef unsigned long DWORD;
HWND FindWindowExW(HWND parent, HWND after, const void* cls, const void* title);
int GetWindowTextW(HWND hwnd, uint16_t* buf, int max);
int IsWindowVisible(HWND hwnd);
DWORD GetWindowThreadProcessId(HWND hwnd, DWORD* pid);
int PostMessageW(HWND hwnd, UINT msg, uintptr_t w, intptr_t l);
DWORD GetCurrentProcessId(void);
int WideCharToMultiByte(UINT cp, DWORD flags, const uint16_t* w, int wlen,
                        char* out, int outlen, const void* def, int* used);
]]
local user32 = ffi.load("user32")
local kernel32 = ffi.load("kernel32")

-- Titles start with the word "Projector" in the language OBS is shown in.
local prefixes = { "Projector", "Fullscreen Projector", "Windowed Projector" }

local function read_title_word(path)
    local f = io.open(path, "r")
    if not f then return nil end
    for line in f:lines() do
        local v = line:match('^Projector%.Title="(.-)"')
        if v then f:close(); return v end
    end
    f:close()
    return nil
end

local function load_prefixes()
    local locale = obs.obs_get_locale() or "en-US"
    -- the script runs with OBS's bin/64bit folder as the working folder
    for _, base in ipairs({ "../../data/obs-studio/locale/", "data/obs-studio/locale/" }) do
        local word = read_title_word(base .. locale .. ".ini")
        if word and word ~= "" then
            table.insert(prefixes, 1, word)
            return
        end
    end
end

local function utf8(buf, n)
    local size = kernel32.WideCharToMultiByte(65001, 0, buf, n, nil, 0, nil, nil)
    local out = ffi.new("char[?]", size + 1)
    kernel32.WideCharToMultiByte(65001, 0, buf, n, out, size, nil, nil)
    return ffi.string(out, size)
end

local function starts_with(s, p)
    return s:sub(1, #p) == p
end

local function close_projectors()
    local me = kernel32.GetCurrentProcessId()
    local pid = ffi.new("DWORD[1]")
    local buf = ffi.new("uint16_t[512]")
    local found = {}
    local hwnd = user32.FindWindowExW(nil, nil, nil, nil)
    while hwnd ~= nil do
        user32.GetWindowThreadProcessId(hwnd, pid)
        if pid[0] == me and user32.IsWindowVisible(hwnd) ~= 0 then
            local n = user32.GetWindowTextW(hwnd, buf, 512)
            if n > 0 then
                local title = utf8(buf, n)
                if not starts_with(title, "OBS ") then
                    for _, p in ipairs(prefixes) do
                        if starts_with(title, p) then
                            table.insert(found, hwnd)
                            break
                        end
                    end
                end
            end
        end
        hwnd = user32.FindWindowExW(nil, hwnd, nil, nil)
    end
    for _, h in ipairs(found) do
        user32.PostMessageW(h, 0x0010, 0, 0) -- WM_CLOSE, as if its X was pressed
    end
    obs.script_log(obs.LOG_INFO, "closed " .. #found .. " projector window(s)")
end

-- ---- listen on the phone -------------------------------------------------------------
LISTEN_NAME = "obsremote.listen"
LISTEN_STOP_NAME = "obsremote.listen_stop"
LISTEN_URL = "tcp://127.0.0.1:8099?timeout=3000000"
local listen_out = nil

-- the audio track that goes to the stream: 1, unless Advanced output mode uses another
local function stream_track()
    local track = 1
    pcall(function()
        local cfg = obs.obs_frontend_get_profile_config()
        if obs.config_get_string(cfg, "Output", "Mode") == "Advanced" then
            track = tonumber(obs.config_get_int(cfg, "AdvOut", "TrackIndex")) or 1
        end
    end)
    if track < 1 or track > 6 then track = 1 end
    return track
end

local function listen_stop()
    obs.timer_remove(listen_check)
    if listen_out ~= nil then
        obs.obs_output_stop(listen_out)
        obs.obs_output_release(listen_out)
        listen_out = nil
    end
end

-- the phone went away: the connection to the helper closed and the output stopped
function listen_check()
    if listen_out ~= nil and not obs.obs_output_active(listen_out) then listen_stop() end
end

local function listen_start()
    listen_stop()
    local track = stream_track()
    local s = obs.obs_data_create()
    obs.obs_data_set_string(s, "url", LISTEN_URL)
    obs.obs_data_set_string(s, "format_name", "wav")         -- sound only, not compressed
    obs.obs_data_set_string(s, "muxer_settings", "flush_packets=1")
    listen_out = obs.obs_output_create("ffmpeg_output", "obsremote_listen", s, nil)
    obs.obs_data_release(s)
    if listen_out == nil then return end
    obs.obs_output_set_mixers(listen_out, 2 ^ (track - 1))
    obs.obs_output_set_media(listen_out, obs.obs_get_video(), obs.obs_get_audio())
    if obs.obs_output_start(listen_out) then
        obs.timer_add(listen_check, 1000)
    else
        obs.script_log(obs.LOG_WARNING, "listen: could not start")
        listen_stop()
    end
end

local function on_listen(pressed) if pressed then listen_start() end end
local function on_listen_stop(pressed) if pressed then listen_stop() end end

function script_unload()
    listen_stop()
end

local function on_hotkey(pressed)
    if pressed then close_projectors() end
end

function script_description()
    return "<b>OBS Remote helper</b><br>Lets the OBS Remote phone app hide (close) projector windows and listen to the stream's sound."
end

function script_load(settings)
    load_prefixes()
    hotkey_id = obs.obs_hotkey_register_frontend(HOTKEY_NAME, "OBS Remote: close projectors", on_hotkey)
    local saved = obs.obs_data_get_array(settings, HOTKEY_NAME)
    obs.obs_hotkey_load(hotkey_id, saved)
    obs.obs_data_array_release(saved)
    -- pressed by the phone app only; no key is saved for these two
    obs.obs_hotkey_register_frontend(LISTEN_NAME, "OBS Remote: listen on the phone", on_listen)
    obs.obs_hotkey_register_frontend(LISTEN_STOP_NAME, "OBS Remote: stop listening", on_listen_stop)
end

function script_save(settings)
    local saved = obs.obs_hotkey_save(hotkey_id)
    obs.obs_data_set_array(settings, HOTKEY_NAME, saved)
    obs.obs_data_array_release(saved)
end
'@  # end of the OBS script
function Update-ObsScript {
    $roots = @(Join-Path $env:APPDATA "obs-studio")
    if ($ObsExe) { $roots += Join-Path (Split-Path (Split-Path (Split-Path $ObsExe))) "config\obs-studio" }
    foreach ($r in $roots) {
        $f = Join-Path $r "scripts\obs-remote-projectors.lua"
        try {
            if (-not (Test-Path -LiteralPath $f)) { continue }
            $want = $ObsScript -replace "`r`n", "`n"
            if (([System.IO.File]::ReadAllText($f) -replace "`r`n", "`n").TrimEnd() -ne $want.TrimEnd()) {
                [System.IO.File]::WriteAllText($f, $want + "`n", (New-Object System.Text.UTF8Encoding $false))
                Write-Host " OBS script updated. If OBS is open, close and open it once." -ForegroundColor Yellow
            }
        } catch { Write-Host " Could not update the OBS script: $($_.Exception.Message)" -ForegroundColor Yellow }
    }
}
Update-ObsScript

# ---- one request, run on its own worker thread ----------------------------------------
$handler = {
    param($client, [string]$Vmix, [string]$dir, $gate, $apps, $self)
    Add-Type -AssemblyName System.Drawing

    function Send($stream, [int]$code, [string]$type, [byte[]]$body) {
        $reason = @{ 200 = "OK"; 403 = "Forbidden"; 500 = "Error"; 404 = "Not Found"; 503 = "Unavailable" }[$code]
        $head = "HTTP/1.1 $code $reason`r`nContent-Type: $type`r`nContent-Length: $($body.Length)`r`nCache-Control: no-store`r`nConnection: close`r`n`r`n"
        $h = [System.Text.Encoding]::ASCII.GetBytes($head)
        $stream.Write($h, 0, $h.Length)
        $stream.Write($body, 0, $body.Length)
    }

    # the phone's own network only (also Tailscale's addresses)
    function Test-Local {
        $from = $client.Client.RemoteEndPoint.Address
        if ($from.IsIPv4MappedToIPv6) { $from = $from.MapToIPv4() }
        $b = $from.GetAddressBytes()
        return [System.Net.IPAddress]::IsLoopback($from) -or $b[0] -eq 10 -or ($b[0] -eq 192 -and $b[1] -eq 168) -or
               ($b[0] -eq 172 -and $b[1] -ge 16 -and $b[1] -le 31) -or ($b[0] -eq 100 -and $b[1] -ge 64 -and $b[1] -le 127)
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
        } elseif ($path -eq "/listen") {
            if (-not (Test-Local)) { Send $stream 403 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("local network only")); return 0 }
            $client.NoDelay = $true
            $head = [System.Text.Encoding]::ASCII.GetBytes("HTTP/1.1 200 OK`r`nContent-Type: audio/wav`r`nCache-Control: no-store`r`nConnection: close`r`n`r`n")
            $who = $client.Client.RemoteEndPoint.Address
            if ($query["app"] -eq "obs") {
                [Console]::WriteLine((" {0}  {1} is listening to OBS" -f (Get-Date -Format HH:mm:ss), $who))
                if ([PcAudio]::SendObs(8099, $stream, $head) -lt 0) { Send $stream 503 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("busy")) }
            } else {
                $p = Get-Process vMix64, vMix -ErrorAction SilentlyContinue | Select-Object -First 1
                if (-not $p) { Send $stream 404 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("vMix is not open")); return 0 }
                [Console]::WriteLine((" {0}  {1} is listening to vMix" -f (Get-Date -Format HH:mm:ss), $who))
                if (-not [PcAudio]::SendProgram([uint32]$p.Id, $stream, $head)) { Send $stream 503 "text/plain" ([System.Text.Encoding]::ASCII.GetBytes("no sound device")) }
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
Write-Host " The phone can also listen to the sound of vMix or OBS (this window says when it does)."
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
