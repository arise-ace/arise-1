package com.arise.rcn1.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arise.rcn1.App
import com.arise.rcn1.mapping.OutputMode
import com.arise.rcn1.output.PadStatus
import com.arise.rcn1.output.RcAccessibilityService
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OutputScreen() {
    val app = App.instance
    val ctx = LocalContext.current
    val hw by app.store.hardware.collectAsStateWithLifecycle()
    val profiles by app.store.profiles.collectAsStateWithLifecycle()
    val profile = profiles.firstOrNull { it.id == hw.activeProfileId } ?: profiles.first()
    val pad by app.gamepad.info.collectAsStateWithLifecycle()
    val a11y by RcAccessibilityService.running.collectAsStateWithLifecycle()
    val fg by RcAccessibilityService.foreground.collectAsStateWithLifecycle()
    var gamepads by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(Unit) { while (true) { gamepads = app.hub.androidGamepads(); delay(1000) } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Output", color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Body("Android does not let a normal app inject gamepad events into other apps. Two legitimate routes are implemented; pick one per profile.")

        Panel(title = "Active profile · ${profile.name}") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutputMode.entries.forEach { m -> Chip(m.label, profile.output == m) { app.store.upsert(profile.copy(output = m)) } }
            }
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                profiles.forEach { p -> Chip(p.name, p.id == profile.id) { app.store.setActive(p.id) } }
            }
            LabeledSwitch("Switch profile by foreground app", hw.autoSwitchByApp, "Needs the accessibility service · now: ${fg ?: "unknown"}") { v ->
                app.store.updateHw { it.copy(autoSwitchByApp = v) }
            }
        }

        Panel(title = "A · Virtual gamepad (root)") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(when (pad.status) { PadStatus.RUNNING -> C.Ok; PadStatus.STARTING -> C.Accent; PadStatus.FAILED -> C.Err; else -> C.Faint })
                Spacer(Modifier.width(10.dp))
                Text(pad.message, color = C.Text, fontSize = 14.sp)
            }
            Spacer(Modifier.height(8.dp))
            Body("Creates \"RC-N1 Virtual Gamepad\" (Xbox 360 layout) through Linux uinput. Every game with controller support — GTA San Andreas, most racing and shooter games — sees a real controller. Requires a rooted phone (Magisk / KernelSU).")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (pad.status == PadStatus.RUNNING || pad.status == PadStatus.STARTING) RcButton("Stop") { app.gamepad.stop() }
                else RcButton("Start virtual gamepad", primary = true) { app.gamepad.start() }
            }
            Spacer(Modifier.height(10.dp))
            SectionTitle("Gamepads Android can see right now")
            if (gamepads.isEmpty()) Body("None. (The RC-N1 itself never appears here: it is not a HID gamepad.)")
            gamepads.forEach { Text(it, style = Mono) }
        }

        Panel(title = "B · Touch mapping (no root)") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(if (a11y) C.Ok else C.Faint); Spacer(Modifier.width(10.dp))
                Text(if (a11y) "Accessibility service enabled" else "Accessibility service off", color = C.Text, fontSize = 14.sp)
            }
            Spacer(Modifier.height(8.dp))
            Body("Plays games that only have on-screen controls. Sticks drive virtual joysticks or a camera-drag area, buttons press on-screen buttons — using Android's accessibility gesture API. Set this profile's output to \"Touch mapping\".")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RcButton(if (a11y) "Accessibility settings" else "Enable in settings", primary = !a11y) {
                    ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                RcButton("Edit layout", enabled = a11y) { RcAccessibilityService.instance?.showEditor() }
            }
            Spacer(Modifier.height(8.dp))
            Body("Tip: open your game, then tap the floating RC bubble to place controls over the game's own buttons.", C.Faint)
            LabeledSlider("Gesture slice", hw.touchFrameMs.toFloat(), 8f..60f, { "${it.toInt()} ms" }) { v ->
                app.store.updateHw { it.copy(touchFrameMs = v.toInt()) }
            }
            Body("Shorter slices = lower latency but more work for the system. 16–24 ms suits most phones.", C.Faint)
        }

        Panel(title = "Not possible without system privileges") {
            Body("• Injecting key / motion events into other apps (INJECT_EVENTS is a signature permission).")
            Body("• Creating a virtual input device without root (uinput is restricted to system/root).")
            Body("• ADB / Shizuku can inject events but they carry no real gamepad device, so most games ignore them — not implemented.")
        }
    }
}
