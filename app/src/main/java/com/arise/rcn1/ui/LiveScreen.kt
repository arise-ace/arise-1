package com.arise.rcn1.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arise.rcn1.App
import com.arise.rcn1.controller.LinkStatus
import com.arise.rcn1.mapping.AxisId
import com.arise.rcn1.mapping.InputFrame
import com.arise.rcn1.mapping.PadButton
import com.arise.rcn1.mapping.VirtualButtons

@Composable
fun LiveScreen() {
    val app = App.instance
    val frame by app.hub.frame.collectAsStateWithLifecycle()
    val stats by app.hub.stats.collectAsStateWithLifecycle()
    val link by app.hub.link.collectAsStateWithLifecycle()
    val hw by app.store.hardware.collectAsStateWithLifecycle()
    val profiles by app.store.profiles.collectAsStateWithLifecycle()
    val profile = profiles.firstOrNull { it.id == hw.activeProfileId } ?: profiles.first()
    var showPackets by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Live input", color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("Profile · ${profile.name}", color = C.Dim, fontSize = 13.sp)
            }
            StatusDot(statusColor(link.status)); Spacer(Modifier.width(8.dp))
            Text(link.status.label, color = C.Dim, fontSize = 13.sp)
        }
        if (frame == null) {
            Panel { Body("No live data. Connect the RC-N1 on the Connect tab — every value below comes straight from the controller.") }
        }
        val f = frame
        val dz = { a: AxisId -> profile.tuningFor(a).deadzone }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StickPanel("Left stick", f, AxisId.LX, AxisId.LY, dz(AxisId.LX), Modifier.weight(1f))
            StickPanel("Right stick", f, AxisId.RX, AxisId.RY, dz(AxisId.RX), Modifier.weight(1f))
        }

        Panel(title = "Gimbal dial") {
            AxisBar(f?.tuned?.get(AxisId.DIAL.ordinal) ?: 0f)
            Spacer(Modifier.height(6.dp))
            Text("raw ${f?.raw?.get(AxisId.DIAL.ordinal) ?: "—"}   out %+.3f".format(f?.tuned?.get(AxisId.DIAL.ordinal) ?: 0f), style = Mono.copy(color = C.Dim))
        }

        Panel(title = "Buttons") {
            ButtonGrid(hw.buttons.map { it.id to (it.label + if (it.verified) "" else " ?") }, f)
            Spacer(Modifier.height(10.dp))
            SectionTitle("Stick / dial directions")
            ButtonGrid(VirtualButtons.all().map { it to VirtualButtons.label(it) }, f, small = true)
            Spacer(Modifier.height(6.dp))
            Body("\"?\" = bit position from community research, not yet confirmed on your unit. Use Connect › Learn buttons.", C.Faint)
        }

        Panel(title = "Gamepad output (after mapping)") {
            val pad = f?.pad
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) {
                    KeyValue("LS", if (pad == null) "—" else "%+.2f %+.2f".format(pad.lx, pad.ly))
                    KeyValue("RS", if (pad == null) "—" else "%+.2f %+.2f".format(pad.rx, pad.ry))
                    KeyValue("D-pad", if (pad == null) "—" else "${pad.hatX} ${pad.hatY}")
                }
                Column(Modifier.weight(1f)) {
                    Text("L2", color = C.Dim, fontSize = 12.sp); TriggerBar(pad?.lt ?: 0f)
                    Spacer(Modifier.height(6.dp))
                    Text("R2", color = C.Dim, fontSize = 12.sp); TriggerBar(pad?.rt ?: 0f)
                }
            }
            Spacer(Modifier.height(8.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PadButton.entries.forEach { b -> Lamp(b.label, pad?.buttons?.contains(b) == true || dpadLit(b, pad?.hatX, pad?.hatY), true) }
            }
        }

        Panel(title = "Link performance") {
            KeyValue("Stick updates", "%.0f Hz".format(stats.channelHz))
            KeyValue("Button updates", "%.0f Hz".format(stats.stateHz))
            KeyValue("USB round trip (last)", "%.1f ms".format(stats.rttLastMs))
            KeyValue("USB round trip (avg / peak)", "%.1f / %.1f ms".format(stats.rttAvgMs, stats.rttMaxMs))
            KeyValue("Mapping + output", "%.0f µs".format(stats.processUs))
            KeyValue("Frames OK / CRC errors", "${stats.framesOk} / ${stats.crcErrors}", if (stats.crcErrors > 0) C.Warn else C.Text)
            KeyValue("Timeouts / other frames", "${stats.timeouts} / ${stats.otherFrames}")
            Spacer(Modifier.height(4.dp))
            Body("Round trip = query sent → RC reply decoded. Total input latency ≈ round trip + output stage (uinput ≈ <1 ms, touch mapping ≈ one gesture slice of ${hw.touchFrameMs} ms).", C.Faint)
        }

        Panel(title = "Raw values") {
            AxisId.entries.forEach { a ->
                KeyValue(a.label, if (f == null) "—" else "%4d  cal %+.3f  out %+.3f".format(f.raw[a.ordinal], f.calibrated[a.ordinal], f.tuned[a.ordinal]))
            }
        }

        Panel(title = "Packet monitor") {
            Row { Chip(if (showPackets) "Hide" else "Show DUML frames", showPackets) { showPackets = !showPackets } }
            if (showPackets) {
                val pk by app.hub.packets.collectAsStateWithLifecycle()
                Spacer(Modifier.height(8.dp))
                pk.takeLast(16).forEach { Text(it, style = Mono.copy(fontSize = 10.sp, color = C.Dim)) }
            }
        }
    }
}

