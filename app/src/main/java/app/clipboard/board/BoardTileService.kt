package app.clipboard.board

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService

/** Quick Settings tile: tap to pop the board over whatever is open. */
class BoardTileService : TileService() {
    override fun onClick() {
        super.onClick()
        ClipStore.init(this)
        Prefs.load(this)
        if (Prefs.captureEnabled) CaptureService.start(this)
        // Collapse the shade first, then show the overlay.
        val intent = Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_SHOW_BOARD, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                this, 3, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
