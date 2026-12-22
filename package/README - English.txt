STREAM CONTROL  -  version 2.6
Control OBS or vMix from your phone
Created by: Alber BM
Downloads and updates: github.com/AlberBM/Universal-Streaming-Remote-Control/releases
==========================================================================

WHAT IS IN THIS PACKAGE
-----------------------
  Stream Control 2.6.apk   The phone app (Android).
  OBS\                     The PC helper for OBS (hide the Program screen, open OBS from the phone).
  vMix\                    The picture helper for vMix (live pictures, choosing the screen,
                           opening vMix from the phone).
  README - English.txt     This file.
  README - Arabic.txt      The same in Arabic.

You only need the folder for the program you use: OBS or vMix.


PART 1 - INSTALL THE APP ON THE PHONE
-------------------------------------
  1. Copy "Stream Control 2.6.apk" to the phone (cable, WhatsApp to yourself, Google Drive...).
  2. Open it on the phone and press Install.
  3. If the phone says it can't install apps from this source:
     press Settings, turn on "Allow from this source", go back and press Install.
  4. Later updates come from inside the app: About tab > Check for updates.


PART 2 - USING OBS
------------------
Step 1 - Turn on OBS's remote control (once)
  - Open OBS on the PC.
  - Menu Tools > WebSocket Server Settings.
  - Tick "Enable WebSocket server" and press Apply.
  - Keep this window open: the next step uses its "Show Connect Info" button.

Step 2 - Connect the phone
  - Put the phone on the same Wi-Fi as the PC.
  - In OBS press "Show Connect Info". A QR code appears.
  - In the app tap "Scan QR code from OBS" and point the camera at it. That's all.
  - No camera? Tap the OBS the app found, type the password from Connect Info, then Connect.
  - Easiest, no password at all: run the PC helper on the OBS PC (Step 6, "Start PC helper").
    Then tap the OBS the app found and Connect: the app gets the password from OBS by itself.
  - Next time the app connects by itself.

Step 3 - Switch cameras (Switcher tab)
  - Red = Program (what is live). Green = Preview (what comes next).
  - Tap a scene to put it in Preview, then press TAKE to send it live.
  - Hold a scene to switch to it straight away.
  - Tap a big picture to make it bigger.

Step 4 - Check the sound (Audio tab)
  - Talk or play something: the bars should move.
  - MUTED in red means that sound is off in OBS.
  - "Listen on the phone" plays the sound OBS sends to the stream (no monitoring needed) and
    says if it is good, too quiet, distorted or only on one side. It needs step 6 done and
    "Start PC helper" running. Use headphones near the microphones.

Step 5 - Show the Program on a screen (Screens tab)
  - Press "Show Program" next to a screen connected to the PC (for example the TV).
  - Or "Open window" for a window you can move.
  - To hide it again from the phone, install the PC helper (step 6).

Step 6 - Install the OBS PC helper (once, to hide the Program screen)
  - Copy the "OBS" folder from this package to the OBS PC.
  - Double-click "Install OBS Remote helper".
  - If Windows says "Windows protected your PC": More info > Run anyway.
  - If OBS is open it asks to close it: type Y and press Enter. OBS opens again by itself.
  - When it says Done, press any key.
  - On the phone: Screens tab > Refresh. The "Hide projectors" button appears.
  - To open OBS from the phone: double-click "Start PC helper" in the same folder
    and keep its window open. Double-click "Start PC helper with Windows" once so it
    is always ready. Then, when OBS is closed, the app shows an "Open OBS" button.

Step 7 - Start and end the stream (Stream tab)
  - Uses the stream settings already saved in OBS.
  - New stream key? Press "Stream key", paste the key, Save.
    Keep the server as it is to stay on the service chosen in OBS (YouTube, Facebook...).
  - The app asks "Are you sure?" before starting or ending.

