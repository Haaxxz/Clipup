package app.clipboard.board

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/**
 * Foreground capture service: listens for primary-clip changes and keeps
 * the process alive so Android lets the reads through as often as
 * possible. Also owns the edge bubble and the persistent notification
 * with an "Open board" action.
 */
class CaptureService : Service() {

    private lateinit var clipboard: ClipboardManager
    private val listener = ClipboardManager.OnPrimaryClipChangedListener {
        CaptureEngine.tryCapture(this, "clipboard-change")
    }

    override fun onCreate() {
        super.onCreate()
        ClipStore.init(this)
        Prefs.load(this)
        clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.addPrimaryClipChangedListener(listener)
        startForegroundWithNotification()
        OverlayManager.refreshBubble(this)
        // Catch whatever is on the clipboard right now.
        CaptureEngine.tryCapture(this, "service-start")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_OPEN_BOARD -> OverlayManager.showBoard(this)
            ACTION_STOP -> {
                Prefs.setCaptureEnabled(this, false)
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        clipboard.removePrimaryClipChangedListener(listener)
        OverlayManager.hideBubble(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundWithNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "ClipUp capture", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "Keeps clipboard history capture running" }
            )
        }
        val openBoard = PendingIntent.getService(
            this, 1,
            Intent(this, CaptureService::class.java).setAction(ACTION_OPEN_BOARD),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openApp = PendingIntent.getActivity(
            this, 2,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle("ClipUp is capturing")
            .setContentText("Every copy is stored on this device only.")
            .setContentIntent(openApp)
            .addAction(0, "Open board", openBoard)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val CHANNEL_ID = "capture"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_OPEN_BOARD = "app.clipboard.board.OPEN_BOARD"
        const val ACTION_STOP = "app.clipboard.board.STOP_CAPTURE"

        fun start(context: Context) {
            val intent = Intent(context, CaptureService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                // Background-start restrictions on some builds: the
                // accessibility service / next app open retries.
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CaptureService::class.java))
        }
    }
}
