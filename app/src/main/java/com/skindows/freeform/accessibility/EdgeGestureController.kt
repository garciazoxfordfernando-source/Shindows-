package com.skindows.freeform.accessibility

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.skindows.freeform.core.EdgeSide
import com.skindows.freeform.window.WindowManagerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

class EdgeGestureController(
    private val context: Context,
    private val wmController: WindowManagerController,
    private val scope: CoroutineScope,
    private val onQuickSwipe: (fromLeftEdge: Boolean) -> Unit,
    private val onSwipeAndHold: () -> Unit
) {
    private var leftEdgeView: View? = null
    private var rightEdgeView: View? = null
    private var currentConfig = GestureConfiguration()
    private var isTemporarilyHidden = false

    fun applyConfiguration(config: GestureConfiguration) {
        currentConfig = config
        rebuildEdgeZones()
    }

    fun setTemporarilyHidden(hidden: Boolean) {
        isTemporarilyHidden = hidden
        val visibility = if (hidden) View.GONE else View.VISIBLE
        leftEdgeView?.visibility = visibility
        rightEdgeView?.visibility = visibility
    }

    fun destroy() {
        leftEdgeView?.let { wmController.removeOverlayView(it) }
        rightEdgeView?.let { wmController.removeOverlayView(it) }
        leftEdgeView = null
        rightEdgeView = null
    }

    private fun rebuildEdgeZones() {
        destroy()
        if (!currentConfig.enabled) return

        val dm = context.resources.displayMetrics
        val density = dm.density
        val widthPx = (currentConfig.thicknessDp * density).roundToInt().coerceAtLeast(16)
        val heightPx = ((dm.heightPixels * currentConfig.heightPercent) / 100f).roundToInt().coerceAtLeast(120)

        if (currentConfig.side == EdgeSide.LEFT || currentConfig.side == EdgeSide.BOTH) {
            leftEdgeView = createEdgeStrip(isLeft = true, widthPx = widthPx, heightPx = heightPx)
        }
        if (currentConfig.side == EdgeSide.RIGHT || currentConfig.side == EdgeSide.BOTH) {
            rightEdgeView = createEdgeStrip(isLeft = false, widthPx = widthPx, heightPx = heightPx)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createEdgeStrip(isLeft: Boolean, widthPx: Int, heightPx: Int): View? {
        val density = context.resources.displayMetrics.density
        val thresholdPx = (48f * density) / currentConfig.sensitivity.coerceIn(0.5f, 2.0f)

        val strip = View(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            visibility = if (isTemporarilyHidden) View.GONE else View.VISIBLE
            contentDescription = if (isLeft) "Zona de gestos izquierda Skindows" else "Zona de gestos derecha Skindows"
        }

        var downX = 0f
        var downY = 0f
        var holdJob: Job? = null
        var holdTriggered = false
        var swipeDetected = false

        strip.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    holdTriggered = false
                    swipeDetected = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val inwardDelta = if (isLeft) event.rawX - downX else downX - event.rawX
                    val verticalDelta = abs(event.rawY - downY)
                    if (!swipeDetected && inwardDelta > thresholdPx && verticalDelta < thresholdPx * 1.5f) {
                        swipeDetected = true
                        holdJob?.cancel()
                        holdJob = scope.launch {
                            delay(420L)
                            if (swipeDetected && !holdTriggered) {
                                holdTriggered = true
                                onSwipeAndHold()
                            }
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    holdJob?.cancel()
                    if (swipeDetected && !holdTriggered && event.actionMasked == MotionEvent.ACTION_UP) {
                        onQuickSwipe(isLeft)
                    }
                    swipeDetected = false
                    true
                }
                else -> false
            }
        }

        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            wmController.overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER_VERTICAL or if (isLeft) Gravity.START else Gravity.END
            x = 0
            y = 0
        }

        return if (wmController.addOverlayView(strip, params)) strip else null
    }
}
