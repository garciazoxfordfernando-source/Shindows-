package com.skindows.freeform.overlay

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.R
import com.skindows.freeform.repository.AppProfileRepository
import com.skindows.freeform.ui.floating.FloatingActivity
import com.skindows.freeform.utils.PackageUtils
import com.skindows.freeform.window.FreeformLauncher
import com.skindows.freeform.window.WindowActionHandler
import com.skindows.freeform.window.WindowManagerController
import com.skindows.freeform.window.WindowRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class ChooseAppFloatingView(
    private val context: Context,
    private val wmController: WindowManagerController,
    private val profileRepository: AppProfileRepository,
    private val windowRepository: WindowRepository,
    private val windowActionHandler: WindowActionHandler,
    private val freeformLauncher: FreeformLauncher,
    private val onDismissed: () -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val density = context.resources.displayMetrics.density
    private var rootView: View? = null

    fun show(sideLeft: Boolean = true) {
        if (rootView?.isAttachedToWindow == true) return
        scope.launch {
            val favorites = withContext(Dispatchers.IO) {
                profileRepository.favoriteApps.first()
            }
            val minimized = windowRepository.windows.value.filter { it.isMinimized }

            val panel = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 20 * density
                    setColor(Color.parseColor("#F50F172A"))
                    setStroke((1.5f * density).roundToInt(), Color.parseColor("#38BDF8"))
                }
                val p = (12 * density).roundToInt()
                setPadding(p, p, p, p)
                elevation = 16 * density
            }

            val header = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val title = TextView(context).apply {
                text = "Skindows Rápido"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val closeBtn = TextView(context).apply {
                text = "Cerrar"
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setOnClickListener { dismiss() }
            }
            header.addView(title)
            header.addView(closeBtn)
            panel.addView(header)

            val listContainer = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
            }

            if (minimized.isNotEmpty()) {
                val minHeader = TextView(context).apply {
                    text = "Minimizadas (${minimized.size})"
                    setTextColor(Color.parseColor("#38BDF8"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setPadding(0, (8 * density).roundToInt(), 0, (4 * density).roundToInt())
                }
                listContainer.addView(minHeader)
                minimized.forEach { win ->
                    val row = buildAppRow(win.appName, "Restaurar", null) {
                        windowActionHandler.restore(win.windowId)
                        dismiss()
                    }
                    listContainer.addView(row)
                }
            }

            val favHeader = TextView(context).apply {
                text = "Favoritas"
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setPadding(0, (8 * density).roundToInt(), 0, (4 * density).roundToInt())
            }
            listContainer.addView(favHeader)

            if (favorites.isEmpty()) {
                val emptyText = TextView(context).apply {
                    text = "Sin favoritas aún. Abre 'Todas las apps' para elegir."
                    setTextColor(Color.parseColor("#CBD5E1"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setPadding(0, (6 * density).roundToInt(), 0, (8 * density).roundToInt())
                }
                listContainer.addView(emptyText)
            } else {
                favorites.forEach { fav ->
                    val icon = try {
                        context.packageManager.getApplicationIcon(fav.packageName)
                    } catch (_: Exception) {
                        null
                    }
                    val label = try {
                        val ai = context.packageManager.getApplicationInfo(fav.packageName, 0)
                        context.packageManager.getApplicationLabel(ai).toString()
                    } catch (_: Exception) {
                        fav.packageName
                    }
                    listContainer.addView(
                        buildAppRow(label, "Abrir", icon) {
                            scope.launch {
                                val activity = PackageUtils.resolveLaunchActivity(context, fav.packageName, fav.userId)
                                if (!activity.isNullOrBlank()) {
                                    freeformLauncher.launchApp(fav.packageName, activity, fav.userId)
                                }
                                dismiss()
                            }
                        }
                    )
                }
            }

            val allAppsBtn = TextView(context).apply {
                text = "Todas las apps"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                gravity = Gravity.CENTER
                val pV = (10 * density).roundToInt()
                setPadding(0, pV, 0, pV)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 12 * density
                    setColor(Color.parseColor("#2563EB"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (8 * density).roundToInt()
                }
                setOnClickListener {
                    dismiss()
                    context.startActivity(
                        Intent(context, FloatingActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
            }

            val scroll = ScrollView(context).apply {
                addView(listContainer)
            }
            panel.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (260 * density).roundToInt()))
            panel.addView(allAppsBtn)

            val params = WindowManager.LayoutParams(
                (230 * density).roundToInt(),
                WindowManager.LayoutParams.WRAP_CONTENT,
                wmController.overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER_VERTICAL or if (sideLeft) Gravity.START else Gravity.END
                x = (16 * density).roundToInt()
            }

            if (wmController.addOverlayView(panel, params)) {
                rootView = panel
            } else {
                onDismissed()
            }
        }
    }

    private fun buildAppRow(
        title: String,
        actionLabel: String,
        icon: android.graphics.drawable.Drawable?,
        onClick: () -> Unit
    ): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val pV = (6 * density).roundToInt()
            val pH = (6 * density).roundToInt()
            setPadding(pH, pV, pH, pV)
            setOnClickListener { onClick() }
        }
        val iv = ImageView(context).apply {
            if (icon != null) setImageDrawable(icon) else setImageResource(R.mipmap.ic_launcher_round)
            val s = (28 * density).roundToInt()
            layoutParams = LinearLayout.LayoutParams(s, s).apply {
                marginEnd = (8 * density).roundToInt()
            }
        }
        val tv = TextView(context).apply {
            text = title
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val chip = TextView(context).apply {
            text = actionLabel
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        row.addView(iv)
        row.addView(tv)
        row.addView(chip)
        return row
    }

    fun dismiss() {
        rootView?.let { wmController.removeOverlayView(it) }
        rootView = null
        onDismissed()
    }

    fun destroy() {
        rootView?.let { wmController.removeOverlayView(it) }
        rootView = null
        scope.cancel()
    }
}
