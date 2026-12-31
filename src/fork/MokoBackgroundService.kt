package dev.mokogram

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.thunderdog.challegram.Log
import org.thunderdog.challegram.MainActivity
import org.thunderdog.challegram.R
import org.thunderdog.challegram.telegram.TdlibManager
import org.thunderdog.challegram.unsorted.AppContext

/**
 * Persistent low-priority foreground service that keeps TDLib connected in the background
 * for non-FCM forks so real-time notifications arrive even when the UI is closed.
 */
class MokoBackgroundService : Service() {

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    AppContext.init(applicationContext)
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (!MokoPrefs.isBackgroundConnectionEnabled(this)) {
      stopSelf()
      return START_NOT_STICKY
    }

    try {
      startForegroundCompat()
      isRunning = true
    } catch (t: Throwable) {
      Log.w("MokoBackgroundService: startForeground failed", t)
      isRunning = false
      stopSelf()
      return START_NOT_STICKY
    }

    try {
      TdlibManager.instance().refreshBackgroundKeepAlive(true)
    } catch (t: Throwable) {
      Log.w("MokoBackgroundService: failed to refresh TDLib keepAlive", t)
    }

    return START_STICKY
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    super.onTaskRemoved(rootIntent)
    if (MokoPrefs.isBackgroundConnectionEnabled(this)) {
      try {
        TdlibManager.instance().refreshBackgroundKeepAlive(true)
      } catch (_: Throwable) {
      }
    }
  }

  override fun onDestroy() {
    isRunning = false
    super.onDestroy()
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        stopForeground(STOP_FOREGROUND_REMOVE)
      } else {
        @Suppress("DEPRECATION")
        stopForeground(true)
      }
    } catch (_: Throwable) {
    }
  }

  private fun startForegroundCompat() {
    ensureChannel(this)
    val notification = buildNotification(this)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  companion object {
    private const val CHANNEL_ID = "moko_background_service"
    private const val NOTIFICATION_ID = 20260401
    @Volatile
    private var isRunning = false

    @JvmStatic
    fun sync(context: Context) {
      val appContext = context.applicationContext
      val enabled = MokoPrefs.isBackgroundConnectionEnabled(appContext)
      val intent = Intent(appContext, MokoBackgroundService::class.java)
      if (enabled) {
        if (isRunning) return
        try {
          ContextCompat.startForegroundService(appContext, intent)
        } catch (t: Throwable) {
          // On Android 12+, starting an FGS from a background cold start may throw
          // ForegroundServiceStartNotAllowedException; it will start on next foreground resume.
          Log.w("MokoBackgroundService: unable to start right now", t)
        }
      } else {
        isRunning = false
        try {
          appContext.stopService(intent)
        } catch (_: Throwable) {
        }
        try {
          TdlibManager.instance().refreshBackgroundKeepAlive(false)
        } catch (_: Throwable) {
        }
      }
    }

    @JvmStatic
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
      val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        ?: return true
      return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    @JvmStatic
    fun requestIgnoreBatteryOptimizations(context: Context) {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
      val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      try {
        context.startActivity(intent)
      } catch (_: Throwable) {
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
          context.startActivity(fallback)
        } catch (_: Throwable) {
        }
      }
    }

    private fun ensureChannel(context: Context) {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
      val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
      if (nm.getNotificationChannel(CHANNEL_ID) != null) return
      val channel = NotificationChannel(
        CHANNEL_ID,
        context.getString(R.string.moko_bg_channel_name),
        NotificationManager.IMPORTANCE_MIN
      ).apply {
        description = context.getString(R.string.moko_bg_channel_desc)
        setShowBadge(false)
        enableLights(false)
        enableVibration(false)
        setSound(null, null)
      }
      nm.createNotificationChannel(channel)
    }

    private fun buildNotification(context: Context): Notification {
      val launchIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
      val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
      val contentIntent = PendingIntent.getActivity(context, 0, launchIntent, pendingFlags)

      return NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(R.drawable.moko_ic_notification_24)
        .setContentTitle(context.getString(R.string.moko_bg_notif_title))
        .setContentText(context.getString(R.string.moko_bg_notif_text))
        .setOngoing(true)
        .setSilent(true)
        .setShowWhen(false)
        .setPriority(NotificationCompat.PRIORITY_MIN)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .setContentIntent(contentIntent)
        .build()
    }
  }
}

class MokoBootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    if (
      action == Intent.ACTION_BOOT_COMPLETED ||
      action == Intent.ACTION_MY_PACKAGE_REPLACED
    ) {
      val appContext = context.applicationContext
      AppContext.init(appContext)
      if (MokoPrefs.isBackgroundConnectionEnabled(appContext)) {
        MokoBackgroundService.sync(appContext)
      }
    }
  }
}
