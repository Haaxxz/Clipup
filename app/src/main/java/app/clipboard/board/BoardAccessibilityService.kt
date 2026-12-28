package app.clipboard.board

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * The paste-popup trigger and a second capture path:
 *  - "Copy" tapped in any app  -> capture the clipboard a beat later.
 *  - "Paste" tapped, or long-press inside a text field -> pop the board.
 *  - Selection changes -> debounced capture attempt (keyboard copy keys
 *    don't always produce a Copy click).
 * Also performs ACTION_PASTE into the focused field when a board item
 * is tapped.
 */
class BoardAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var selectionCapture: Runnable? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        ClipStore.init(this)
        Prefs.load(this)
        if (Prefs.captureEnabled) CaptureService.start(this)
        OverlayManager.refreshBubble(this)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (event.packageName == packageName) return
        val label = (event.text.firstOrNull()?.toString()
            ?: event.contentDescription?.toString() ?: "").trim()
        val source = event.source

        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                when {
                    label.equals("Copy", ignoreCase = true) -> {
                        if (source?.isPassword == true) {
                            CaptureEngine.markPasswordCopy()
                        } else {
                            handler.postDelayed(
                                { CaptureEngine.tryCapture(this, "copy-tap") }, 350L
                            )
                        }
                    }
                    label.equals("Paste", ignoreCase = true) -> {
                        // The system paste just happened; pop the board so an
                        // older copy can replace it with one tap.
                        handler.postDelayed({ OverlayManager.showBoard(this) }, 200L)
                    }
                }
            }
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                if (source?.isEditable == true) {
                    handler.postDelayed({ OverlayManager.showBoard(this) }, 200L)
                }
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> {
                selectionCapture?.let { handler.removeCallbacks(it) }
                val runnable = Runnable { CaptureEngine.tryCapture(this, "selection") }
                selectionCapture = runnable
                handler.postDelayed(runnable, 900L)
            }
        }
    }

    /** Paste current clipboard into the focused input field. */
    fun pasteIntoFocusedField(): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return focused.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    companion object {
        @Volatile
        var instance: BoardAccessibilityService? = null
            private set
    }
}
