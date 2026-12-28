package app.clipboard.board

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build

/**
 * Single capture path used by the accessibility service, the foreground
 * service and the main activity.
 *
 * Honest Android limits: since Android 10 an app may only read the
 * clipboard when it has input focus or is the default IME. Accessibility
 * services and a running foreground service improve the odds a lot in
 * practice, but some OEM builds still block background reads. Every
 * attempt here fails silently and the next trigger (copy tap, paste
 * popup, opening the app) retries, so the latest copy is caught at the
 * first moment Android allows the read.
 */
object CaptureEngine {
    // Text we set ourselves from the board: don't re-capture it and
    // reshuffle the list under the user's finger.
    @Volatile private var suppressedText: String? = null
    @Volatile private var suppressedUntil: Long = 0L

    // Set when a copy happens inside a password field: skip next capture.
    @Volatile private var skipUntil: Long = 0L

    fun markPasswordCopy() {
        skipUntil = System.currentTimeMillis() + 5_000L
    }

    fun setClipboardFromBoard(context: Context, text: String) {
        suppressedText = text
        suppressedUntil = System.currentTimeMillis() + 3_000L
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ClipUp", text))
    }

    /** Try to read the current clipboard and store it. Returns true if stored. */
    fun tryCapture(context: Context, source: String): Boolean {
        if (!Prefs.captureEnabled) return false
        if (System.currentTimeMillis() < skipUntil) return false
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = try {
            cm.primaryClip
        } catch (e: SecurityException) {
            null
        } ?: return false

        // Respect the sensitive-content flag (password managers, OTP fields).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val sensitive = clip.description?.extras
                ?.getBoolean("android.content.extra.IS_SENSITIVE", false) ?: false
            if (sensitive) return false
        }

        val text = clip.getItemAt(0)?.coerceToText(context)?.toString() ?: return false
        if (text.isBlank()) return false
        if (text == suppressedText && System.currentTimeMillis() < suppressedUntil) return false
        ClipStore.init(context)
        return ClipStore.add(text, source)
    }
}
