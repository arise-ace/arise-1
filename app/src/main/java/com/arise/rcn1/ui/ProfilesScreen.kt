package com.arise.rcn1.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arise.rcn1.App
import com.arise.rcn1.mapping.AxisBinding
import com.arise.rcn1.mapping.AxisId
import com.arise.rcn1.mapping.AxisPart
import com.arise.rcn1.mapping.ButtonBinding
import com.arise.rcn1.mapping.OutputMode
import com.arise.rcn1.mapping.PadAxis
import com.arise.rcn1.mapping.PadButton
import com.arise.rcn1.mapping.Profile
import com.arise.rcn1.mapping.VirtualButtons

@Composable
fun ProfilesScreen(onEdit: (String) -> Unit) {
    val store = App.instance.store
    val profiles by store.profiles.collectAsStateWithLifecycle()
    val hw by store.hardware.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Profiles", color = C.Text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        Body("A profile maps the RC-N1 to a gamepad or to touches for one game. The active profile is used immediately.")
        profiles.forEach { p ->
            val active = p.id == hw.activeProfileId
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.Surface)
                    .border(1.dp, if (active) C.Accent else C.Line, RoundedCornerShape(14.dp))
                    .clickable { store.setActive(p.id) }.padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Text(p.output.label + (p.packageName?.let { " · $it" } ?: ""), color = C.Dim, fontSize = 12.sp)
                    }
                    if (active) Text("ACTIVE", color = C.Accent, fontSize = 11.sp, letterSpacing = 1.2.sp)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Edit", false) { onEdit(p.id) }
                    Chip("Duplicate", false) { store.duplicate(p) }
                    if (profiles.size > 1) Chip("Delete", false) { store.delete(p.id) }
                }
            }
        }
        RcButton("New profile", primary = true) {
            val p = store.createBlank("New profile")
            onEdit(p.id)
        }
        RcButton("Reset to defaults") { store.resetAll() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileEditor(id: String, onBack: () -> Unit) {
    val store = App.instance.store
    val profiles by store.profiles.collectAsStateWithLifecycle()
    val hw by store.hardware.collectAsStateWithLifecycle()
    val p = profiles.firstOrNull { it.id == id } ?: run { onBack(); return }
    fun save(f: (Profile) -> Profile) = store.upsert(f(p))
    var axisSel by remember { mutableStateOf(AxisId.LX) }
    var addSource by remember { mutableStateOf<String?>(null) }

    val buttonSources = hw.buttons.map { it.id to it.label } + VirtualButtons.all().map { it to VirtualButtons.label(it) }
    fun srcLabel(s: String) = buttonSources.firstOrNull { it.first == s }?.second ?: s

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("‹ Back", color = C.Accent, fontSize = 15.sp, modifier = Modifier.clickable { onBack() }.padding(end = 16.dp))
            Text("Edit profile", color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }

        Panel(title = "General") {
            Text("Name", color = C.Dim, fontSize = 12.sp)
            InputField(p.name) { v -> save { it.copy(name = v) } }
            Spacer(Modifier.height(10.dp))
            Text("Game package (auto-switch when this app opens)", color = C.Dim, fontSize = 12.sp)
            InputField(p.packageName ?: "", placeholder = "e.g. com.rockstargames.gtasa") { v -> save { it.copy(packageName = v.trim().ifEmpty { null }) } }
            Spacer(Modifier.height(10.dp))
            Text("Output", color = C.Dim, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutputMode.entries.forEach { m -> Chip(m.label, p.output == m) { save { it.copy(output = m) } } }
            }
        }

        Panel(title = "Analog tuning") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AxisId.entries.forEach { a -> Chip(a.label, axisSel == a) { axisSel = a } }
            }
            Spacer(Modifier.height(8.dp))
            val t = p.tuningFor(axisSel)
            fun setT(nt: com.arise.rcn1.mapping.AxisTuning) = save { it.copy(tuning = it.tuning + (axisSel to nt)) }
            LabeledSlider("Dead zone", t.deadzone, 0f..0.4f, { "%.0f%%".format(it * 100) }) { setT(t.copy(deadzone = it)) }
            LabeledSlider("Sensitivity", t.sensitivity, 0.3f..2.5f, { "%.2fx".format(it) }) { setT(t.copy(sensitivity = it)) }
            LabeledSlider("Response curve", t.curve, 0.5f..3f, { if (it in 0.95f..1.05f) "linear" else "%.2f".format(it) }) { setT(t.copy(curve = it)) }
            LabeledSwitch("Invert axis", t.invert) { setT(t.copy(invert = it)) }
            LabeledSlider("Direction threshold (stick → button)", p.virtualThreshold, 0.2f..0.95f, { "%.0f%%".format(it * 100) }) { v -> save { it.copy(virtualThreshold = v) } }
        }

        Panel(title = "Analog → gamepad axes") {
            p.axisBindings.forEachIndexed { i, b ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${b.source.short}${if (b.part == AxisPart.FULL) "" else if (b.part == AxisPart.POSITIVE) " +" else " −"}  →  ${b.target.label}",
                        color = C.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Chip("Part", false) { save { it.copy(axisBindings = it.axisBindings.toMutableList().also { l -> l[i] = b.copy(part = AxisPart.entries[(b.part.ordinal + 1) % 3]) }) } }
                    Spacer(Modifier.padding(3.dp))
                    Chip("Target", false) { save { it.copy(axisBindings = it.axisBindings.toMutableList().also { l -> l[i] = b.copy(target = PadAxis.entries[(b.target.ordinal + 1) % PadAxis.entries.size]) }) } }
                    Spacer(Modifier.padding(3.dp))
                    Chip("✕", false) { save { it.copy(axisBindings = it.axisBindings.filterIndexed { j, _ -> j != i }) } }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Add axis binding from:", color = C.Dim, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AxisId.entries.forEach { a -> Chip("+ ${a.short}", false) { save { it.copy(axisBindings = it.axisBindings + AxisBinding(a, AxisPart.FULL, PadAxis.LS_X)) } } }
            }
        }

        Panel(title = "Buttons → gamepad buttons") {
            p.buttonBindings.forEachIndexed { i, b ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${srcLabel(b.source)}  →  ${b.target.label}", color = C.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Chip("Target", false) { save { it.copy(buttonBindings = it.buttonBindings.toMutableList().also { l -> l[i] = b.copy(target = PadButton.entries[(b.target.ordinal + 1) % PadButton.entries.size]) }) } }
                    Spacer(Modifier.padding(3.dp))
                    Chip("✕", false) { save { it.copy(buttonBindings = it.buttonBindings.filterIndexed { j, _ -> j != i }) } }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Add: pick an RC input, then a gamepad button", color = C.Dim, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                buttonSources.forEach { (sid, label) -> Chip(label, addSource == sid) { addSource = sid } }
            }
            addSource?.let { src ->
                Spacer(Modifier.height(10.dp))
                Text("${srcLabel(src)} →", color = C.Text, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PadButton.entries.forEach { pb ->
                        Chip(pb.label, false) { save { it.copy(buttonBindings = it.buttonBindings + ButtonBinding(src, pb)) }; addSource = null }
                    }
                }
            }
        }

        Panel(title = "Touch layout") {
            Body("${p.touch.size} on-screen control(s). Positions are edited on top of the game itself: enable touch mapping on the Output tab, open the game, tap the floating RC bubble.")
        }
    }
}

@Composable
fun InputField(value: String, placeholder: String = "", onChange: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp).clip(RoundedCornerShape(10.dp)).background(C.Surface2)
            .border(1.dp, C.Line, RoundedCornerShape(10.dp)).padding(12.dp),
    ) {
        BasicTextField(
            value = text,
            onValueChange = { text = it; onChange(it) },
            singleLine = true,
            textStyle = TextStyle(color = C.Text, fontSize = 15.sp),
            cursorBrush = SolidColor(C.Accent),
            decorationBox = { inner ->
                if (text.isEmpty()) Text(placeholder, color = C.Faint, fontSize = 15.sp)
                inner()
            },
        )
    }
}
