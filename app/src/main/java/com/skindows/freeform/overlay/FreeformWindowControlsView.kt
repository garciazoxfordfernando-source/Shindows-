package com.skindows.freeform.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.skindows.freeform.shizuku.ShizukuCommandExecutor
import com.skindows.freeform.window.WindowManagerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Controles flotantes independientes (Atrás y Minimizar) fuera de la barra de la aplicación.
 * Siguen dinámicamente el movimiento y redimensionamiento de la ventana Freeform real.
 */
class FreeformWindowControlsView(
    private val context: Context,
    private val windowId: String,
    private val taskIdProvider: () -> Int,
    private val dragBarHeightPx: Int,
    initialWindowBounds: Rect,
    private val wmController: WindowManagerController,
    private val shizukuExecutor: ShizukuCommandExecutor?,
    private val scope: CoroutineScope,
    private val onMinimizeClick: () -> Unit,
    private val onPrepareBack: suspend () -> Boolean
) {
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private val gapPx: Int = (4 * density).roundToInt()
    val controlsHeightPx: Int = (32 * density).roundToInt()
    val controlsWidthPx: Int = (74 * density).roundToInt()

    private val rootContainer: LinearLayout
    internal val backButton: TextView
    internal val minimizeButton: TextView
    val layoutParams: WindowManager.LayoutParams

    init {
        rootContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10 * density
                setColor(Color.parseColor("#EE0F172A"))
                setStroke((1.2f * density).roundToInt(), Color.parseColor("#38BDF8"))
            }
            elevation = 14 * density
            tag = "freeform_controls_root_$windowId"
            val p = (3 * density).roundToInt()
            setPadding(p, p, p, p)
        }

        // Back Button (←)
        backButton = TextView(context).apply {
            text = "←"
            setTextColor(Color.parseColor("#BAE6FD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = false
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 8 * density
                setColor(Color.parseColor("#3338BDF8"))
            }
            contentDescription = "Atrás en ventana"
            tag = "freeform_controls_back"
            layoutParams = LinearLayout.LayoutParams((32 * density).roundToInt(), (26 * density).roundToInt()).apply {
                marginEnd = (3 * density).roundToInt()
            }
            setOnClickListener {
                val activeTaskId = taskIdProvider()
                if (activeTaskId <= 0 || shizukuExecutor == null) return@setOnClickListener
                scope.launch {
                    val ready = onPrepareBack()
                    if (ready && taskIdProvider() > 0) {
                        shizukuExecutor.exec("input keyevent KEYCODE_BACK")
                    }
                }
            }
        }

        // Minimize Button (Min)
        minimizeButton = TextView(context).apply {
            text = "Min"
            setTextColor(Color.parseColor("#BAE6FD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            includeFontPadding = false
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 8 * density
                setColor(Color.parseColor("#3338BDF8"))
            }
            contentDescription = "Minimizar ventana a burbuja"
            tag = "freeform_controls_minimize"
            layoutParams = LinearLayout.LayoutParams((36 * density).roundToInt(), (26 * density).roundToInt())
            setOnClickListener {
                onMinimizeClick()
            }
        }

        rootContainer.addView(backButton)
        rootContainer.addView(minimizeButton)

        val (targetX, targetY) = computePosition(initialWindowBounds)

        layoutParams = WindowManager.LayoutParams(
            controlsWidthPx,
            controlsHeightPx,
            wmController.overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = targetX
            y = targetY
        }
    }

    /**
     * Posiciona los controles flotantes fuera del área de la barra superior y del contenido de la app.
     * Si hay espacio sobre la barra, se sitúan encima del borde derecho de la barra;
     * en caso contrario, se acoplan junto al borde derecho de la ventana dentro de la pantalla.
     */
    private fun computePosition(windowBounds: Rect): Pair<Int, Int> {
        val barTop = windowBounds.top - dragBarHeightPx
        val aboveBarY = barTop - controlsHeightPx - gapPx
        if (aboveBarY >= 0) {
            val alignedRightX = (windowBounds.right - controlsWidthPx).coerceAtLeast(windowBounds.left)
            return alignedRightX to aboveBarY
        }
        val screenW = context.resources.displayMetrics.widthPixels.coerceAtLeast(controlsWidthPx)
        val besideRightX = windowBounds.right + gapPx
        return if (besideRightX + controlsWidthPx <= screenW) {
            besideRightX to windowBounds.top.coerceAtLeast(0)
        } else {
            val clampedRightX = (screenW - controlsWidthPx - gapPx).coerceAtLeast(0)
            clampedRightX to (windowBounds.bottom + gapPx).coerceAtLeast(0)
        }
    }

    fun attach(): Boolean = wmController.addOverlayView(rootContainer, layoutParams)

    fun syncToWindowBounds(windowBounds: Rect) {
        val (targetX, targetY) = computePosition(windowBounds)
        if (layoutParams.x == targetX && layoutParams.y == targetY) return
        layoutParams.x = targetX
        layoutParams.y = targetY
        wmController.updateOverlayView(rootContainer, layoutParams)
    }

    fun setTemporarilyHidden(hidden: Boolean) {
        rootContainer.visibility = if (hidden) View.GONE else View.VISIBLE
    }

    fun detach() {
        wmController.removeOverlayView(rootContainer)
    }
}
