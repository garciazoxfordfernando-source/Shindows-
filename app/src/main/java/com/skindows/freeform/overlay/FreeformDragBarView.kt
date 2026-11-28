package com.skindows.freeform.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.R
import com.skindows.freeform.window.WindowManagerController
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Barra superior vinculada a una ventana Freeform real de Android/OEM.
 *
 * Muestra ÚNICAMENTE: icono de la app, nombre de la app, zona de arrastre vinculada
 * y botón aislado de minimizar a burbuja. No duplica controles nativos del fabricante
 * (cerrar X, maximizar, restaurar tamaño ni tirador de redimensionamiento).
 */
@SuppressLint("ClickableViewAccessibility")
class FreeformDragBarView(
    private val context: Context,
    val windowId: String,
    appName: String,
    appIcon: Drawable?,
    initialWindowBounds: Rect,
    private val wmController: WindowManagerController,
    private val isTeleportMode: () -> Boolean = { false },
    private val onDragStart: () -> Unit,
    private val onDragBy: (deltaX: Int, deltaY: Int) -> Unit,
    private val onDragEnd: (deltaX: Int, deltaY: Int) -> Unit,
    private val onMinimizeClick: () -> Unit
) {
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    val barHeightPx: Int = (38 * density).roundToInt()
    private val minBarWidthPx: Int = (180 * density).roundToInt()

    val rootContainer: LinearLayout
    val dragHandleRegion: LinearLayout
    val iconView: ImageView
    val titleView: TextView
    val minimizeButton: TextView

    val layoutParams: WindowManager.LayoutParams

    init {
        rootContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadii = floatArrayOf(
                    14 * density, 14 * density,
                    14 * density, 14 * density,
                    4 * density, 4 * density,
                    4 * density, 4 * density
                )
                setColor(Color.parseColor("#EE0F172A"))
                setStroke((1.5f * density).roundToInt(), Color.parseColor("#38BDF8"))
            }
            elevation = 12 * density
            val padH = (8 * density).roundToInt()
            setPadding(padH, 0, (4 * density).roundToInt(), 0)
            tag = "freeform_drag_bar_root"
        }

        dragHandleRegion = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            tag = "freeform_drag_region"
            contentDescription = "Arrastrar ventana $appName"
        }

        val iconSizePx = (20 * density).roundToInt()
        iconView = ImageView(context).apply {
            if (appIcon != null) {
                setImageDrawable(appIcon)
            } else {
                setImageResource(R.mipmap.ic_launcher_round)
            }
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Icono de $appName"
            tag = "freeform_drag_bar_icon"
        }

        titleView = TextView(context).apply {
            text = appName
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            tag = "freeform_drag_bar_title"
        }

        dragHandleRegion.addView(
            iconView,
            LinearLayout.LayoutParams(iconSizePx, iconSizePx).apply {
                marginEnd = (8 * density).roundToInt()
            }
        )
        dragHandleRegion.addView(
            titleView,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )

        val spacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams((8 * density).roundToInt(), 1)
        }

        val minBtnHeight = (32 * density).roundToInt()
        val minBtnWidth = (48 * density).roundToInt()
        minimizeButton = TextView(context).apply {
            text = "Min"
            setTextColor(Color.parseColor("#BAE6FD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            gravity = Gravity.CENTER
            minWidth = minBtnWidth
            minHeight = minBtnHeight
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10 * density
                setColor(Color.parseColor("#3338BDF8"))
                setStroke((1 * density).roundToInt(), Color.parseColor("#38BDF8"))
            }
            contentDescription = "Minimizar $appName a burbuja"
            tag = "freeform_drag_bar_minimize"
        }

        rootContainer.addView(
            dragHandleRegion,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        )
        rootContainer.addView(spacer)
        rootContainer.addView(
            minimizeButton,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, minBtnHeight)
        )

        layoutParams = WindowManager.LayoutParams(
            initialWindowBounds.width().coerceAtLeast(minBarWidthPx),
            barHeightPx,
            wmController.overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialWindowBounds.left
            y = initialWindowBounds.top - barHeightPx
        }

        setupDragTouch()
        setupMinimizeTouch()
    }

    private fun setupDragTouch() {
        var downRawX = 0f
        var downRawY = 0f
        var startBarX = 0
        var startBarY = 0
        var lastDx = 0
        var lastDy = 0
        var dragging = false

        dragHandleRegion.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startBarX = layoutParams.x
                    startBarY = layoutParams.y
                    lastDx = 0
                    lastDy = 0
                    dragging = false
                    onDragStart()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).roundToInt()
                    val dy = (event.rawY - downRawY).roundToInt()
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                    }
                    lastDx = dx
                    lastDy = dy
                    // Unclamped movement across the full screen coordinate space (visual bar moves freely)
                    layoutParams.x = startBarX + dx
                    layoutParams.y = startBarY + dy
                    wmController.updateOverlayView(rootContainer, layoutParams)
                    if (!isTeleportMode()) {
                        onDragBy(dx, dy)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    onDragEnd(lastDx, lastDy)
                    dragging = false
                    true
                }
                else -> false
            }
        }
    }

    private fun setupMinimizeTouch() {
        var downRawX = 0f
        var downRawY = 0f
        var cancelled = false

        minimizeButton.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    cancelled = false
                    view.alpha = 0.7f
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val distX = abs(event.rawX - downRawX)
                    val distY = abs(event.rawY - downRawY)
                    if (distX > touchSlop * 2f || distY > touchSlop * 2f ||
                        event.x < -12f || event.y < -12f || event.x > view.width + 12f || event.y > view.height + 12f
                    ) {
                        cancelled = true
                        view.alpha = 1f
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    view.alpha = 1f
                    if (!cancelled) {
                        onMinimizeClick()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.alpha = 1f
                    cancelled = true
                    true
                }
                else -> false
            }
        }
    }

    fun attach(): Boolean = wmController.addOverlayView(rootContainer, layoutParams)

    fun syncToWindowBounds(windowBounds: Rect) {
        val targetWidth = windowBounds.width().coerceAtLeast(minBarWidthPx)
        val targetX = windowBounds.left
        val targetY = windowBounds.top - barHeightPx
        if (layoutParams.x == targetX && layoutParams.y == targetY && layoutParams.width == targetWidth) {
            return
        }
        layoutParams.x = targetX
        layoutParams.y = targetY
        layoutParams.width = targetWidth
        wmController.updateOverlayView(rootContainer, layoutParams)
    }

    fun setTemporarilyHidden(hidden: Boolean) {
        rootContainer.visibility = if (hidden) View.GONE else View.VISIBLE
    }

    fun detach() {
        wmController.removeOverlayView(rootContainer)
    }
}
