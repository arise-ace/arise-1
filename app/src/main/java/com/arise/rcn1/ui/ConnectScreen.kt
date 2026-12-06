package com.arise.rcn1.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arise.rcn1.App
import com.arise.rcn1.controller.LinkStatus
import com.arise.rcn1.usb.DjiUsb
import kotlinx.coroutines.delay

fun statusColor(s: LinkStatus) = when (s) {
    LinkStatus.CONNECTED -> C.Ok
    LinkStatus.PROBING, LinkStatus.AWAITING_PERMISSION, LinkStatus.DEVICE_FOUND -> C.Accent
    LinkStatus.STALLED -> C.Warn
    LinkStatus.ERROR, LinkStatus.PERMISSION_DENIED -> C.Err
    LinkStatus.NO_DEVICE -> C.Faint
}

@Composable
fun ConnectScreen(onLearn: () -> Unit, onCalibrate: () -> Unit) {
    val app = App.instance
    val hub = app.hub
    val link by hub.link.collectAsStateWithLifecycle()
    val log by hub.log.collectAsStateWithLifecycle()
    val hw by app.store.hardware.collectAsStateWithLifecycle()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }
    val devices = remember(tick, link) { hub.devices() }
    val accessories = remember(tick, link) { hub.accessories() }
    val live = link.status == LinkStatus.CONNECTED || link.status == LinkStatus.STALLED || link.status == LinkStatus.PROBING

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("DJI RC-N1", color = C.Text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
        Text("Universal controller bridge", color = C.Dim, fontSize = 14.sp)
        Spacer(Modifier.height(4.dp))

        Panel(title = "Connection") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(statusColor(link.status))
                Spacer(Modifier.width(10.dp))
                Text(link.status.label, color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(6.dp))
            Body(link.message)
            Spacer(Modifier.height(10.dp))
            link.device?.let { KeyValue("Device", it) }
            link.transport?.let { KeyValue("Transport", it) }
            link.sender?.let { KeyValue("DUML sender", "0x%02x".format(it)) }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (live) RcButton("Disconnect") { hub.disconnect() }
                else {
                    val dji = devices.firstOrNull { DjiUsb.isDji(it) }
                    val acc = accessories.firstOrNull()
                    RcButton("Connect", primary = true, enabled = dji != null || acc != null) {
                        if (dji != null) hub.connect(dji) else if (acc != null) hub.connectAccessory(acc)
                    }
                    RcButton("Rescan") { hub.rescan() }
                }
            }
            Spacer(Modifier.height(6.dp))
            LabeledSwitch("Auto-connect & reconnect", hw.autoReconnect, "Connect when the RC is plugged in and after link drops") { v ->
                app.store.updateHw { it.copy(autoReconnect = v) }
            }
        }

        Panel(title = "USB devices seen by Android") {
            if (devices.isEmpty() && accessories.isEmpty()) Body("None. Check the cable and that the phone supports USB OTG.")
            devices.forEach { d ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(DjiUsb.describe(d), style = Mono)
                        Text(if (DjiUsb.isDji(d)) "DJI vendor id · ${d.interfaceCount} interface(s)" else "${d.interfaceCount} interface(s)",
                            color = if (DjiUsb.isDji(d)) C.Accent else C.Dim, fontSize = 12.sp)
                    }
                    if (!live) Chip("Probe", false) { hub.connect(d) }
                }
            }
            accessories.forEach { a ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${a.manufacturer} · ${a.model}", style = Mono)
                        Text("USB accessory (AOA) · experimental", color = C.Warn, fontSize = 12.sp)
                    }
                    if (!live) Chip("Probe", false) { hub.connectAccessory(a) }
                }
            }
            if (link.interfaces.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                SectionTitle("Interfaces")
                link.interfaces.forEach { Text(it, style = Mono.copy(fontSize = 11.sp, color = C.Dim)) }
            }
        }

        Panel(title = "Hardware setup") {
            Body("Button bits learned: ${hw.buttons.count { it.verified }} of ${hw.buttons.size} verified.")
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RcButton("Learn buttons", onClick = onLearn)
                RcButton("Calibrate sticks", onClick = onCalibrate)
            }
        }

        Panel(title = "How to connect") {
            Body("1. Use the RC-N1's BOTTOM USB-C port (the charging port) and a USB-C ↔ USB-C data cable, or a USB-A cable with an OTG adapter. The phone must be the USB host.")
            Body("2. Turn the RC-N1 on. It does not need a drone or DJI Fly. Close DJI Fly so it does not grab the USB device.")
            Body("3. Allow the USB permission prompt. The app sends the RC the same DUML commands DJI's simulator uses and starts reading sticks at ~100 Hz.")
            Body("The cable in the phone holder makes the RC the USB host (Android Accessory mode, used by DJI Fly). That link is offered as an experimental probe only.", C.Faint)
        }

        Panel(title = "Event log") {
            if (log.isEmpty()) Body("No events yet.")
            log.takeLast(40).reversed().forEach { Text(it, style = Mono.copy(fontSize = 11.sp, color = C.Dim)) }
        }
    }
}
