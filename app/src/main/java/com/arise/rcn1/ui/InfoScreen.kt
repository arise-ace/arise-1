package com.arise.rcn1.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun InfoScreen() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("How it works", color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Panel(title = "The hardware") {
            Body("RC-N1 (model RC231, also sold as \"DJI Mini 2 RC\" / WM161b-RC-N1). DJI USB vendor id 0x2CA3. It is not a USB HID gamepad, so Android never lists it as a controller on its own.")
        }
        Panel(title = "Two USB personalities") {
            Body("Bottom USB-C port, phone as host → the RC enumerates a serial function (\"DJI USB VCOM For Protocol\"). This is what the app uses.")
            Body("Phone-holder cable → the RC becomes the USB host and switches the phone into Android Open Accessory mode for DJI Fly. Its framing is undocumented; the app probes it but cannot guarantee it works.")
        }
        Panel(title = "The protocol") {
            Body("Both ports speak DUML, DJI's packet protocol (0x55 header, CRC8 + CRC16). The app sends the commands DJI's own flight simulator uses:")
            Text("06/24 01  enable simulator mode\n06/01     read 5 analog channels\n06/27     read status incl. button bits", style = Mono)
            Body("Analog values run 364 … 1024 … 1684. Sticks and the gimbal dial are confirmed by several independent projects. Button bit positions are only partly known, so they can be learned on your own unit.")
        }
        Panel(title = "Independent of DJI Fly") {
            Body("Yes. The RC answers these commands with no drone linked and without DJI Fly. DJI Fly (or DJI Assistant) must not be holding the USB device at the same time.")
        }
        Panel(title = "Limits") {
            Body("• Physical inputs: 2 sticks, gimbal dial, and the buttons/switch the status reply exposes (shutter/record, photo-video, Fn, RTH, C/N/S switch — exact bits per unit). The power button is not reported.")
            Body("• A system-wide virtual gamepad needs root. Without root, touch mapping is the universal fallback.")
            Body("• Touch mapping latency is one gesture slice (≈16–24 ms) on top of the USB round trip (typically a few ms).")
            Body("• Some games block accessibility gestures or require their own controller support; those cannot be controlled by touch mapping.")
            Body("• The phone must support USB OTG host mode and be able to power or co-exist with the RC (the RC has its own battery).")
        }
        Panel(title = "Credits") {
            Body("Protocol knowledge from the open-source community: DJI_RC-N1_SIMULATOR_FLY_DCL, DJI_RCN1_for_drone_simulators, DjiMini2RCasJoystick, miniDjiController, dji-firmware-tools. Not affiliated with DJI.")
        }
    }
}
