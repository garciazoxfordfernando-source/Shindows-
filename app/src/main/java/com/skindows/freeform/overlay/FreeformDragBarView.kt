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
 * Muestra ÚNICAMENTE: icono de la app, nombre de la app y zona de arrastre vinculada.
 * Los controles Minimizar y Atrás se gestionan mediante botones flotantes independientes fuera de esta barra.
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
    private val onDragEnd: (deltaX: Int, deltaY: Int) -> Unit
) {
    private enum class WidthTier {
        ULTRA_COMPACT,
        COMPACT,
        STANDARD,
        WIDE
    }

    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    val barHeightPx: Int = (38 * density).roundToInt()

    val rootContainer: LinearLayout
    val dragHandleRegion: LinearLayout
    val iconView: ImageView
    val titleView: TextView

    private val dragGripView: View
    private val rootBackground: GradientDrawable

    private var appliedWidthPx: Int = -1
    private var appliedTier: WidthTier? = null

    val layoutParams: WindowManager.LayoutParams

    init {
        rootBackground = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = cornerRadiiForTier(WidthTier.STANDARD)
            setColor(Color.parseColor("#EE0F172A"))
            setStroke((1.5f * density).roundToInt(), Color.parseColor("#38BDF8"))
        }

        rootContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rootBackground
            elevation = 12 * density
            tag = "freeform_drag_bar_root"
        }

        dragHandleRegion = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            tag = "freeform_drag_region"
            contentDescription = "Arrastrar ventana $appName"
        }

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
            gravity = Gravity.CENTER_VERTICAL
            includeFontPadding = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            tag = "freeform_drag_bar_title"
        }

        dragGripView = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 2 * density
                setColor(Color.parseColor("#6694A3B8"))
            }
            visibility = View.GONE
            tag = "freeform_drag_bar_grip"
        }

        dragHandleRegion.addView(
            iconView,
            LinearLayout.LayoutParams(dp(20f), dp(20f)).apply {
                marginEnd = dp(8f)
            }
        )
        dragHandleRegion.addView(
            titleView,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        dragHandleRegion.addView(
            dragGripView,
            LinearLayout.LayoutParams(dp(28f), dp(4f)).apply {
                marginStart = dp(8f)
                marginEnd = dp(2f)
            }
        )

        rootContainer.addView(
            dragHandleRegion,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT)
        )

        val initialWidth = initialWindowBounds.width().coerceAtLeast(1)
        layoutParams = WindowManager.LayoutParams(
            initialWidth,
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

        applyAdaptiveLayout(initialWidth)

        rootContainer.addOnLayoutChangeListener { _, left, _, right, _, _, _, _, _ ->
            val actualWidth = right - left
            if (actualWidth > 0 && resolveWidthTier(actualWidth) != appliedTier) {
                rootContainer.post {
                    applyAdaptiveLayout(actualWidth)
                }
            }
        }

        setupDragTouch()
    }

    private fun dp(value: Float): Int = (value * density).roundToInt()

    private fun resolveWidthTier(widthPx: Int): WidthTier {
        val widthDp = widthPx / density
        return when {
            widthDp < 105f -> WidthTier.ULTRA_COMPACT
            widthDp < 190f -> WidthTier.COMPACT
            widthDp < 380f -> WidthTier.STANDARD
            else -> WidthTier.WIDE
        }
    }

    private fun cornerRadiiForTier(tier: WidthTier): FloatArray {
        val topRadius = when (tier) {
            WidthTier.ULTRA_COMPACT -> 9f * density
            WidthTier.COMPACT -> 11f * density
            WidthTier.STANDARD, WidthTier.WIDE -> 14f * density
        }
        val bottomRadius = 4f * density
        return floatArrayOf(
            topRadius, topRadius,
            topRadius, topRadius,
            bottomRadius, bottomRadius,
            bottomRadius, bottomRadius
        )
    }

    private fun applyAdaptiveLayout(widthPx: Int) {
        val safeWidthPx = widthPx.coerceAtLeast(1)
        val tier = resolveWidthTier(safeWidthPx)
        val tierChanged = tier != appliedTier

        if (safeWidthPx == appliedWidthPx && !tierChanged) {
            return
        }
        appliedWidthPx = safeWidthPx
        appliedTier = tier

        val rootPadStart: Int
        val rootPadEnd: Int
        val iconSizePx: Int
        val iconMarginEnd: Int
        val showTitle: Boolean
        val titleSp: Float
        val showGrip: Boolean

        when (tier) {
            WidthTier.ULTRA_COMPACT -> {
                rootPadStart = dp(6f)
                rootPadEnd = dp(6f)
                iconSizePx = dp(16f)
                iconMarginEnd = dp(2f)
                showTitle = false
                titleSp = 11f
                showGrip = false
            }
            WidthTier.COMPACT -> {
                rootPadStart = dp(8f)
                rootPadEnd = dp(8f)
                iconSizePx = dp(18f)
                iconMarginEnd = dp(6f)
                showTitle = true
                titleSp = 11.5f
                showGrip = false
            }
            WidthTier.STANDARD -> {
                rootPadStart = dp(10f)
                rootPadEnd = dp(8f)
                iconSizePx = dp(20f)
                iconMarginEnd = dp(8f)
                showTitle = true
                titleSp = 12.5f
                showGrip = false
            }
            WidthTier.WIDE -> {
                rootPadStart = dp(14f)
                rootPadEnd = dp(10f)
                iconSizePx = dp(22f)
                iconMarginEnd = dp(10f)
                showTitle = true
                titleSp = 13.5f
                showGrip = true
            }
        }

        rootContainer.setPadding(rootPadStart, 0, rootPadEnd, 0)
        if (tierChanged) {
            rootBackground.cornerRadii = cornerRadiiForTier(tier)
        }

        val iconLp = iconView.layoutParams as LinearLayout.LayoutParams
        if (iconLp.width != iconSizePx || iconLp.height != iconSizePx || iconLp.marginEnd != iconMarginEnd) {
            iconLp.width = iconSizePx
            iconLp.height = iconSizePx
            iconLp.marginEnd = iconMarginEnd
            iconView.layoutParams = iconLp
        }

        val targetTitleVisibility = if (showTitle) View.VISIBLE else View.GONE
        if (titleView.visibility != targetTitleVisibility) {
            titleView.visibility = targetTitleVisibility
        }
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, titleSp)

        val targetGripVisibility = if (showGrip) View.VISIBLE else View.GONE
        if (dragGripView.visibility != targetGripVisibility) {
            dragGripView.visibility = targetGripVisibility
        }

        rootContainer.requestLayout()
    }

    private fun setupDragTouch() {
        var downRawX = 0f
        var downRawY = 0f
        var startBarX = 0
        var startBarY = 0
        var lastDx = 0
        var lastDy = 0
        var dragging = false
        var teleportForGesture = false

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
                    teleportForGesture = isTeleportMode()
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
                    layoutParams.x = startBarX + dx
                    layoutParams.y = startBarY + dy
                    wmController.updateOverlayView(rootContainer, layoutParams)
                    if (!teleportForGesture) {
                        onDragBy(dx, dy)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    onDragEnd(lastDx, lastDy)
                    dragging = false
                    teleportForGesture = false
                    true
                }
                else -> false
            }
        }
    }

    fun attach(): Boolean = wmController.addOverlayView(rootContainer, layoutParams)

    fun syncToWindowBounds(windowBounds: Rect) {
        val targetWidth = windowBounds.width().coerceAtLeast(1)
        val targetX = windowBounds.left
        val targetY = windowBounds.top - barHeightPx
        val widthChanged = layoutParams.width != targetWidth
        if (layoutParams.x == targetX && layoutParams.y == targetY && !widthChanged) {
            return
        }
        layoutParams.x = targetX
        layoutParams.y = targetY
        layoutParams.width = targetWidth
        if (widthChanged) {
            applyAdaptiveLayout(targetWidth)
        }
        wmController.updateOverlayView(rootContainer, layoutParams)
    }

    fun setTemporarilyHidden(hidden: Boolean) {
        rootContainer.visibility = if (hidden) View.GONE else View.VISIBLE
    }

    fun detach() {
        wmController.removeOverlayView(rootContainer)
    }
}
