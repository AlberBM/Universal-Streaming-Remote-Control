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

The phone can listen to the sound vMix plays on this PC (Audio tab). Only devices on the same
network can, and this window says when somebody listens.

Everything else (switching, TAKE, sound levels, stream, Fullscreen) works without it.

Use (on the PC that runs vMix):
  1. Unzip this folder somewhere it can stay (for example Documents).
  2. Double-click "Start vMix picture helper". A window opens; keep it open (minimise it).
     The first time, Windows asks for permission to let the phone through the firewall
     (port 8098): press Yes. Later starts do not ask.
  3. On the phone: connect to vMix (or Disconnect and connect again). Pictures appear.

Start by itself every time: double-click "Start with Windows" once.
Stop that: Win+R > shell:startup > delete "OBS Remote vMix picture helper".

No pictures on the phone? The helper window shows a test address, for example
http://192.168.1.50:8098/ping. Open it in the phone's browser: it should show
"obs-remote-vmix-helper 9". If it does not open, close the helper, start it again
and press Yes when Windows asks.

Nothing is installed. It adds one firewall rule, "Stream Control helper" (port 8098),
and only reads pictures from vMix.
