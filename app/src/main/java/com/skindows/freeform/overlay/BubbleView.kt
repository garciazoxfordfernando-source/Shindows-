package com.skindows.freeform.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.R
import com.skindows.freeform.diagnostics.LocalLogRepository
import com.skindows.freeform.window.WindowManagerController
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

class BubbleView(
    private val context: Context,
    val windowId: String,
    appIcon: Drawable?,
    bubbleSizeDp: Int,
    initialOffsetY: Int,
    private val wmController: WindowManagerController,
    private val onTapRestore: () -> Unit,
    private val onDragStart: () -> Unit,
    private val onDragMove: (rawX: Float, rawY: Float) -> Unit,
    private val onDragRelease: (rawX: Float, rawY: Float) -> Boolean
) {
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private val sizePx = (bubbleSizeDp * density).roundToInt()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private val rootView: FrameLayout = FrameLayout(context).apply {
        val pad = (6 * density).roundToInt()
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#EE1E293B"))
            setStroke((2 * density).roundToInt(), Color.parseColor("#38BDF8"))
        }
        elevation = 10 * density
    }

    private val iconView = ImageView(context).apply {
        if (appIcon != null) {
            setImageDrawable(appIcon)
        } else {
            setImageResource(R.mipmap.ic_launcher_round)
        }
        scaleType = ImageView.ScaleType.FIT_CENTER
        contentDescription = "Burbuja de ventana minimizada"
    }

    private val layoutParams = WindowManager.LayoutParams(
        sizePx,
        sizePx,
        wmController.overlayType(),
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.CENTER
        x = -(context.resources.displayMetrics.widthPixels / 2 - sizePx)
        y = initialOffsetY
    }

    init {
        rootView.addView(
            iconView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        setupTouch()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTouch() {
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false

        rootView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = layoutParams.x
                    startY = layoutParams.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                        onDragStart()
                    }
                    if (dragging) {
                        val halfW = context.resources.displayMetrics.widthPixels / 2 - sizePx / 2
                        val halfH = context.resources.displayMetrics.heightPixels / 2 - sizePx / 2
                        layoutParams.x = (startX + dx).roundToInt().coerceIn(-halfW, halfW)
                        layoutParams.y = (startY + dy).roundToInt().coerceIn(-halfH, halfH)
                        wmController.updateOverlayView(rootView, layoutParams)
                        onDragMove(event.rawX, event.rawY)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        val droppedToDismiss = onDragRelease(event.rawX, event.rawY)
                        if (!droppedToDismiss) {
                            val halfW = context.resources.displayMetrics.widthPixels / 2 - sizePx / 2 - (8 * density).roundToInt()
                            layoutParams.x = if (layoutParams.x >= 0) halfW else -halfW
                            wmController.updateOverlayView(rootView, layoutParams)
                        }
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        onTapRestore()
                    }
                    dragging = false
                    true
                }
                else -> false
            }
        }
    }

    fun show(): Boolean = wmController.addOverlayView(rootView, layoutParams)

    fun setTemporarilyHidden(hidden: Boolean) {
        rootView.visibility = if (hidden) View.GONE else View.VISIBLE
    }

    fun remove() {
        wmController.removeOverlayView(rootView)
    }
}

class BubbleManager(
    private val context: Context,
    private val wmController: WindowManagerController,
    private val logs: LocalLogRepository
) {
    private val bubbles = ConcurrentHashMap<String, BubbleView>()
    private var dismissZoneView: LinearLayout? = null
    private var dismissZoneBg: GradientDrawable? = null
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)

    fun activeBubbleCount(): Int = bubbles.size

    fun showBubble(
        windowId: String,
        appIcon: Drawable?,
        bubbleSizeDp: Int,
        onRestore: () -> Unit,
        onDismissBubbleOnly: () -> Unit
    ): Boolean {
        removeBubble(windowId)
        val staggerIndex = bubbles.size
        val stepPx = ((bubbleSizeDp + 12) * density).roundToInt()
        val initialY = ((staggerIndex % 5) - 2) * stepPx

        val bubble = BubbleView(
            context = context,
            windowId = windowId,
            appIcon = appIcon,
            bubbleSizeDp = bubbleSizeDp,
            initialOffsetY = initialY,
            wmController = wmController,
            onTapRestore = {
                removeBubble(windowId)
                onRestore()
            },
            onDragStart = { showDismissZone() },
            onDragMove = { rawX, rawY -> updateDismissZoneHighlight(isInsideDismissZone(rawX, rawY)) },
            onDragRelease = { rawX, rawY ->
                val inside = isInsideDismissZone(rawX, rawY)
                hideDismissZone()
                if (inside) {
                    logs.logInfo("BubbleManager", "Burbuja $windowId ocultada sin cerrar la app.")
                    removeBubble(windowId)
                    onDismissBubbleOnly()
                    true
                } else {
                    false
                }
            }
        )
        return if (bubble.show()) {
            bubbles[windowId] = bubble
            true
        } else {
            false
        }
    }

    fun removeBubble(windowId: String) {
        bubbles.remove(windowId)?.remove()
        if (bubbles.isEmpty()) {
            hideDismissZone()
        }
    }

    fun setTemporarilyHidden(hidden: Boolean) {
        bubbles.values.forEach { it.setTemporarilyHidden(hidden) }
        if (hidden) hideDismissZone()
    }

    fun removeAll() {
        bubbles.values.forEach { it.remove() }
        bubbles.clear()
        hideDismissZone()
    }

    private fun isInsideDismissZone(rawX: Float, rawY: Float): Boolean {
        val dm = context.resources.displayMetrics
        val zoneTop = dm.heightPixels - (150 * density)
        val zoneLeft = dm.widthPixels * 0.2f
        val zoneRight = dm.widthPixels * 0.8f
        return rawY >= zoneTop && rawX in zoneLeft..zoneRight
    }

    private fun showDismissZone() {
        if (dismissZoneView?.isAttachedToWindow == true) return
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 28 * density
            setColor(Color.parseColor("#D91E293B"))
            setStroke((1.5f * density).roundToInt(), Color.parseColor("#94A3B8"))
        }
        dismissZoneBg = bg
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = bg
            val padH = (20 * density).roundToInt()
            val padV = (12 * density).roundToInt()
            setPadding(padH, padV, padH, padV)
            elevation = 12 * density
        }
        val textView = TextView(context).apply {
            text = context.getString(R.string.drop_to_hide_bubble)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }
        container.addView(textView)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            wmController.overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (42 * density).roundToInt()
        }
        if (wmController.addOverlayView(container, params)) {
            dismissZoneView = container
        }
    }

    private fun updateDismissZoneHighlight(inside: Boolean) {
        dismissZoneBg?.apply {
            if (inside) {
                setColor(Color.parseColor("#E6DC2626"))
                setStroke((2 * density).roundToInt(), Color.parseColor("#FCA5A5"))
            } else {
                setColor(Color.parseColor("#D91E293B"))
                setStroke((1.5f * density).roundToInt(), Color.parseColor("#94A3B8"))
            }
        }
    }

    private fun hideDismissZone() {
        dismissZoneView?.let { wmController.removeOverlayView(it) }
        dismissZoneView = null
        dismissZoneBg = null
    }
}
