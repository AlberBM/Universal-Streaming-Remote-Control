# Universal Streaming Remote Control

**Stream Control** turns an Android phone into a remote control for **OBS Studio** or **vMix** running on a PC on the same Wi-Fi. The person running a live stream can switch cameras, check the sound and start the stream from anywhere in the room, without standing at the PC.

The app shows English or Arabic, following the phone's language (it can also be chosen in the app).

**Download:** the newest version is on the [Releases page](https://github.com/AlberBM/Universal-Streaming-Remote-Control/releases/latest). Install `OBS-Remote.apk` on the phone. The app updates itself from the same page (About > Check for updates).

## What it does

- **Finds OBS or vMix by itself** on the Wi-Fi. For OBS you can also scan the QR code in OBS's WebSocket "Show Connect Info".
- **Switcher:** live pictures of every scene or input, Preview and Program, and a TAKE button (cut or transition). Works with OBS Studio Mode on or off.
- **vMix overlays:** overlay buttons 1–4 for each input.
- **Audio:** live sound meters, with MUTED shown in red. **Listen on the phone** plays the program sound of vMix, or the sound OBS sends to the stream, and says if it is good, too quiet, distorted or only on one side.
- **vMix sound:** Audio and M (Master) buttons for each input, and a warning when Master has no sound.
- **Screens:** show the Program output full screen on any monitor or TV connected to the PC, or in a window, and hide it again.
- **Stream:** start and end the live stream (it asks "Are you sure?" first) and set a new stream key and server from the phone.
- **Open OBS or vMix on the PC** from the phone when they are closed. vMix opens with the preset you used last.
- **Help and About pages** in the app, with step-by-step setup guides for OBS and vMix and a list of changes in each version.

## The PC helpers (optional)

Some features need a small helper on the PC. Both are on the Releases page, with instructions inside:

- **OBS-Remote-PC-Helper.zip** – an OBS script that lets the phone hide the Program projector and listen to the stream's sound, and a small helper that lets the phone open OBS.
- **OBS-Remote-vMix-Picture-Helper.zip** – vMix's remote API sends no pictures, so this helper makes the live pictures for the phone. It also sends vMix's sound to the phone, places the Program output on the chosen screen and lets the phone open vMix.

The helpers can only open OBS or vMix, nothing else.

## How it works

- **OBS:** obs-websocket 5 (built into OBS 28 and newer), port 4455.
- **vMix:** the vMix Web API, port 8088.
- **PC helper:** a PowerShell script that listens on port 8098.

Built with Kotlin and Jetpack Compose, OkHttp and ZXing (QR scanning).

| Folder | What is in it |
| --- | --- |
| `app/` | The Android app (Kotlin / Jetpack Compose) |
| `pc-helper/` | The OBS script, its installer and the PC helper |
| `pc-helper/vmix/` | The vMix picture helper |
| `package/` | The English and Arabic user guides |

## Copyright

Copyright © 2026 Alber BM. All rights reserved.

The source code is published here **to be read only**. No one may copy, modify, redistribute or reuse it, in whole or in part, without written permission from Alber BM.

**Anyone may download the released app and helpers from the Releases page and use them, free of charge.** See [LICENSE](LICENSE).

OBS Studio and vMix are products of their own owners. This app is not made by or connected with them.
