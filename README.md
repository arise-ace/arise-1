# RC-N1 Gamepad

Use a **DJI RC-N1** remote (Mini 2 / Mini 3 / Air 2 / Mavic 3 controller) as a game controller on Android.
Real USB communication with the controller — no simulation, no fake detection.

* Reads both sticks and the gimbal dial over USB at ~100 Hz using DJI's DUML protocol.
* Reads button/switch state; bit positions can be learned on your own unit.
* Outputs either a **real system-wide virtual gamepad** (root) or **multi-touch on on-screen controls** (no root).
* Per-game profiles, dead zones, sensitivity, response curves, inversion, calibration, remapping, auto-switch by foreground app.
* Live dashboard with stick visualisers, button lamps, mapped gamepad output, USB round-trip latency and a DUML packet monitor.

See **[docs/RESEARCH.md](docs/RESEARCH.md)** for the protocol research, what is confirmed and what is not.

## Install

Download `RCN1-Gamepad.apk` (in `release/`), allow "Install unknown apps", install. Android 8.0+.

## Connect

1. Cable: RC-N1 **bottom USB-C port** → phone, with a USB-C ↔ USB-C data cable (or USB-A cable + OTG adapter).
   The phone must act as USB host (OTG).
2. Turn the RC-N1 on. Close DJI Fly.
3. Android asks which app should open the DJI device → choose *RC-N1 Gamepad*, allow access.
4. The Connect tab shows **Connected**; the Live tab moves with the sticks.

The cable in the phone holder puts the phone in *accessory* mode (DJI Fly's link). The app probes it,
but the bottom port is the supported path.

## Play

**Rooted phone (best):** Output tab → *Start virtual gamepad*, approve su. "RC-N1 Virtual Gamepad" appears
in the list of gamepads Android can see. Games with controller support (GTA SA, racing, shooters, emulators) just work.
Set the profile output to *Virtual gamepad (root)*.

**No root:** Output tab → *Enable in settings* → turn on *RC-N1 Gamepad touch mapping*. Set the profile output
to *Touch mapping*. Open the game, tap the floating **RC** bubble, drag circles onto the game's joystick and buttons,
choose which RC input drives each one, *Save*.

**Buttons:** Connect tab → *Learn buttons*. Capture a baseline, hold a button, *Detect*, name it (Shutter, Fn, RTH …).

## Build

```
# JDK 17+, Android SDK (platform 35) and NDK 27.2.12479018
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # DUML codec + mapping tests
```

The NDK compiles `app/src/main/cpp/uinput_helper.c` into a small executable per ABI, packaged as
`libuinputhelper.so` so Android extracts it with execute permission.

## Code map

| Path | Role |
|---|---|
| `duml/Duml.kt` | DUML framing, CRC8/CRC16, streaming parser |
| `rc/RcN1Protocol.kt` | RC-N1 commands and channel layout |
| `usb/Transports.kt` | CDC/bulk driver over USB Host API, AOA accessory transport |
| `controller/ControllerHub.kt` | Discovery, permission, handshake/probe, polling loop, stats, auto-reconnect |
| `mapping/` | Profiles, hardware config, mapping engine, persistence |
| `output/GamepadOutput.kt` + `cpp/uinput_helper.c` | Root virtual gamepad via uinput |
| `output/GestureEngine.kt`, `RcAccessibilityService.kt`, `LayoutEditorView.kt` | No-root touch mapping and on-game editor |
| `ui/` | Jetpack Compose screens |

Not affiliated with DJI.
