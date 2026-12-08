@echo off
rem Makes the Stream Control PC helper start by itself (minimised) when you sign in to Windows.
powershell -NoProfile -ExecutionPolicy Bypass -Command "$s=(New-Object -ComObject WScript.Shell).CreateShortcut([Environment]::GetFolderPath('Startup')+'\Stream Control PC helper.lnk'); $s.TargetPath='powershell.exe'; $s.Arguments='-NoProfile -ExecutionPolicy Bypass -WindowStyle Minimized -File \"%~dp0pc-helper.ps1\"'; $s.WindowStyle=7; $s.Save()"
echo.
echo Done. The PC helper will now start by itself when you sign in to Windows,
echo so the phone can open OBS even when nobody is at the PC.
echo To stop that: press Win+R, type shell:startup, delete "Stream Control PC helper".
echo (Keep this folder where it is: the shortcut points here.)
echo.
pause
