@echo off
rem Makes the vMix picture helper start by itself (minimised) when you sign in to Windows.
powershell -NoProfile -ExecutionPolicy Bypass -Command "$s=(New-Object -ComObject WScript.Shell).CreateShortcut([Environment]::GetFolderPath('Startup')+'\OBS Remote vMix picture helper.lnk'); $s.TargetPath='powershell.exe'; $s.Arguments='-NoProfile -ExecutionPolicy Bypass -WindowStyle Minimized -File \"%~dp0vmix-picture-helper.ps1\"'; $s.WindowStyle=7; $s.Save()"
echo.
echo Done. The vMix picture helper will now start by itself when you sign in to Windows.
echo To stop that: press Win+R, type shell:startup, delete "OBS Remote vMix picture helper".
echo (Keep this folder where it is: the shortcut points here.)
echo.
pause