If something is wrong (OBS)
  - OBS not found: same Wi-Fi? OBS open? WebSocket server on?
    Windows may ask to allow OBS through the firewall: allow it.
  - Blurry picture on the TV: OBS Settings > Video > Base (Canvas) Resolution 1920x1080.


PART 3 - USING vMIX
-------------------
Step 1 - Turn on vMix's remote control (once)
  - Open vMix on the PC.
  - It is on by default: Settings > Web Controller, port 8088.
  - If Windows asks to allow vMix through the firewall, press Allow.

Step 2 - Connect the phone
  - Put the phone on the same Wi-Fi as the PC.
  - Tap the "vMix" the app found, then Connect.
  - Username and password: only if you set them in vMix's Web Controller settings.
  - Not found? Type the PC's address with :8088 at the end, e.g. 192.168.1.20:8088
  - Next time the app connects by itself.

Step 3 - The vMix picture helper (for live pictures and choosing the screen)
  - vMix can't send pictures by itself, so a small helper runs on the vMix PC.
  - Copy the "vMix" folder from this package to the vMix PC.
  - Double-click "Start vMix picture helper".
    If Windows protects it: More info > Run anyway.
  - The first time, Windows asks for permission to let the phone through the firewall:
    press Yes. Later starts do not ask.
  - Keep its window open (minimised is fine). Pictures appear on the phone in a few seconds.
  - To start it with Windows every time: double-click "Start with Windows" once.
  - The helper also lets the phone open vMix: when vMix is closed, the app shows
    an "Open vMix" button. vMix opens with the preset you used last (like OBS).
  - vMix keeps the stream settings inside the preset: after changing the stream key,
    press Save in vMix so it is still there next time.

Step 4 - Switch inputs (Switcher tab)
  - Red = Program (what is live). Green = Preview (what comes next).
  - Tap an input to put it in Preview, then TAKE: it goes live with vMix's first transition.
  - Hold an input to cut to it straight away.
  - 1 2 3 4 under an input are vMix's overlay buttons (for example a logo).
    Tap to put it on, tap again to take it off. Orange = on.

Step 5 - Check the sound (Audio tab)
  - Master and every input with sound have a level bar.
  - MUTED in red means that sound is off in vMix.
  - Audio (also under each input in the Switcher tab) turns an input's sound on or off, like the
    Audio button in vMix. M sends it to Master = the stream. Both must be green.
  - "no audio" under a camera: in vMix open its settings and tick "Audio Enabled".
  - "Listen on the phone" plays what vMix plays on the PC and says if it is good, too quiet,
    distorted or only on one side (the picture helper must be running). Use headphones.
  - A warning appears at the top when Master has no sound.

Step 6 - Program on a screen (Screens tab)
  - The tab lists the vMix PC's screens (the picture helper must be running).
  - "Show Program" next to a screen: the Program fills that screen and stays on top
    of every window.
  - "Hide" turns it off.

Step 7 - Start and end the stream (Stream tab)
  - Uses the stream settings already saved in vMix.
  - New stream key? Press "Stream key", paste the key (and the server if it changed), Save.
    It goes to vMix's first stream destination.
  - The app asks "Are you sure?" before starting or ending.

If something is wrong (vMix)
  - vMix not found: same Wi-Fi? vMix open? Allowed through the Windows firewall?
  - Helper running but no pictures? Its window shows a test address: open it in the
    phone's browser. If it does not open, close the helper, start it again, press Yes.
  - "No picture": start the vMix picture helper on the vMix PC (step 3).


GOOD TO KNOW
------------
  - The PC helper keeps itself up to date: when the phone or watch app finds it, it asks it
    to fetch the newest helper from the Stream Control releases and restart (a new window
    opens). This works from helper version 8 on; older helpers must be replaced by hand once.
  - OBS or vMix closed? The app shows an "Open OBS" / "Open vMix" button when the
    PC helper runs on the PC. It opens it and connects when it is ready.
  - The phone's Back button returns to the Switcher tab.
  - Language: About tab > English / Arabic.
  - The full guide is also inside the app: Help tab (OBS and vMix).
