Stream Control - vMix picture helper
====================================
vMix cannot send pictures to a phone by itself. This small helper asks vMix for
snapshots of your inputs and sends them to the Stream Control app, so you see live
pictures of Program, Preview and every input.
It also lets the phone choose which screen shows the Program (Screens tab):
full screen and always on top.

It also lets the phone open vMix: when vMix is closed, the app shows an "Open vMix" button.
vMix then opens with the preset you used last (like OBS), not an empty project.
Stream settings are saved inside the preset: after changing the stream key, press Save in vMix.

Everything else (switching, TAKE, sound levels, stream, Fullscreen) works without it.

Use (on the PC that runs vMix):
  1. Unzip this folder somewhere it can stay (for example Documents).
  2. Double-click "Start vMix picture helper". A window opens; keep it open (minimise it).
     If Windows asks to allow it through the firewall, press Allow (Private networks).
  3. On the phone: connect to vMix (or Disconnect and connect again). Pictures appear.

Start by itself every time: double-click "Start with Windows" once.
Stop that: Win+R > shell:startup > delete "OBS Remote vMix picture helper".

Nothing is installed. It uses port 8098 and only reads pictures from vMix.
