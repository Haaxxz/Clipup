package app.clipboard.board

import android.content.Context

object Prefs {
    private const val NAME = "clipboard-board"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var captureEnabled: Boolean
        get() = _captureEnabled
        set(value) { _captureEnabled = value }
    private var _captureEnabled = true

    fun load(context: Context) {
        val p = prefs(context)
        _captureEnabled = p.getBoolean("capture_enabled", true)
        _bubbleEnabled = p.getBoolean("bubble_enabled", true)
        _bubbleY = p.getInt("bubble_y", -1)
    }

    fun setCaptureEnabled(context: Context, value: Boolean) {
        _captureEnabled = value
        prefs(context).edit().putBoolean("capture_enabled", value).apply()
    }

    private var _bubbleEnabled = true
    val bubbleEnabled: Boolean get() = _bubbleEnabled

    fun setBubbleEnabled(context: Context, value: Boolean) {
        _bubbleEnabled = value
        prefs(context).edit().putBoolean("bubble_enabled", value).apply()
    }

    private var _bubbleY = -1
    val bubbleY: Int get() = _bubbleY

    fun setBubbleY(context: Context, value: Int) {
        _bubbleY = value
        prefs(context).edit().putInt("bubble_y", value).apply()
    }
}
