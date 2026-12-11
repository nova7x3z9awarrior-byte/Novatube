package com.example.auth.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.notifications.NotificationHelper

/**
 * Short-lived non-exported foreground service started when the user switches to the browser
 * approval page so Android keeps the device-code polling coroutine alive reliably.
 * Automatically stops on login success, error, expiry, or user cancellation.
 */
class MobileSignInKeepaliveService : Service() {

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopForegroundCompat()
      stopSelf()
      return START_NOT_STICKY
    }

    val notificationHelper = NotificationHelper(this)
    notificationHelper.ensureChannels()

    val returnIntent =
      Intent(this, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
      }
    val pendingReturnIntent =
      PendingIntent.getActivity(
        this,
        NotificationHelper.SIGNIN_KEEPALIVE_NOTIFICATION_ID,
        returnIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val notification =
      NotificationCompat.Builder(this, NotificationHelper.CHANNEL_SIGNIN)
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setContentTitle(getString(R.string.signin_keepalive_title))
        .setContentText(getString(R.string.signin_keepalive_text))
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setOngoing(true)
        .setSilent(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(pendingReturnIntent)
        .build()

    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        startForeground(
          NotificationHelper.SIGNIN_KEEPALIVE_NOTIFICATION_ID,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
      } else {
        startForeground(NotificationHelper.SIGNIN_KEEPALIVE_NOTIFICATION_ID, notification)
      }
    }.onFailure {
      // Android 14+ may block FGS if app state transitions; stop gracefully without failing login
      stopSelf()
    }

    return START_NOT_STICKY
  }

  private fun stopForegroundCompat() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      stopForeground(STOP_FOREGROUND_REMOVE)
    } else {
      @Suppress("DEPRECATION")
      stopForeground(true)
    }
  }

  override fun onDestroy() {
    stopForegroundCompat()
    super.onDestroy()
  }

  companion object {
    private const val ACTION_START = "com.example.auth.action.START_KEEPALIVE"
    private const val ACTION_STOP = "com.example.auth.action.STOP_KEEPALIVE"

    fun start(context: Context) {
      runCatching {
        val intent =
          Intent(context, MobileSignInKeepaliveService::class.java).apply {
            action = ACTION_START
          }
        ContextCompat.startForegroundService(context, intent)
      }
    }

    fun stop(context: Context) {
      runCatching {
        context.stopService(Intent(context, MobileSignInKeepaliveService::class.java))
      }
    }
  }
}
