package com.skindows.freeform.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.example.R
import com.skindows.freeform.window.FreeformLaunchBoundsHelper
import com.skindows.freeform.window.WindowManagerController
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Guía práctica interactiva centrada exclusivamente en los 2 mecanismos de Skindows:
 * 1) Arrastrar libremente la barra superior sin límites artificiales.
 * 2) Minimizar a burbuja y restaurar.
 */
@SuppressLint("ClickableViewAccessibility")
class FreeformStudyViewNew(
    private val context: Context,
    private val wmController: WindowManagerController,
    private val boundsHelper: FreeformLaunchBoundsHelper,
    private val onCompleted: () -> Unit = {}
) {
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private var stepIndex = 0
    private var isShowing = false

    private val steps = listOf(
        "Paso 1/3: Arrastra la barra superior libremente por toda la pantalla (sin topes).",
        "Paso 2/3: Toca 'Min' en la barra superior para simular minimizar a burbuja.",
        "Paso 3/3: ¡Listo! Recuerda que cerrar, maximizar y redimensionar lo gestiona el sistema Android."
    )

    private val rootView: LinearLayout
    private val instructionView: TextView
    private val finishButton: TextView
    private val minButton: TextView
    private val params: WindowManager.LayoutParams

    init {
        val initialRect = boundsHelper.computeSuggestedLaunchBounds(widthDp = 290, heightDp = 220)

        rootView = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18 * density
                setColor(Color.parseColor("#F20F172A"))
                setStroke((2 * density).roundToInt(), Color.parseColor("#38BDF8"))
            }
            elevation = 14 * density
            clipToOutline = true
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#1E3A8A"))
            val p = (10 * density).roundToInt()
            setPadding(p, p, p, p)
        }
        val dragTitle = TextView(context).apply {
            text = "Práctica de barra Skindows"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        minButton = TextView(context).apply {
            text = "Min"
            setTextColor(Color.parseColor("#BAE6FD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            val pH = (10 * density).roundToInt()
            val pV = (4 * density).roundToInt()
            setPadding(pH, pV, pH, pV)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 8 * density
                setColor(Color.parseColor("#3338BDF8"))
            }
            setOnClickListener {
                if (stepIndex <= 1) {
                    stepIndex = 2
                    updateStepUi()
                }
            }
        }
        header.addView(dragTitle)
        header.addView(minButton)
        rootView.addView(header)

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            val p = (16 * density).roundToInt()
            setPadding(p, p, p, p)
        }
        instructionView = TextView(context).apply {
            text = steps[0]
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
        }
        finishButton = TextView(context).apply {
            text = "Salir de práctica"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            val pH = (16 * density).roundToInt()
            val pV = (8 * density).roundToInt()
            setPadding(pH, pV, pH, pV)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 14 * density
                setColor(Color.parseColor("#2563EB"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (12 * density).roundToInt()
            }
            setOnClickListener {
                if (stepIndex == 2) onCompleted()
                destroy()
            }
        }
        body.addView(instructionView)
        body.addView(finishButton)
        rootView.addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        params = WindowManager.LayoutParams(
            initialRect.width(),
            initialRect.height(),
            wmController.overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialRect.left
            y = initialRect.top
        }

        setupDrag(dragTitle)
    }

    private fun setupDrag(dragView: View) {
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        dragView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).roundToInt()
                    val dy = (event.rawY - downY).roundToInt()
                    if (abs(dx) > 12 || abs(dy) > 12) moved = true
                    params.x = startX + dx
                    params.y = startY + dy
                    wmController.updateOverlayView(rootView, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved && stepIndex == 0) {
                        stepIndex = 1
                        updateStepUi()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun updateStepUi() {
        instructionView.text = steps[stepIndex]
        finishButton.text = if (stepIndex == 2) "Finalizar práctica" else "Salir de práctica"
    }

    fun showWindow() {
        if (!Settings.canDrawOverlays(context)) {
            Toast.makeText(context, context.getString(R.string.overlay_permission_required), Toast.LENGTH_LONG).show()
            return
        }
        if (isShowing) return
        if (wmController.addOverlayView(rootView, params)) {
            isShowing = true
        }
    }

    fun destroy() {
        if (!isShowing) return
        wmController.removeOverlayView(rootView)
        isShowing = false
    }
}
