package com.skindows.freeform.window

import android.content.Context
import android.graphics.Rect
import kotlin.math.roundToInt

/**
 * Calcula únicamente las coordenadas iniciales opcionales de lanzamiento (`ActivityOptions.setLaunchBounds`
 * o `am start --bounds`) para abrir una ventana Freeform nativa.
 *
 * NO impone límites ni restricciones durante el movimiento, ni bloquea el redimensionamiento,
 * orientación o relación de aspecto que gestionan Android y el fabricante.
 */
class FreeformLaunchBoundsHelper(private val context: Context) {

    fun computeSuggestedLaunchBounds(
        widthDp: Int = 340,
        heightDp: Int = 520,
        cascadeOffsetIndex: Int = 0
    ): Rect {
        val dm = context.resources.displayMetrics
        val density = dm.density.coerceAtLeast(1f)
        val screenW = dm.widthPixels.coerceAtLeast(320)
        val screenH = dm.heightPixels.coerceAtLeast(480)

        val desiredW = (widthDp.coerceIn(140, 1600) * density).roundToInt()
        val desiredH = (heightDp.coerceIn(180, 1800) * density).roundToInt()

        val width = desiredW.coerceAtMost((screenW * 0.96f).roundToInt()).coerceAtLeast(160)
        val height = desiredH.coerceAtMost((screenH * 0.90f).roundToInt()).coerceAtLeast(180)

        val cascadeStep = ((cascadeOffsetIndex % 5) * 28 * density).roundToInt()
        val left = ((screenW - width) / 2 + cascadeStep).coerceAtLeast(0)
        val top = ((screenH - height) / 2 + cascadeStep).coerceAtLeast((56 * density).roundToInt())

        return Rect(left, top, left + width, top + height)
    }

    fun computeResizedBounds(
        currentBounds: Rect,
        widthDp: Int,
        heightDp: Int
    ): Rect {
        val dm = context.resources.displayMetrics
        val density = dm.density.coerceAtLeast(1f)
        val screenW = dm.widthPixels.coerceAtLeast(320)
        val screenH = dm.heightPixels.coerceAtLeast(480)

        val targetW = (widthDp.coerceIn(140, 1600) * density).roundToInt()
            .coerceIn(160, screenW)
        val targetH = (heightDp.coerceIn(180, 1800) * density).roundToInt()
            .coerceIn(180, screenH)

        return Rect(
            currentBounds.left,
            currentBounds.top,
            currentBounds.left + targetW,
            currentBounds.top + targetH
        )
    }
}
