--[[
OBS Remote helper: lets the OBS Remote phone app close projector windows.

OBS can open a projector when an app asks over obs-websocket, but it has no
way to close one. This script adds a hotkey, "OBS Remote: close projectors",
that closes every OBS projector window. The phone presses it over
obs-websocket (TriggerHotkeyByName), so no key needs to be assigned.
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

local function on_hotkey(pressed)
    if pressed then close_projectors() end
end

function script_description()
    return "<b>OBS Remote helper</b><br>Lets the OBS Remote phone app hide (close) projector windows."
end

function script_load(settings)
    load_prefixes()
    hotkey_id = obs.obs_hotkey_register_frontend(HOTKEY_NAME, "OBS Remote: close projectors", on_hotkey)
    local saved = obs.obs_data_get_array(settings, HOTKEY_NAME)
    obs.obs_hotkey_load(hotkey_id, saved)
    obs.obs_data_array_release(saved)
end

function script_save(settings)
    local saved = obs.obs_hotkey_save(hotkey_id)
    obs.obs_data_set_array(settings, HOTKEY_NAME, saved)
    obs.obs_data_array_release(saved)
end
