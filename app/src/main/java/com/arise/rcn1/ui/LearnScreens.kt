package com.arise.rcn1.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arise.rcn1.App
import com.arise.rcn1.mapping.AxisCalibration
import com.arise.rcn1.mapping.AxisId
import com.arise.rcn1.mapping.BitCondition
import com.arise.rcn1.mapping.ButtonRule
import com.arise.rcn1.mapping.Defaults
import com.arise.rcn1.rc.RcN1Protocol
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

private const val STATE = RcN1Protocol.CMD_GET_STATE

private class Bit(val offset: Int, val mask: Int, val pressedValue: Int)

/**
 * Finds which bits of the 06/27 reply belong to a physical button: capture a baseline with
 * nothing pressed (also learning which bytes are noisy), then hold the button and detect the
 * bits that consistently changed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LearnButtonsScreen(onBack: () -> Unit) {
    val app = App.instance
    val payloads by app.hub.payloads.collectAsStateWithLifecycle()
    val hw by app.store.hardware.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var baseline by remember { mutableStateOf<ByteArray?>(null) }
    var noise by remember { mutableStateOf<IntArray?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    val detected = remember { mutableStateListOf<Bit>() }
    var status by remember { mutableStateOf("Step 1 · release every button and switch, then capture the baseline.") }
    var target by remember { mutableStateOf<String?>(null) }

    suspend fun sample(ms: Long): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            app.hub.payloads.value[STATE]?.let { out += it }
            delay(40)
        }
        return out
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("‹ Back", color = C.Accent, fontSize = 15.sp, modifier = Modifier.clickable { onBack() }.padding(end = 16.dp))
            Text("Learn buttons", color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        Panel {
            Body("DJI does not publish the RC-N1 button layout. The bits below come straight from the controller's 06/27 status reply. Learning a button binds it to the exact bits that change on YOUR unit.")
        }
        val cur = payloads[STATE]
        Panel(title = "06/27 payload (live)") {
            if (cur == null) Body("No status replies yet — connect the controller first.", C.Warn)
            else BitGrid(cur, baseline, noise)
        }
        Panel(title = "Learning") {
            Body(status, C.Text)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RcButton(if (busy == "base") "Capturing…" else "Capture baseline", primary = baseline == null, enabled = cur != null && busy == null) {
                    scope.launch {
                        busy = "base"
                        val s = sample(1200)
                        if (s.isNotEmpty()) {
                            val b = s.first()
                            val n = IntArray(b.size)
                            s.forEach { x -> for (i in b.indices) if (i < x.size) n[i] = n[i] or ((x[i].toInt() xor b[i].toInt()) and 0xFF) }
                            baseline = b; noise = n; detected.clear()
                            status = "Step 2 · press and HOLD one button (or move the switch), then tap Detect."
                        }
                        busy = null
                    }
                }
                RcButton(if (busy == "det") "Hold…" else "Detect", primary = baseline != null, enabled = baseline != null && busy == null) {
                    scope.launch {
                        busy = "det"
                        val s = sample(700)
                        val b = baseline!!; val n = noise!!
                        detected.clear()
                        if (s.isNotEmpty()) {
                            for (i in b.indices) {
                                var always = 0xFF
                                s.forEach { x -> always = always and (if (i < x.size) (x[i].toInt() xor b[i].toInt()) and 0xFF else 0) }
                                val bits = always and n[i].inv() and 0xFF
                                for (k in 0 until 8) if (bits and (1 shl k) != 0)
                                    detected += Bit(i, 1 shl k, s.last()[i].toInt() and (1 shl k))
                            }
                        }
                        status = if (detected.isEmpty()) "No stable change found. Hold the button the whole time and try again."
                        else "Found ${detected.size} bit(s). Step 3 · choose which input to save them as."
                        busy = null
                    }
                }
            }
            if (detected.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                detected.forEach { Text("payload[%d] mask 0x%02x → %s".format(it.offset, it.mask, if (it.pressedValue != 0) "1" else "0"), style = Mono) }
                Spacer(Modifier.height(10.dp))
                Text("Save as:", color = C.Dim, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    hw.buttons.forEach { r -> Chip(r.label, target == r.id) { target = r.id } }
                    Chip("+ New input", target == "new") { target = "new" }
                }
                target?.let { t ->
                    Spacer(Modifier.height(8.dp))
                    var name by remember(t) { mutableStateOf(hw.buttons.firstOrNull { it.id == t }?.label ?: "Button ${hw.buttons.size + 1}") }
                    Text("Name (e.g. Shutter, Fn, RTH, Photo/Video, C/N/S switch)", color = C.Dim, fontSize = 12.sp)
                    InputField(name) { name = it }
                    Spacer(Modifier.height(8.dp))
                    RcButton("Save input", primary = true) {
                        val conds = detected.map { BitCondition(STATE, it.offset, it.mask, it.pressedValue) }
                        app.store.updateHw { h ->
                            val list = h.buttons.toMutableList()
                            val i = list.indexOfFirst { it.id == t }
                            if (i >= 0) list[i] = list[i].copy(label = name, conditions = conds, verified = true)
                            else list += ButtonRule("u" + UUID.randomUUID().toString().take(5), name, conds, verified = true)
                            h.copy(buttons = list)
                        }
                        app.hub.log("Learned \"$name\": " + conds.joinToString { "p[%d]&0x%02x".format(it.offset, it.mask) })
                        detected.clear(); target = null
                        status = "Saved. Release, then press the next button and tap Detect (the baseline is kept)."
                    }
                }
            }
        }
        Panel(title = "Current inputs") {
            hw.buttons.forEach { r ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.label, color = C.Text, fontSize = 14.sp)
                        Text(r.conditions.joinToString { "p[%d]&0x%02x=0x%02x".format(it.offset, it.mask, it.value) } +
                            if (r.verified) "  · learned" else "  · community default", color = if (r.verified) C.Ok else C.Dim, fontSize = 11.sp)
                    }
                    Chip("✕", false) { app.store.updateHw { h -> h.copy(buttons = h.buttons.filterNot { it.id == r.id }) } }
                }
            }
            Spacer(Modifier.height(8.dp))
            RcButton("Restore community defaults") { app.store.updateHw { it.copy(buttons = Defaults.communityButtons()) } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BitGrid(p: ByteArray, base: ByteArray?, noise: IntArray?) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        p.forEachIndexed { i, b ->
            Column {
                Text("%02d %02x".format(i, b.toInt() and 0xFF), style = Mono.copy(fontSize = 10.sp, color = C.Dim))
                Row {
                    for (k in 7 downTo 0) {
                        val on = (b.toInt() shr k) and 1 == 1
                        val changed = base != null && i < base.size && ((base[i].toInt() xor b.toInt()) shr k) and 1 == 1
                        val noisy = noise != null && i < noise.size && (noise[i] shr k) and 1 == 1
                        val col = when { noisy -> C.Faint; changed -> C.Warn; on -> C.Accent; else -> C.Surface2 }
                        Box(Modifier.padding(1.dp).size(7.dp).clip(RoundedCornerShape(2.dp)).background(col))
                    }
                }
            }
        }
    }
}

@Composable
fun CalibrateScreen(onBack: () -> Unit) {
    val app = App.instance
    val frame by app.hub.frame.collectAsStateWithLifecycle()
    val mins = remember { IntArray(AxisId.entries.size) { Int.MAX_VALUE } }
    val maxs = remember { IntArray(AxisId.entries.size) { Int.MIN_VALUE } }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(frame) {
        frame?.let { f -> for (a in AxisId.entries) { mins[a.ordinal] = minOf(mins[a.ordinal], f.raw[a.ordinal]); maxs[a.ordinal] = maxOf(maxs[a.ordinal], f.raw[a.ordinal]) } }
        tick++
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("‹ Back", color = C.Accent, fontSize = 15.sp, modifier = Modifier.clickable { onBack() }.padding(end = 16.dp))
            Text("Calibrate", color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
        Panel {
            Body("1 · Rotate both sticks around their full range several times and turn the dial to both ends.")
            Body("2 · Let go of everything so the sticks spring back to center.")
            Body("3 · Tap Save. The current (released) position becomes the center.")
        }
        Panel(title = "Captured range  (DJI nominal 364 · 1024 · 1684)") {
            @Suppress("UNUSED_VARIABLE") val t = tick
            AxisId.entries.forEach { a ->
                val lo = mins[a.ordinal]; val hi = maxs[a.ordinal]
                val ok = lo != Int.MAX_VALUE && hi - lo > 900
                KeyValue(a.label, if (lo == Int.MAX_VALUE) "—" else "$lo … ${frame?.raw?.get(a.ordinal)} … $hi", if (ok) C.Ok else C.Dim)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RcButton("Save", primary = true, enabled = frame != null) {
                val f = frame ?: return@RcButton
                app.store.updateHw { h ->
                    h.copy(calibration = AxisId.entries.associateWith { a ->
                        val lo = mins[a.ordinal]; val hi = maxs[a.ordinal]; val c = f.raw[a.ordinal]
                        if (lo == Int.MAX_VALUE || hi - lo < 300 || c <= lo || c >= hi) h.cal(a)
                        else AxisCalibration(lo, c, hi)
                    })
                }
                app.hub.log("Calibration saved")
                onBack()
            }
            RcButton("Reset to nominal") { app.store.updateHw { it.copy(calibration = AxisId.entries.associateWith { AxisCalibration() }) }; onBack() }
        }
    }
}
