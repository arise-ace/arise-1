package com.arise.rcn1.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object C {
    val Bg = Color(0xFF0B0C0E)
    val Surface = Color(0xFF131518)
    val Surface2 = Color(0xFF1A1D21)
    val Line = Color(0xFF262A30)
    val Text = Color(0xFFF2F4F7)
    val Dim = Color(0xFF8A919C)
    val Faint = Color(0xFF555C66)
    val Accent = Color(0xFF4C8DFF)
    val AccentDim = Color(0xFF1C2B45)
    val Ok = Color(0xFF3DD68C)
    val Warn = Color(0xFFF5B84C)
    val Err = Color(0xFFF26D6D)
}

val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = C.Text)

@Composable
fun RcTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Accent, onPrimary = Color.White, background = C.Bg, surface = C.Surface,
            onSurface = C.Text, onBackground = C.Text, surfaceVariant = C.Surface2, outline = C.Line,
            secondary = C.Accent, error = C.Err,
        ),
        content = content,
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier = modifier.padding(bottom = 8.dp), color = C.Dim,
        fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Medium)
}

@Composable
fun Panel(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(C.Surface)
            .border(1.dp, C.Line, RoundedCornerShape(14.dp))
            .padding(16.dp),
    ) {
        if (title != null) SectionTitle(title)
        content()
    }
}

@Composable
fun StatusDot(color: Color) {
    val c by animateColorAsState(color, tween(300), label = "dot")
    Box(Modifier.size(8.dp).clip(CircleShape).background(c))
}

@Composable
fun KeyValue(k: String, v: String, valueColor: Color = C.Text) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(k, color = C.Dim, fontSize = 13.sp)
        Text(v, style = Mono.copy(color = valueColor, fontSize = 13.sp))
    }
}

@Composable
fun RcButton(text: String, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val bg = if (primary) C.Accent else C.Surface2
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) bg else C.Surface2.copy(alpha = 0.5f))
            .border(BorderStroke(1.dp, if (primary) C.Accent else C.Line), RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (enabled) (if (primary) Color.White else C.Text) else C.Faint,
            fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) C.AccentDim else C.Surface2)
            .border(1.dp, if (selected) C.Accent else C.Line, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) { Text(text, color = if (selected) C.Text else C.Dim, fontSize = 12.sp) }
}

@Composable
fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, format: (Float) -> String, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = C.Dim, fontSize = 13.sp)
            Text(format(value), style = Mono)
        }
        Slider(value, onChange, valueRange = range,
            colors = SliderDefaults.colors(thumbColor = C.Text, activeTrackColor = C.Accent, inactiveTrackColor = C.Line))
    }
}

@Composable
fun LabeledSwitch(label: String, checked: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = C.Text, fontSize = 14.sp)
            if (sub != null) Text(sub, color = C.Dim, fontSize = 12.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = C.Accent,
            checkedThumbColor = Color.White, uncheckedTrackColor = C.Surface2, uncheckedBorderColor = C.Line))
    }
}

@Composable
fun Body(text: String, color: Color = C.Dim) = Text(text, color = color, fontSize = 13.sp, lineHeight = 19.sp)
