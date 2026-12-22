Stream Control - OBS PC helper
==============================
Lets the Stream Control phone app HIDE (close) the Program projector windows it opened.
OBS itself cannot close a projector when an app asks, so this adds a small OBS script that can.

Install (once, on the PC that runs OBS):
  1. Unzip this folder anywhere.
  2. Double-click "Install OBS Remote helper.cmd".
     If OBS is open it asks to close it, adds the script, and opens OBS again.
  3. On the phone: Screens tab > Refresh. A "Hide projectors" button appears.

Safe to run again. It keeps a backup of each scene collection file (*.json.before-obsremote).
To remove: OBS > Tools > Scripts, select obs-remote-projectors.lua, press the minus button.

Open OBS from the phone (optional):
  1. Double-click "Start PC helper". A window opens; keep it open (minimise it).
     The first time, Windows asks for permission to let the phone through the firewall
     (port 8098): press Yes. Later starts do not ask.
  2. When OBS is closed, the phone app shows an "Open OBS" button. Press it: OBS opens
     on this PC and the app connects when it is ready.
  To have it ready every time: double-click "Start PC helper with Windows" once.
  Stop that: Win+R > shell:startup > delete "Stream Control PC helper".
  It only ever opens OBS or vMix (port 8098); the phone cannot run anything else.

Listen to OBS from the phone (Audio tab):
  Needs both parts above: the script in OBS and "Start PC helper" running. You hear the sound
  OBS sends to the stream; OBS's monitoring is not used and the stream is not changed.
  Only devices on the same network can listen, and this window says when somebody does.
  After the helper updates the script, close OBS and open it once.

The helper updates itself (from version 8):
  When the phone or watch app finds the helper on the Wi-Fi, it asks it to fetch the newest
  helper from the Stream Control releases on GitHub. If there is a newer one, the helper
  replaces its file and restarts in a new window. Only asked from the local network, and it
  only ever downloads from the Stream Control releases page.

No more typing the OBS password (helper 7):
  While "Start PC helper" runs, the phone app and the watch app get OBS's WebSocket
  password from OBS's own settings, so you only tap the OBS they found and Connect.
  Only devices on the local network (same Wi-Fi/LAN) can ask for it.
