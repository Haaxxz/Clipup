package app.clipboard.board

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/**
 * Overlay UI: a small board panel (~85% wide, about five rows tall,
 * older entries on scroll) plus a slim edge bubble handle.
 * Classic views on purpose — no Compose lifecycle plumbing inside a
 * WindowManager overlay, nothing fragile.
 */
object OverlayManager {

    private var boardView: View? = null
    private var bubbleView: View? = null
    private val handler = Handler(Looper.getMainLooper())

    private fun windowManager(context: Context): WindowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    fun canOverlay(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

    // ---------------------------------------------------------------- board

    fun showBoard(context: Context) {
        val app = context.applicationContext
        if (!canOverlay(app)) {
            Toast.makeText(app, "Allow “Display over other apps” for ClipUp first", Toast.LENGTH_LONG).show()
            return
        }
        ClipStore.init(app)
        Prefs.load(app)
        // Fresh capture attempt so the newest copy is on the board.
        CaptureEngine.tryCapture(app, "board-open")
        hideBoard(app)

        val density = app.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val dark = isDark(app)

        val root = FrameLayout(app).apply {
            setBackgroundColor(if (dark) 0x66000000 else 0x40000000)
            isFocusable = true
            isFocusableInTouchMode = true
            setOnClickListener { hideBoard(app) }
            setOnKeyListener { _, keyCode, event ->
                if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    hideBoard(app); true
                } else false
            }
        }

        val panel = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(if (dark) 0xF21B1B1D.toInt() else 0xF2FFFFFF.toInt())
                setStroke(dp(1), if (dark) 0x33FFFFFF else 0x22000000)
            }
            setPadding(dp(14), dp(12), dp(14), dp(10))
            isClickable = true // consume taps so they don't dismiss
        }

        val header = LinearLayout(app).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(app).apply {
            text = "ClipUp"
            textSize = 16f
            setTextColor(if (dark) Color.WHITE else Color.BLACK)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(app).apply {
            text = "✕"
            textSize = 16f
            setPadding(dp(10), dp(2), dp(4), dp(2))
            setTextColor(if (dark) 0xFF9A9AA0.toInt() else 0xFF666666.toInt())
            setOnClickListener { hideBoard(app) }
        })
        panel.addView(header)

        val entries = ClipStore.all()
        if (entries.isEmpty()) {
            panel.addView(TextView(app).apply {
                text = "Nothing copied yet.\nCopy something anywhere — it lands here."
                textSize = 14f
                setPadding(0, dp(14), 0, dp(14))
                setTextColor(if (dark) 0xFF9A9AA0.toInt() else 0xFF666666.toInt())
            })
        } else {
            val list = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }
            var lastPinned: Boolean? = null
            for (entry in entries) {
                if (entry.pinned != lastPinned) {
                    lastPinned = entry.pinned
                    list.addView(sectionLabel(app, if (entry.pinned) "PINNED" else "RECENT", dark, dp(6)))
                }
                list.addView(row(app, entry, dark, ::dp))
            }
            val scroll = ScrollView(app).apply {
                isVerticalScrollBarEnabled = true
                addView(list)
            }
            // About five rows visible; older entries scroll.
            val rowHeight = dp(62)
            panel.addView(
                scroll,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    minOf(rowHeight * 5 + dp(28), dp(360)),
                )
            )
            panel.addView(TextView(app).apply {
                text = "Tap to paste · long-press to pin"
                textSize = 11f
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(2))
                setTextColor(if (dark) 0xFF9A9AA0.toInt() else 0xFF888888.toInt())
            })
        }

        val screenWidth = app.resources.displayMetrics.widthPixels
        val panelParams = FrameLayout.LayoutParams(
            (screenWidth * 0.85f).toInt(),
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER,
        )
        root.addView(panel, panelParams)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        try {
            windowManager(app).addView(root, params)
            boardView = root
            root.requestFocus()
        } catch (e: Exception) {
            Toast.makeText(app, "Could not show the board overlay", Toast.LENGTH_SHORT).show()
        }
    }

    private fun sectionLabel(context: Context, text: String, dark: Boolean, topPad: Int): TextView =
        TextView(context).apply {
            this.text = text
            textSize = 10f
            letterSpacing = 0.12f
            setPadding(0, topPad, 0, 2)
            setTextColor(if (dark) 0xFF9A9AA0.toInt() else 0xFF888888.toInt())
        }

    private fun row(
        context: Context,
        entry: ClipEntry,
        dark: Boolean,
        dp: (Int) -> Int,
    ): View {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(if (dark) 0x1AFFFFFF else 0x0D000000)
            }
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) }
            isClickable = true
            isLongClickable = true
        }
        container.addView(TextView(context).apply {
            text = entry.text.replace("\n", " ")
            textSize = 14f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(if (dark) Color.WHITE else Color.BLACK)
        })
        container.addView(TextView(context).apply {
            text = (if (entry.pinned) "📌 " else "") + relativeTime(entry.createdAt)
            textSize = 11f
            setTextColor(if (dark) 0xFF9A9AA0.toInt() else 0xFF888888.toInt())
        })
        container.setOnClickListener {
            CaptureEngine.setClipboardFromBoard(context, entry.text)
            hideBoard(context)
            // Let focus return to the field underneath, then paste.
            handler.postDelayed({
                val pasted = BoardAccessibilityService.instance?.pasteIntoFocusedField() ?: false
                if (!pasted) {
                    Toast.makeText(context, "Copied — long-press to paste", Toast.LENGTH_SHORT).show()
                }
            }, 280L)
        }
        container.setOnLongClickListener {
            ClipStore.setPinned(entry.id, !entry.pinned)
            showBoard(context) // re-render with the new pin state
            true
        }
        return container
    }

    fun hideBoard(context: Context) {
        val view = boardView ?: return
        boardView = null
        try {
            windowManager(context.applicationContext).removeView(view)
        } catch (e: Exception) {
            // Already gone.
        }
    }

    // --------------------------------------------------------------- bubble

    fun refreshBubble(context: Context) {
        val app = context.applicationContext
        Prefs.load(app)
        if (!Prefs.bubbleEnabled || !Prefs.captureEnabled || !canOverlay(app)) {
            hideBubble(app)
            return
        }
        if (bubbleView != null) return

        val density = app.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val dark = isDark(app)

        val bubble = TextView(app).apply {
            text = "⧉"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(if (dark) Color.WHITE else Color.BLACK)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (dark) 0xE61B1B1D.toInt() else 0xE6FFFFFF.toInt())
                setStroke(dp(1), if (dark) 0x33FFFFFF else 0x22000000)
            }
        }
        val params = WindowManager.LayoutParams(
            dp(44), dp(44),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(6)
            y = if (Prefs.bubbleY >= 0) Prefs.bubbleY else dp(240)
        }

        var downY = 0f
        var startY = 0
        var moved = false
        bubble.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY; startY = params.y; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (event.rawY - downY).toInt()
                    if (abs(dy) > dp(6)) moved = true
                    params.y = (startY + dy).coerceAtLeast(0)
                    try {
                        windowManager(app).updateViewLayout(bubble, params)
                    } catch (e: Exception) {
                        // Bubble removed mid-drag.
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        Prefs.setBubbleY(app, params.y)
                    } else {
                        showBoard(app)
                    }
                    true
                }
                else -> false
            }
        }

        try {
            windowManager(app).addView(bubble, params)
            bubbleView = bubble
        } catch (e: Exception) {
            // Overlay permission revoked between check and add.
        }
    }

    fun hideBubble(context: Context) {
        val view = bubbleView ?: return
        bubbleView = null
        try {
            windowManager(context.applicationContext).removeView(view)
        } catch (e: Exception) {
            // Already gone.
        }
    }

    // ---------------------------------------------------------------- misc

    private fun isDark(context: Context): Boolean {
        val mode = context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK
        return mode == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    fun relativeTime(timestamp: Long): String {
        val diff = System.currentTimeMillis() - timestamp
        val minutes = diff / 60_000L
        return when {
            minutes < 1 -> "just now"
            minutes < 60 -> "${minutes}m ago"
            minutes < 60 * 24 -> "${minutes / 60}h ago"
            minutes < 60 * 24 * 7 -> "${minutes / (60 * 24)}d ago"
            else -> java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault())
                .format(java.util.Date(timestamp))
        }
    }
}
