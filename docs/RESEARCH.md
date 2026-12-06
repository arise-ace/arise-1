# DJI RC-N1 as an Android game controller — research notes

Everything here was checked against public, independent sources before any code was written.
Where something is not confirmed, it says so.

## 1. Hardware

| Item | Finding | Confidence |
|---|---|---|
| Model | RC-N1, model RC231. Same unit ships with Mini 2 / Mini 3 / Air 2 / Air 2S / Mavic 3 ("DJI Mini 2 RC", WM161b-RC-N1) | Confirmed |
| USB vendor | SZ DJI Technology, VID `0x2CA3` | High (DJI's registered VID; the app also matches by manufacturer string and can probe any device) |
| Inputs | 2 self-centring sticks, gimbal dial (left shoulder), shutter/record button, photo/video toggle, Fn/customisable button, RTH/flight-pause button, C/N/S mode switch, power button | Confirmed (DJI manual) |
| Is it a USB HID gamepad? | **No.** Android never lists it as an `InputDevice`; the app shows this live on the Output tab | Confirmed |

## 2. Two USB personalities

* **Bottom USB-C port (phone/PC is USB host).** The RC enumerates a CDC-ACM serial function that
  Windows names *"DJI USB VCOM For Protocol"*. Every working RC-N1 joystick project uses this port.
  On Android the app drives it with the USB Host API (own minimal CDC driver, no library).
* **Phone-holder cable (RC is USB host).** The RC switches the phone into Android Open Accessory
  (AOA) mode — that is how DJI Fly receives the "Open DJI Fly for this accessory?" prompt.
  The framing DJI uses on this link is undocumented. The app opens it and probes for DUML, and
  reports plainly if nothing comes back. Treat it as experimental.

## 3. Protocol (DUML v1)

Frame: `55 | len(10 bit)+ver | CRC8(hdr, seed 0x77) | sender | receiver | seq(2) | type | set | id | payload | CRC16(seed 0x3692)`.

Commands used (from MITM of DJI Flight Simulator by the community):

| Command | Bytes sent (sender 0x0a → RC 0x06) | Reply |
|---|---|---|
| Enable simulator mode | `06/24` payload `01` | ack; without it, stick data is very slow |
| Read channels | `06/01` | 38-byte frame, u16 LE at packet offsets 13 (RH), 16 (RV), 19 (LV), 22 (LH), 25 (dial). Range 364 … 1024 … 1684 |
| Read status | `06/27` | 58-byte frame containing button bits (community map: packet bytes 27–29) |

The app's unit tests reproduce the captured packets `55 0d 04 33 0a 06 eb 34 40 06 01 74 24`,
`55 0d 04 33 0a 0e 03 00 40 06 01 f4 4a` and `55 0d 04 33 0a 0e 02 00 40 06 27 84 05` byte for byte,
which validates the CRC implementation and the frame builder.

**Buttons:** only one project (DjiMini2RCasJoystick) decodes buttons, with masks that look
firmware-specific. The app therefore ships those as *unverified defaults* and adds a
**Learn buttons** tool that finds the bits that change on your own unit.

## 4. Can Android receive the inputs? Independent of DJI Fly?

Yes, through USB Host on the bottom port, with any phone that supports USB OTG host mode.
No drone, DJI account or DJI Fly is needed. DJI Fly / DJI Assistant must not hold the device at the
same time (only one app can claim a USB interface).

## 5. Can an app expose those inputs to other apps?

| Route | Works? | Notes |
|---|---|---|
| Inject KeyEvents/MotionEvents into other apps | No | `INJECT_EVENTS` is a signature permission |
| `VirtualDeviceManager` / virtual input devices | No | Needs system / companion-device privileges |
| ADB or Shizuku `injectInputEvent` | Partly | Events carry no real gamepad device, most game engines ignore them — not implemented |
| **Linux uinput virtual gamepad** | **Yes, with root** | Creates a real `InputDevice` (Xbox 360 layout, VID 045e PID 028e). Every game with controller support sees it. Implemented |
| **AccessibilityService gestures** | **Yes, no root** | Multi-touch emulation of on-screen controls (continued strokes, API 26+). Implemented |
| External hardware bridge | Possible | e.g. an ESP32-S3 / RP2040 acting as USB host to the RC and USB/Bluetooth HID gamepad to the phone. Not needed for the two routes above; noted as an option if a phone cannot do OTG |

## 6. Limitations

* Root is required for a true system-wide gamepad; touch mapping is the no-root fallback.
* Touch mapping adds one gesture slice of latency (≈16–24 ms) and some games reject accessibility gestures.
* Power button is not reported over DUML.
* Phone-holder (AOA) port: not guaranteed.
* Not tested on every RC-N1 firmware; the packet monitor and learning tools exist to adapt on-device.

## Sources

* IvanYaky / Miniontoby — DJI_RC-N1_SIMULATOR_FLY_DCL (RC-N1 → Xbox 360 via vgamepad)
* pverhaert — DJI_RCN1_for_drone_simulators (packet layout, timing)
* usatenko — DjiMini2RCasJoystick (Linux uinput, button bits)
* hjstn — miniDjiController (known working pings)
* o-gs — dji-firmware-tools (DUML framing / CRCs)
* Android docs — USB host & accessory, AccessibilityService.dispatchGesture, Android Open Accessory
