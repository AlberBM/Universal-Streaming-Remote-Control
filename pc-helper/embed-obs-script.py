"""Copies obs-remote-projectors.lua into vmix/vmix-picture-helper.ps1 (between the two marker
lines), so a helper that updates itself also brings the newest OBS script. Run after changing it."""
import io, os
here = os.path.dirname(os.path.abspath(__file__))
lua = io.open(os.path.join(here, "obs-remote-projectors.lua"), encoding="utf-8").read().rstrip("\n")
fn = os.path.join(here, "vmix", "vmix-picture-helper.ps1")
t = io.open(fn, encoding="utf-8-sig", newline="").read()
nl = "\r\n" if "\r\n" in t else "\n"
t = t.replace("\r\n", "\n")
a, b = "$ObsScript = @'\n", "\n'@  # end of the OBS script\n"
assert t.count(a) == 1 and t.count(b) == 1 and "\n'@" not in lua
i, j = t.index(a) + len(a), t.index(b)
t = t[:i] + lua + t[j:]
io.open(fn, "w", encoding="utf-8-sig", newline="").write(t.replace("\n", nl))
print("embedded", len(lua), "characters")
