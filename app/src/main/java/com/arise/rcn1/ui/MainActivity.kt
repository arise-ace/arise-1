package com.arise.rcn1.ui

import android.Manifest
import android.content.Intent
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arise.rcn1.App

enum class Tab(val label: String) { CONNECT("Connect"), LIVE("Live"), PROFILES("Profiles"), OUTPUT("Output"), INFO("About") }

class MainActivity : ComponentActivity() {
    private val app get() = application as App

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        handleUsbIntent(intent)
        setContent { RcTheme { Root() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleUsbIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun handleUsbIntent(i: Intent?) {
        when (i?.action) {
            UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                val d: UsbDevice? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                else i.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                // Launched by the system for this device: permission is already granted.
                if (d != null) app.hub.connect(d)
            }
            UsbManager.ACTION_USB_ACCESSORY_ATTACHED -> {
                val a: UsbAccessory? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(UsbManager.EXTRA_ACCESSORY, UsbAccessory::class.java)
                else i.getParcelableExtra(UsbManager.EXTRA_ACCESSORY)
                if (a != null) app.hub.connectAccessory(a)
            }
        }
    }
}

sealed interface Sub {
    data class EditProfile(val id: String) : Sub
    data object Learn : Sub
    data object Calibrate : Sub
}

@Composable
private fun Root() {
    var tab by rememberSaveable { mutableStateOf(Tab.CONNECT) }
    var sub by androidx.compose.runtime.remember { mutableStateOf<Sub?>(null) }
    BackHandler(enabled = sub != null) { sub = null }

    Column(Modifier.fillMaxSize().background(C.Bg).statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AnimatedContent(targetState = sub to tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "nav") { (s, t) ->
                when (s) {
                    is Sub.EditProfile -> ProfileEditor(s.id) { sub = null }
                    Sub.Learn -> LearnButtonsScreen { sub = null }
                    Sub.Calibrate -> CalibrateScreen { sub = null }
                    null -> when (t) {
                        Tab.CONNECT -> ConnectScreen(onLearn = { sub = Sub.Learn }, onCalibrate = { sub = Sub.Calibrate })
                        Tab.LIVE -> LiveScreen()
                        Tab.PROFILES -> ProfilesScreen(onEdit = { sub = Sub.EditProfile(it) })
                        Tab.OUTPUT -> OutputScreen()
                        Tab.INFO -> InfoScreen()
                    }
                }
            }
        }
        if (sub == null) BottomBar(tab) { tab = it }
    }
}

@Composable
private fun BottomBar(current: Tab, onSelect: (Tab) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(C.Bg).padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        Tab.entries.forEach { t ->
            val sel = t == current
            Column(
                Modifier.clip(RoundedCornerShape(10.dp)).clickable { onSelect(t) }.padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(t.label, color = if (sel) C.Text else C.Faint, fontSize = 13.sp)
                Box(Modifier.padding(top = 5.dp).width(18.dp).height(2.dp).clip(RoundedCornerShape(1.dp))
                    .background(if (sel) C.Accent else C.Bg))
            }
        }
    }
}
