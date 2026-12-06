package com.arise.rcn1.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.arise.rcn1.R
import com.arise.rcn1.ui.MainActivity

/**
 * Keeps the process (and therefore the USB polling thread) alive while a game is in the
 * foreground. Type connectedDevice: we hold a runtime-granted USB permission.
 */
class ControllerService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CH, "Controller link", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("RC-N1 controller active")
            .setContentText("Reading sticks and buttons over USB")
            .setOngoing(true)
            .setContentIntent(open)
            .build()
        try {
            ServiceCompat.startForeground(this, 1, n,
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0)
        } catch (e: Exception) {
            // Foreground start can be refused (e.g. background start restrictions). Polling still
            // works while the app or the accessibility service keeps the process alive.
            Log.w("ControllerService", "startForeground failed", e)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        private const val CH = "link"
        fun start(c: Context) {
            try {
                androidx.core.content.ContextCompat.startForegroundService(c, Intent(c, ControllerService::class.java))
            } catch (e: Exception) {
                Log.w("ControllerService", "cannot start", e)
            }
        }
        fun stop(c: Context) { c.stopService(Intent(c, ControllerService::class.java)) }
    }
}
