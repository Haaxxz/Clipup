package app.clipboard.board

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Board persists in SQLite across reboot; this restarts capture. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return
        Prefs.load(context)
        if (Prefs.captureEnabled) {
            CaptureService.start(context)
        }
    }
}