private fun dpadLit(b: PadButton, hx: Int?, hy: Int?) = when (b) {
    PadButton.DPAD_UP -> hy == 1; PadButton.DPAD_DOWN -> hy == -1
    PadButton.DPAD_LEFT -> hx == -1; PadButton.DPAD_RIGHT -> hx == 1
    else -> false
}

@Composable
private fun StickPanel(title: String, f: InputFrame?, ax: AxisId, ay: AxisId, deadzone: Float, modifier: Modifier) {
    Panel(modifier, title = title) {
        val x = f?.tuned?.get(ax.ordinal) ?: 0f
        val y = f?.tuned?.get(ay.ordinal) ?: 0f
        val cx = f?.calibrated?.get(ax.ordinal) ?: 0f
        val cy = f?.calibrated?.get(ay.ordinal) ?: 0f
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
            val r = size.minDimension / 2f
            val c = Offset(size.width / 2, size.height / 2)
            drawRoundRect(C.Surface2, cornerRadius = androidx.compose.ui.geometry.CornerRadius(12f), size = size)
            drawCircle(C.Line, r * 0.98f, c, style = Stroke(1.5f))
            drawLine(C.Line, Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1f)
            drawLine(C.Line, Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1f)
            if (deadzone > 0f) drawCircle(C.Faint, r * deadzone, c, style = Stroke(1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))))
            // raw (calibrated) position: faint ring; mapped position: solid accent dot
            drawCircle(C.Dim, 9f, Offset(c.x + cx * r * 0.9f, c.y - cy * r * 0.9f), style = Stroke(2f))
            val p = Offset(c.x + x * r * 0.9f, c.y - y * r * 0.9f)
            drawLine(C.Accent.copy(alpha = 0.35f), c, p, 3f)
            drawCircle(C.Accent, 13f, p)
        }
        Spacer(Modifier.height(8.dp))
        Text("X %+.2f  Y %+.2f".format(x, y), style = Mono)
        Text("raw ${f?.raw?.get(ax.ordinal) ?: "—"} / ${f?.raw?.get(ay.ordinal) ?: "—"}", style = Mono.copy(color = C.Dim, fontSize = 11.sp))
    }
}

@Composable
fun AxisBar(v: Float) {
    Canvas(Modifier.fillMaxWidth().height(22.dp)) {
        drawRoundRect(C.Surface2, size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f))
        val mid = size.width / 2
        drawLine(C.Line, Offset(mid, 0f), Offset(mid, size.height), 2f)
        val w = v * mid
        drawRect(C.Accent, topLeft = Offset(if (w < 0) mid + w else mid, 4f), size = Size(kotlin.math.abs(w), size.height - 8f))
    }
}

@Composable
private fun TriggerBar(v: Float) {
    Canvas(Modifier.fillMaxWidth().height(10.dp)) {
        drawRoundRect(C.Surface2, size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(5f))
        drawRoundRect(C.Accent, size = Size(size.width * v, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(5f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ButtonGrid(items: List<Pair<String, String>>, f: InputFrame?, small: Boolean = false) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { (id, label) -> Lamp(label, f?.pressed(id) == true, small) }
    }
}

@Composable
fun Lamp(label: String, on: Boolean, small: Boolean = false) {
    val bg by animateColorAsState(if (on) C.Accent else C.Surface2, tween(90), label = "lamp")
    Box(
        Modifier.clip(RoundedCornerShape(8.dp)).background(bg)
            .border(1.dp, if (on) C.Accent else C.Line, RoundedCornerShape(8.dp))
            .padding(horizontal = if (small) 8.dp else 12.dp, vertical = if (small) 5.dp else 9.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (on) C.Text else C.Dim, fontSize = if (small) 11.sp else 13.sp) }
}
