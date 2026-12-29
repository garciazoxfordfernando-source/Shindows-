package com.skindows.freeform.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.example.R
import com.skindows.freeform.core.DeviceCapabilities
import com.skindows.freeform.core.SkindowsPreferences
import com.skindows.freeform.database.WindowProfileEntity
import com.skindows.freeform.diagnostics.LocalLogRepository
import com.skindows.freeform.model.InitialWindowSize
import com.skindows.freeform.model.InstalledAppInfo
import com.skindows.freeform.repository.AppProfileRepository
import com.skindows.freeform.shizuku.ShizukuManager
import com.skindows.freeform.shizuku.ShizukuResult
import com.skindows.freeform.utils.PackageUtils
import com.skindows.freeform.window.FreeformLauncher
import com.skindows.freeform.window.FreeformWindowCoordinator
import com.skindows.freeform.window.LaunchOutcome
import com.skindows.freeform.window.WindowActionHandler
import com.skindows.freeform.window.WindowManagerController
import com.skindows.freeform.window.WindowRepository
import com.skindows.freeform.window.WindowState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Centro de control flotante unificado y persistente de Skindows.
 * Concentra Aplicaciones, Ventanas Freeform activas/minimizadas y Tamaños/Redimensionado
 * en un único overlay acoplable, movible, contraíble a píldora y sin botones duplicados.
 */
class ChooseAppFloatingView(
    private val context: Context,
    private val wmController: WindowManagerController,
    private val profileRepository: AppProfileRepository,
    private val windowRepository: WindowRepository,
    private val windowActionHandler: WindowActionHandler,
    private val freeformLauncher: FreeformLauncher,
    private val preferences: SkindowsPreferences,
    private val windowCoordinator: FreeformWindowCoordinator,
    private val deviceCapabilities: DeviceCapabilities,
    private val shizukuManager: ShizukuManager,
    private val logs: LocalLogRepository,
    private val onDismissed: () -> Unit
) {

    enum class ControlTab(val key: String, val label: String) {
        APPS("APPS", "Apps"),
        WINDOWS("WINDOWS", "Ventanas"),
        SIZES("SIZES", "Tamaños");

        companion object {
            fun fromKey(key: String?): ControlTab =
                entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: APPS
        }
    }

    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)

    private var rootView: FrameLayout? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var expandedPanel: LinearLayout? = null
    private var collapsedPill: LinearLayout? = null
    private var collapsedBadgeView: TextView? = null
    private var titleStatusView: TextView? = null
    private var statusFooterView: TextView? = null
    private var tabContentContainer: LinearLayout? = null
    private var tabButtons = LinkedHashMap<ControlTab, TextView>()
    private var tabContentScrollView: MaxHeightScrollView? = null

    private var appsSearchEditText: EditText? = null
    private var appsRowsContainer: LinearLayout? = null
    private var filterAllChip: TextView? = null
    private var filterFavChip: TextView? = null

    private var activeTab: ControlTab = ControlTab.APPS
    private var isPanelCollapsed: Boolean = false
    private var isTemporarilyHidden: Boolean = false

    private var installedApps: List<InstalledAppInfo> = emptyList()
    private var favoriteKeys: Set<String> = emptySet()
    private var profilesByKey: Map<String, WindowProfileEntity> = emptyMap()
    private var latestWindows: List<WindowState> = emptyList()

    private var searchQuery: String = ""
    private var favoritesOnly: Boolean = false
    private var selectedWindowId: String? = null
    private var selectedSizeApp: InstalledAppInfo? = null
    private var targetWidthDp: Int = 340
    private var targetHeightDp: Int = 520
    private var sizeFieldsInitialized = false
    private var statusMessage: String = "Centro unificado listo."

    private var windowsObserverJob: Job? = null
    private var favoritesObserverJob: Job? = null
    private var profilesObserverJob: Job? = null
    private var shizukuObserverJob: Job? = null
    private var loadAppsJob: Job? = null

    val isShowing: Boolean
        get() = rootView?.isAttachedToWindow == true

    val isCollapsed: Boolean
        get() = isPanelCollapsed

    val currentTab: ControlTab
        get() = activeTab

    internal val rootViewForTest: View?
        get() = rootView

    fun show(sideLeft: Boolean = true, initialTabKey: String? = null) {
        if (!Settings.canDrawOverlays(context)) {
            logs.logWarn(TAG, "Sin permiso de superposición para abrir el centro de control.")
            return
        }

        if (!scope.coroutineContext[Job]!!.isActive) {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        }

        if (rootView?.isAttachedToWindow == true) {
            if (!initialTabKey.isNullOrBlank()) {
                selectTab(ControlTab.fromKey(initialTabKey), persist = true)
            }
            if (isPanelCollapsed) {
                setCollapsed(false)
            }
            return
        }

        scope.launch {
            val prefsSnapshot = withContext(Dispatchers.IO) { preferences.current() }
            if (!sizeFieldsInitialized) {
                targetWidthDp = prefsSnapshot.defaultWindowWidthDp.coerceIn(140, 1600)
                targetHeightDp = prefsSnapshot.defaultWindowHeightDp.coerceIn(180, 1800)
                sizeFieldsInitialized = true
            }
            activeTab = if (!initialTabKey.isNullOrBlank()) {
                ControlTab.fromKey(initialTabKey)
            } else {
                ControlTab.fromKey(prefsSnapshot.lastControlTab)
            }
            isPanelCollapsed = false
            latestWindows = windowRepository.windows.value

            buildOverlayHierarchy()
            val dm = context.resources.displayMetrics
            val panelWidthPx = (310 * density).roundToInt()
                .coerceAtMost((dm.widthPixels * 0.90f).roundToInt())
                .coerceAtLeast((240 * density).roundToInt())

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                wmController.overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = if (sideLeft) (14 * density).roundToInt() else (dm.widthPixels - panelWidthPx - (14 * density).roundToInt()).coerceAtLeast(0)
                y = (76 * density).roundToInt()
            }

            expandedPanel?.layoutParams = FrameLayout.LayoutParams(
                panelWidthPx,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )

            val view = rootView ?: return@launch
            if (wmController.addOverlayView(view, params)) {
                layoutParams = params
                startObservingState()
                ensureAppsLoaded(forceReload = installedApps.isEmpty())
                renderActiveTab()
                scope.launch(Dispatchers.IO) {
                    preferences.setControlCenterActive(true)
                    preferences.setLastControlTab(activeTab.key)
                }
                logs.logInfo(TAG, "Centro flotante unificado abierto en pestaña ${activeTab.key}.")
            } else {
                cleanupObserversAndViews()
                onDismissed()
            }
        }
    }

    fun selectTab(tab: ControlTab, persist: Boolean = true) {
        val changed = activeTab != tab
        activeTab = tab
        if (activeTab != ControlTab.APPS) {
            restoreNonFocusableFlag()
        }
        updateTabButtonStyles()
        if (persist) {
            scope.launch(Dispatchers.IO) {
                preferences.setLastControlTab(tab.key)
            }
        }
        if (changed || tabContentContainer?.childCount == 0) {
            renderActiveTab()
        }
    }

    fun setCollapsed(collapsed: Boolean) {
        if (isPanelCollapsed == collapsed) return
        isPanelCollapsed = collapsed
        if (collapsed) {
            restoreNonFocusableFlag()
        }
        expandedPanel?.visibility = if (collapsed) View.GONE else View.VISIBLE
        collapsedPill?.visibility = if (collapsed) View.VISIBLE else View.GONE
        updateCollapsedBadge()
        clampOverlayPositionToScreen()
    }

    fun setTemporarilyHidden(hidden: Boolean) {
        isTemporarilyHidden = hidden
        rootView?.visibility = if (hidden) View.GONE else View.VISIBLE
        if (hidden) restoreNonFocusableFlag()
    }

    fun dismiss(userRequested: Boolean = true) {
        restoreNonFocusableFlag()
        cleanupObserversAndViews()
        if (userRequested) {
            scope.launch(Dispatchers.IO) {
                preferences.setControlCenterActive(false)
            }
        }
        onDismissed()
    }

    fun destroy() {
        restoreNonFocusableFlag()
        cleanupObserversAndViews()
        scope.cancel()
    }

    private fun cleanupObserversAndViews() {
        windowsObserverJob?.cancel()
        favoritesObserverJob?.cancel()
        profilesObserverJob?.cancel()
        shizukuObserverJob?.cancel()
        loadAppsJob?.cancel()
        windowsObserverJob = null
        favoritesObserverJob = null
        profilesObserverJob = null
        shizukuObserverJob = null
        loadAppsJob = null

        rootView?.let { wmController.removeOverlayView(it) }
        rootView = null
        layoutParams = null
        expandedPanel = null
        collapsedPill = null
        collapsedBadgeView = null
        titleStatusView = null
        statusFooterView = null
        tabContentContainer = null
        tabContentScrollView = null
        tabButtons.clear()
        appsSearchEditText = null
        appsRowsContainer = null
        filterAllChip = null
        filterFavChip = null
    }

    private fun startObservingState() {
        windowsObserverJob?.cancel()
        windowsObserverJob = scope.launch {
            windowRepository.windows.collectLatest { windows ->
                latestWindows = windows
                val selectedExists = selectedWindowId != null && windows.any { it.windowId == selectedWindowId }
                if (!selectedExists) {
                    selectedWindowId = windows.firstOrNull { !it.isMinimized }?.windowId ?: windows.firstOrNull()?.windowId
                }
                updateWindowTabBadge()
                updateCollapsedBadge()
                if (!isPanelCollapsed && !isTemporarilyHidden &&
                    (activeTab == ControlTab.WINDOWS || activeTab == ControlTab.SIZES)
                ) {
                    renderActiveTab()
                }
            }
        }

        favoritesObserverJob?.cancel()
        favoritesObserverJob = scope.launch {
            profileRepository.favoriteApps.collectLatest { favs ->
                favoriteKeys = favs.map { "${it.packageName}:${it.userId}" }.toSet()
                if (activeTab == ControlTab.APPS) {
                    renderAppsListOnly()
                }
            }
        }

        profilesObserverJob?.cancel()
        profilesObserverJob = scope.launch {
            profileRepository.allProfiles.collectLatest { profiles ->
                profilesByKey = profiles.associateBy { "${it.packageName}:${it.userId}" }
                if (activeTab == ControlTab.APPS) {
                    renderAppsListOnly()
                } else if (activeTab == ControlTab.SIZES) {
                    renderSizesTab()
                }
            }
        }

        shizukuObserverJob?.cancel()
        shizukuObserverJob = scope.launch {
            shizukuManager.state.collectLatest { shizukuState ->
                titleStatusView?.text = if (shizukuState.isControlServiceReady) {
                    if (shizukuState.isSui) "Sui OK" else "Shizuku OK"
                } else {
                    "Nativo"
                }
                titleStatusView?.setTextColor(
                    if (shizukuState.isControlServiceReady) Color.parseColor("#34D399") else Color.parseColor("#FBBF24")
                )
            }
        }
    }

    private fun ensureAppsLoaded(forceReload: Boolean = false) {
        if (!forceReload && installedApps.isNotEmpty()) return
        if (loadAppsJob?.isActive == true) return
        loadAppsJob = scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                PackageUtils.loadInstalledApps(context)
            }
            installedApps = loaded
            if (selectedSizeApp == null && loaded.isNotEmpty()) {
                selectedSizeApp = loaded.firstOrNull()
            }
            if (activeTab == ControlTab.APPS) {
                renderAppsListOnly()
            } else if (activeTab == ControlTab.SIZES) {
                renderSizesTab()
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildOverlayHierarchy() {
        val root = FrameLayout(context).apply {
            tag = "cc_root"
            visibility = if (isTemporarilyHidden) View.GONE else View.VISIBLE
        }

        val dm = context.resources.displayMetrics
        val maxScrollPx = (dm.heightPixels * 0.54f).roundToInt().coerceAtLeast((240 * density).roundToInt())

        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            tag = "cc_expanded_panel"
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18 * density
                setColor(Color.parseColor("#F40F172A"))
                setStroke((1.2f * density).roundToInt(), Color.parseColor("#38BDF8"))
            }
            val p = dp(10)
            setPadding(p, p, p, p)
            elevation = 16 * density
        }

        // Header (drag handle + status + collapse + close)
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            tag = "cc_header"
            setPadding(dp(2), dp(2), dp(2), dp(6))
        }
        attachDragTouchListener(header, onTap = null)

        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleText = TextView(context).apply {
            text = "Centro Freeform"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val statusBadge = TextView(context).apply {
            val ready = shizukuManager.state.value.isControlServiceReady
            text = if (ready) "Shizuku OK" else "Nativo"
            setTextColor(if (ready) Color.parseColor("#34D399") else Color.parseColor("#FBBF24"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setPadding(dp(6), dp(2), dp(6), dp(2))
            background = pillDrawable("#1E293B", "#334155", radiusDp = 8f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(6)
            }
        }
        titleStatusView = statusBadge
        titleRow.addView(titleText)
        titleRow.addView(statusBadge)
        titleCol.addView(titleRow)

        val collapseBtn = TextView(context).apply {
            text = "—"
            tag = "cc_collapse_btn"
            contentDescription = "Contraer centro flotante"
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minWidth = dp(44)
            minHeight = dp(44)
            background = pillDrawable("#1E293B", "#475569", radiusDp = 10f)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(36)).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { setCollapsed(true) }
        }

        val closeBtn = TextView(context).apply {
            text = "✕"
            tag = "cc_close_btn"
            contentDescription = "Cerrar centro flotante"
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minWidth = dp(44)
            minHeight = dp(44)
            background = pillDrawable("#2D161D", "#7F1D1D", radiusDp = 10f)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(36))
            setOnClickListener { dismiss(userRequested = true) }
        }

        header.addView(titleCol)
        header.addView(collapseBtn)
        header.addView(closeBtn)
        panel.addView(header)

        // Internal Tab Bar (Apps | Ventanas | Tamaños)
        val tabBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            tag = "cc_tab_bar"
            background = pillDrawable("#162033", "#24324B", radiusDp = 12f)
            val p = dp(3)
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }
        tabButtons.clear()
        ControlTab.entries.forEach { tab ->
            val btn = TextView(context).apply {
                text = tab.label
                tag = "cc_tab_${tab.key.lowercase()}"
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                minHeight = dp(36)
                setPadding(dp(4), dp(6), dp(4), dp(6))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { selectTab(tab, persist = true) }
            }
            tabButtons[tab] = btn
            tabBar.addView(btn)
        }
        panel.addView(tabBar)

        // Scrollable dynamic content area
        val contentCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            tag = "cc_tab_content"
        }
        val scroll = MaxHeightScrollView(context, maxScrollPx).apply {
            isVerticalScrollBarEnabled = true
            addView(
                contentCol,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        tabContentContainer = contentCol
        tabContentScrollView = scroll
        panel.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        // Status footer
        val footer = TextView(context).apply {
            text = statusMessage
            tag = "cc_status_footer"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(4), dp(8), dp(4), dp(2))
        }
        statusFooterView = footer
        panel.addView(footer)

        // Collapsed draggable pill inside the same WindowManager root
        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            tag = "cc_collapsed_pill"
            contentDescription = "Expandir centro flotante de Skindows"
            visibility = View.GONE
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24 * density
                setColor(Color.parseColor("#F00F172A"))
                setStroke((1.5f * density).roundToInt(), Color.parseColor("#38BDF8"))
            }
            setPadding(dp(12), dp(8), dp(12), dp(8))
            minimumHeight = dp(44)
            elevation = 16 * density
        }
        val pillTitle = TextView(context).apply {
            text = "SK"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
        }
        val pillBadge = TextView(context).apply {
            text = ""
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(6), 0, 0, 0)
            visibility = View.GONE
        }
        pill.addView(pillTitle)
        pill.addView(pillBadge)
        attachDragTouchListener(pill, onTap = { setCollapsed(false) })

        collapsedPill = pill
        collapsedBadgeView = pillBadge
        expandedPanel = panel

        root.addView(panel)
        root.addView(
            pill,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        )
        rootView = root

        updateTabButtonStyles()
        updateWindowTabBadge()
        updateCollapsedBadge()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragTouchListener(view: View, onTap: (() -> Unit)?) {
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        view.setOnTouchListener { _, event ->
            val params = layoutParams ?: return@setOnTouchListener false
            val root = rootView ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!moved && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        moved = true
                    }
                    if (moved) {
                        val dm = context.resources.displayMetrics
                        val viewW = root.width.coerceAtLeast(dp(56))
                        val viewH = root.height.coerceAtLeast(dp(44))
                        params.x = (startX + dx).roundToInt().coerceIn(0, (dm.widthPixels - viewW).coerceAtLeast(0))
                        params.y = (startY + dy).roundToInt().coerceIn(0, (dm.heightPixels - viewH).coerceAtLeast(0))
                        wmController.updateOverlayView(root, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved && onTap != null) {
                        onTap()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun clampOverlayPositionToScreen() {
        val params = layoutParams ?: return
        val root = rootView ?: return
        val dm = context.resources.displayMetrics
        val approxW = if (isPanelCollapsed) dp(72) else (expandedPanel?.width?.takeIf { it > 0 } ?: dp(300))
        val approxH = if (isPanelCollapsed) dp(48) else dp(320)
        params.x = params.x.coerceIn(0, (dm.widthPixels - approxW).coerceAtLeast(0))
        params.y = params.y.coerceIn(0, (dm.heightPixels - approxH).coerceAtLeast(0))
        wmController.updateOverlayView(root, params)
    }

    private fun updateTabButtonStyles() {
        tabButtons.forEach { (tab, btn) ->
            val selected = tab == activeTab
            btn.background = if (selected) {
                pillDrawable("#2563EB", "#60A5FA", radiusDp = 9f)
            } else {
                null
            }
            btn.setTextColor(if (selected) Color.WHITE else Color.parseColor("#94A3B8"))
        }
    }

    private fun updateWindowTabBadge() {
        val count = latestWindows.size
        tabButtons[ControlTab.WINDOWS]?.text = if (count > 0) "Ventanas ($count)" else "Ventanas"
    }

    private fun updateCollapsedBadge() {
        val activeCount = latestWindows.count { !it.isMinimized }
        val bubbleCount = latestWindows.count { it.isMinimized }
        val parts = buildList {
            if (activeCount > 0) add("${activeCount}v")
            if (bubbleCount > 0) add("${bubbleCount}b")
        }
        val text = parts.joinToString("·")
        collapsedBadgeView?.text = text
        collapsedBadgeView?.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
    }

    private fun updateStatus(message: String) {
        statusMessage = message
        statusFooterView?.text = message
    }

    private fun renderActiveTab() {
        when (activeTab) {
            ControlTab.APPS -> renderAppsTab()
            ControlTab.WINDOWS -> renderWindowsTab()
            ControlTab.SIZES -> renderSizesTab()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun renderAppsTab() {
        val container = tabContentContainer ?: return
        container.removeAllViews()
        appsSearchEditText = null
        appsRowsContainer = null
        filterAllChip = null
        filterFavChip = null

        val searchBox = EditText(context).apply {
            tag = "cc_apps_search_input"
            hint = "Buscar aplicación o paquete..."
            setHintTextColor(Color.parseColor("#64748B"))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            isSingleLine = true
            setText(searchQuery)
            setSelection(text?.length ?: 0)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = pillDrawable("#1E293B", "#334155", radiusDp = 12f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
            setOnTouchListener { v, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    enableFocusableForInput(v)
                }
                false
            }
            onFocusChangeListener = View.OnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) {
                    restoreNonFocusableFlag()
                }
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    val next = s?.toString().orEmpty()
                    if (next != searchQuery) {
                        searchQuery = next
                        renderAppsListOnly()
                    }
                }
            })
        }
        appsSearchEditText = searchBox
        container.addView(searchBox)

        // Filter row + refresh
        val filterRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }
        val allChip = buildCompactChip("Todas", selected = !favoritesOnly, tag = "cc_apps_filter_all") {
            favoritesOnly = false
            updateFilterChips()
            renderAppsListOnly()
        }
        val favChip = buildCompactChip("Favoritas", selected = favoritesOnly, tag = "cc_apps_filter_favs") {
            favoritesOnly = true
            updateFilterChips()
            renderAppsListOnly()
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginStart = dp(6)
        }
        val refreshChip = buildCompactChip("Recargar", selected = false, tag = "cc_apps_reload_btn") {
            updateStatus("Actualizando lista de aplicaciones...")
            ensureAppsLoaded(forceReload = true)
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginStart = dp(6)
        }
        filterAllChip = allChip
        filterFavChip = favChip
        filterRow.addView(allChip)
        filterRow.addView(favChip)
        filterRow.addView(refreshChip)
        container.addView(filterRow)

        val rowsCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            tag = "cc_apps_list"
        }
        appsRowsContainer = rowsCol
        container.addView(rowsCol)

        renderAppsListOnly()
    }

    private fun updateFilterChips() {
        filterAllChip?.let { styleCompactChip(it, selected = !favoritesOnly) }
        filterFavChip?.let { styleCompactChip(it, selected = favoritesOnly) }
    }

    private fun renderAppsListOnly() {
        val rowsCol = appsRowsContainer ?: return
        rowsCol.removeAllViews()

        if (installedApps.isEmpty()) {
            rowsCol.addView(emptyMessageView("Cargando aplicaciones instaladas..."))
            return
        }

        val filtered = installedApps.filter { app ->
            val key = "${app.packageName}:${app.userId}"
            val favMatch = !favoritesOnly || favoriteKeys.contains(key)
            val queryMatch = searchQuery.isBlank() ||
                app.label.contains(searchQuery, ignoreCase = true) ||
                app.packageName.contains(searchQuery, ignoreCase = true)
            favMatch && queryMatch
        }

        if (filtered.isEmpty()) {
            rowsCol.addView(
                emptyMessageView(
                    if (favoritesOnly) "No hay favoritas que coincidan con el filtro."
                    else "Sin aplicaciones que coincidan con \"$searchQuery\"."
                )
            )
            return
        }

        filtered.forEach { app ->
            val key = "${app.packageName}:${app.userId}"
            val isFav = favoriteKeys.contains(key)
            val profile = profilesByKey[key]
            val subtitleParts = buildList {
                add(app.packageName)
                if (profile != null) add("${profile.widthDp}×${profile.heightDp}dp")
                if (!app.supportsFreeformResizing) add("Fija")
            }

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                tag = "cc_app_row_${app.packageName}_${app.userId}"
                background = pillDrawable("#172338", "#273652", radiusDp = 12f)
                setPadding(dp(8), dp(7), dp(8), dp(7))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(6)
                }
                setOnClickListener {
                    launchAppFromOverlay(app)
                }
            }

            val iconView = ImageView(context).apply {
                if (app.icon != null) setImageDrawable(app.icon) else setImageResource(R.mipmap.ic_launcher_round)
                contentDescription = app.label
                val sizePx = dp(32)
                layoutParams = LinearLayout.LayoutParams(sizePx, sizePx).apply {
                    marginEnd = dp(8)
                }
            }

            val infoCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val titleTv = TextView(context).apply {
                text = app.label
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val subTv = TextView(context).apply {
                text = subtitleParts.joinToString(" · ")
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            infoCol.addView(titleTv)
            infoCol.addView(subTv)

            val favBtn = TextView(context).apply {
                text = if (isFav) "★" else "☆"
                tag = "cc_fav_${app.packageName}_${app.userId}"
                contentDescription = if (isFav) "Quitar de favoritas" else "Marcar como favorita"
                setTextColor(if (isFav) Color.parseColor("#FBBF24") else Color.parseColor("#64748B"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36)).apply {
                    marginEnd = dp(4)
                }
                setOnClickListener {
                    scope.launch(Dispatchers.IO) {
                        profileRepository.toggleFavorite(app.packageName, app.userId, !isFav)
                    }
                    updateStatus(if (isFav) "${app.label} quitada de favoritas." else "${app.label} añadida a favoritas.")
                }
            }

            val openBtn = TextView(context).apply {
                text = "Abrir"
                tag = "cc_launch_${app.packageName}_${app.userId}"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                background = pillDrawable("#2563EB", "#60A5FA", radiusDp = 8f)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dp(34)
                )
                setOnClickListener {
                    launchAppFromOverlay(app)
                }
            }

            row.addView(iconView)
            row.addView(infoCol)
            row.addView(favBtn)
            row.addView(openBtn)
            rowsCol.addView(row)
        }
    }

    private fun launchAppFromOverlay(app: InstalledAppInfo) {
        restoreNonFocusableFlag()
        selectedSizeApp = app
        updateStatus("Abriendo ${app.label} en Freeform...")
        scope.launch {
            when (val outcome = freeformLauncher.launchApp(
                packageName = app.packageName,
                activityName = app.activityName,
                userId = app.userId
            )) {
                is LaunchOutcome.WindowOpened -> {
                    selectedWindowId = outcome.windowId
                    val taskSuffix = if (outcome.taskId > 0) " (Task #${outcome.taskId})" else ""
                    updateStatus("${app.label} abierta$taskSuffix.")
                }
                is LaunchOutcome.LaunchedExternally -> {
                    updateStatus(outcome.note ?: "${app.label} abierta con Freeform nativo.")
                }
                is LaunchOutcome.Failed -> {
                    updateStatus(outcome.reason)
                }
            }
        }
    }

    private fun renderWindowsTab() {
        val container = tabContentContainer ?: return
        container.removeAllViews()

        if (latestWindows.isEmpty()) {
            container.addView(emptyMessageView("No hay ventanas Freeform o burbujas activas en este momento."))
            val goAppsBtn = buildActionButton("Abrir una app", primary = true, tag = "cc_win_go_apps_btn") {
                selectTab(ControlTab.APPS, persist = true)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(38)
                ).apply { topMargin = dp(6) }
            }
            container.addView(goAppsBtn)
            return
        }

        // Bulk controls row (strictly minimize all / restore all)
        val bulkRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }
        val minAllBtn = buildActionButton("Min. todas", primary = false, tag = "cc_win_minimize_all_btn") {
            windowActionHandler.minimizeAll()
            updateStatus("Minimizando ventanas abiertas a burbujas.")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(6) }
        }
        val restoreAllBtn = buildActionButton("Rest. todas", primary = true, tag = "cc_win_restore_all_btn") {
            windowActionHandler.restoreAll()
            updateStatus("Restaurando ventanas minimizadas.")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f)
        }
        bulkRow.addView(minAllBtn)
        bulkRow.addView(restoreAllBtn)
        container.addView(bulkRow)

        latestWindows.forEach { win ->
            val isSelected = win.windowId == selectedWindowId
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                tag = "cc_win_card_${win.windowId}"
                background = pillDrawable(
                    fillHex = if (isSelected) "#1B2E4B" else "#172338",
                    strokeHex = if (isSelected) "#38BDF8" else "#273652",
                    radiusDp = 12f
                )
                setPadding(dp(10), dp(8), dp(10), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(8)
                }
                setOnClickListener {
                    selectedWindowId = win.windowId
                    renderWindowsTab()
                }
            }

            val topRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val nameCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val titleTv = TextView(context).apply {
                text = win.appName
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val taskText = if (win.taskId > 0) "Task #${win.taskId}" else "Sin taskId"
            val wDp = (win.width / density).roundToInt()
            val hDp = (win.height / density).roundToInt()
            val metaTv = TextView(context).apply {
                text = "$taskText · ${wDp}×${hDp}dp (${win.width}×${win.height}px)"
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            nameCol.addView(titleTv)
            nameCol.addView(metaTv)

            val statePill = TextView(context).apply {
                text = if (win.isMinimized) "Burbuja" else "Activa"
                setTextColor(if (win.isMinimized) Color.parseColor("#FBBF24") else Color.parseColor("#34D399"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(6), dp(2), dp(6), dp(2))
                background = pillDrawable("#0F172A", "#334155", radiusDp = 8f)
            }
            topRow.addView(nameCol)
            topRow.addView(statePill)
            card.addView(topRow)

            if (!win.minimizeNote.isNullOrBlank()) {
                val noteTv = TextView(context).apply {
                    text = win.minimizeNote
                    setTextColor(Color.parseColor("#CBD5E1"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                    setPadding(0, dp(4), 0, dp(2))
                }
                card.addView(noteTv)
            }

            // Strictly Skindows-allowed actions: Focus/Restore, Minimize to Bubble, Size, Detach overlay.
            val actionsRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(8)
                }
            }

            val focusOrRestoreBtn = buildActionButton(
                label = if (win.isMinimized) "Restaurar" else "Frente",
                primary = true,
                tag = "cc_win_focus_or_restore_${win.windowId}"
            ) {
                selectedWindowId = win.windowId
                if (win.isMinimized) {
                    windowActionHandler.restore(win.windowId)
                    updateStatus("Restaurando ${win.appName} (Task #${win.taskId}).")
                } else {
                    windowActionHandler.bringToFront(win.windowId)
                    updateStatus("${win.appName} traída al frente.")
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(34), 1.1f).apply { marginEnd = dp(4) }
            }
            actionsRow.addView(focusOrRestoreBtn)

            if (!win.isMinimized) {
                val minBtn = buildActionButton(
                    label = "Min",
                    primary = false,
                    tag = "cc_win_minimize_${win.windowId}"
                ) {
                    windowActionHandler.minimize(win.windowId)
                    updateStatus("${win.appName} minimizada a burbuja.")
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(34), 0.8f).apply { marginEnd = dp(4) }
                }
                actionsRow.addView(minBtn)

                val sizeBtn = buildActionButton(
                    label = "Tamaño",
                    primary = false,
                    tag = "cc_win_size_${win.windowId}"
                ) {
                    selectedWindowId = win.windowId
                    targetWidthDp = (win.width / density).roundToInt().coerceIn(140, 1600)
                    targetHeightDp = (win.height / density).roundToInt().coerceIn(180, 1800)
                    selectTab(ControlTab.SIZES, persist = true)
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(34), 1.0f).apply { marginEnd = dp(4) }
                }
                actionsRow.addView(sizeBtn)
            }

            val detachBtn = buildActionButton(
                label = "Desvinc.",
                primary = false,
                tag = "cc_win_detach_${win.windowId}"
            ) {
                windowActionHandler.detachOverlay(win.windowId)
                updateStatus("Superposición de Skindows retirada de ${win.appName}.")
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(34), 0.9f)
            }
            actionsRow.addView(detachBtn)

            card.addView(actionsRow)
            container.addView(card)
        }
    }

    private fun renderSizesTab() {
        val container = tabContentContainer ?: return
        container.removeAllViews()

        val dm = context.resources.displayMetrics
        val maxScreenWidthDp = (dm.widthPixels / density).roundToInt().coerceIn(320, 1600)
        val maxScreenHeightDp = (dm.heightPixels / density).roundToInt().coerceIn(420, 1800)
        targetWidthDp = targetWidthDp.coerceIn(140, maxScreenWidthDp)
        targetHeightDp = targetHeightDp.coerceIn(180, maxScreenHeightDp)

        // Preset buttons
        val presetsHeader = sectionLabel("Tamaños rápidos (dp)")
        container.addView(presetsHeader)

        val presetsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        val presets = listOf(
            Triple("Mini", 260, 400),
            Triple("Estándar", 340, 520),
            Triple("Amplia", 460, 660),
            Triple("Ancha", 580, 460)
        )
        presets.forEachIndexed { idx, (label, pw, ph) ->
            val chip = buildCompactChip(
                label = label,
                selected = abs(targetWidthDp - pw.coerceAtMost(maxScreenWidthDp)) <= 8 &&
                    abs(targetHeightDp - ph.coerceAtMost(maxScreenHeightDp)) <= 8,
                tag = "cc_size_preset_${label.lowercase()}"
            ) {
                targetWidthDp = pw.coerceIn(140, maxScreenWidthDp)
                targetHeightDp = ph.coerceIn(180, maxScreenHeightDp)
                renderSizesTab()
            }.apply {
                if (idx > 0) (layoutParams as LinearLayout.LayoutParams).marginStart = dp(4)
            }
            presetsRow.addView(chip)
        }
        container.addView(presetsRow)

        // Width slider + steppers
        container.addView(
            buildDimensionSliderCard(
                label = "Ancho objetivo",
                valueDp = targetWidthDp,
                minDp = 140,
                maxDp = maxScreenWidthDp,
                seekBarTag = "cc_size_width_seekbar",
                minusTag = "cc_size_width_minus",
                plusTag = "cc_size_width_plus",
                valueTag = "cc_size_width_value",
                onChanged = { newWidth -> targetWidthDp = newWidth }
            )
        )

        // Height slider + steppers
        container.addView(
            buildDimensionSliderCard(
                label = "Alto objetivo",
                valueDp = targetHeightDp,
                minDp = 180,
                maxDp = maxScreenHeightDp,
                seekBarTag = "cc_size_height_seekbar",
                minusTag = "cc_size_height_minus",
                plusTag = "cc_size_height_plus",
                valueTag = "cc_size_height_value",
                onChanged = { newHeight -> targetHeightDp = newHeight }
            )
        )

        // Target open window selector + live resize actions
        val openWindows = latestWindows.filter { !it.isMinimized }
        val selectedWin = openWindows.firstOrNull { it.windowId == selectedWindowId } ?: openWindows.firstOrNull()
        if (selectedWin != null) {
            selectedWindowId = selectedWin.windowId
        }

        container.addView(sectionLabel("Ventana abierta objetivo"))
        if (openWindows.isEmpty()) {
            container.addView(emptyMessageView("No hay ventanas Freeform abiertas. Puedes guardar el tamaño por defecto o inicial por app."))
        } else {
            val winSelectorRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) }
            }
            openWindows.forEachIndexed { idx, win ->
                val isSel = win.windowId == selectedWin?.windowId
                val label = if (win.supportsResizing) win.appName else "${win.appName} (Fija)"
                val chip = buildCompactChip(
                    label = label,
                    selected = isSel,
                    tag = "cc_size_win_select_${win.windowId}"
                ) {
                    selectedWindowId = win.windowId
                    renderSizesTab()
                }.apply {
                    if (idx > 0) (layoutParams as LinearLayout.LayoutParams).marginStart = dp(4)
                }
                winSelectorRow.addView(chip)
            }
            container.addView(winSelectorRow)
        }

        val liveActionRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        val applySelectedBtn = buildActionButton(
            label = "Aplicar a ventana",
            primary = true,
            tag = "cc_size_apply_selected_btn"
        ) {
            val target = openWindows.firstOrNull { it.windowId == selectedWindowId }
            if (target == null) {
                updateStatus("No hay una ventana abierta seleccionada.")
                return@buildActionButton
            }
            scope.launch {
                when (val res = windowCoordinator.resizeWindow(target.windowId, targetWidthDp, targetHeightDp)) {
                    is ShizukuResult.Success -> {
                        val rect = res.data
                        val actualW = (rect.width() / density).roundToInt()
                        val actualH = (rect.height() / density).roundToInt()
                        updateStatus("${target.appName} ajustada a ${actualW}×${actualH}dp.")
                    }
                    is ShizukuResult.Failure -> {
                        updateStatus(res.reason)
                    }
                }
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(6) }
        }
        val applyGlobalBtn = buildActionButton(
            label = "Aplicar a todas",
            primary = false,
            tag = "cc_size_apply_global_btn"
        ) {
            scope.launch {
                val res = windowCoordinator.applyGlobalSizeToOpenWindows(targetWidthDp, targetHeightDp)
                updateStatus(res.message)
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f)
        }
        liveActionRow.addView(applySelectedBtn)
        liveActionRow.addView(applyGlobalBtn)
        container.addView(liveActionRow)

        // Default initial launch size + per-app profile save
        val saveDefaultBtn = buildActionButton(
            label = "Guardar tamaño por defecto (${targetWidthDp}×${targetHeightDp}dp)",
            primary = false,
            tag = "cc_size_save_default_btn"
        ) {
            scope.launch(Dispatchers.IO) {
                preferences.setDefaultWindowSizeDp(targetWidthDp, targetHeightDp)
                withContext(Dispatchers.Main.immediate) {
                    updateStatus("Tamaño inicial por defecto guardado: ${targetWidthDp}×${targetHeightDp}dp.")
                }
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(36)
            ).apply { bottomMargin = dp(8) }
        }
        container.addView(saveDefaultBtn)

        val targetPkg = selectedWin?.packageName ?: selectedSizeApp?.packageName
        val targetUserId = selectedWin?.userId ?: selectedSizeApp?.userId ?: 0
        val targetAppLabel = selectedWin?.appName ?: selectedSizeApp?.label
        val targetCompatible = selectedWin?.supportsResizing ?: selectedSizeApp?.supportsFreeformResizing ?: true

        if (!targetPkg.isNullOrBlank() && !targetAppLabel.isNullOrBlank()) {
            val existingProfile = profilesByKey["$targetPkg:$targetUserId"]
            container.addView(sectionLabel("Tamaño inicial para $targetAppLabel"))
            val appProfileRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            val saveAppBtn = buildActionButton(
                label = if (targetCompatible) "Guardar para app" else "App fija (guardar igual)",
                primary = false,
                tag = "cc_size_save_app_btn"
            ) {
                scope.launch(Dispatchers.IO) {
                    profileRepository.saveProfile(
                        WindowProfileEntity(
                            packageName = targetPkg,
                            userId = targetUserId,
                            initialSize = InitialWindowSize.CUSTOM.key,
                            widthDp = targetWidthDp,
                            heightDp = targetHeightDp
                        )
                    )
                    withContext(Dispatchers.Main.immediate) {
                        updateStatus("Tamaño inicial ${targetWidthDp}×${targetHeightDp}dp guardado para $targetAppLabel.")
                    }
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(36), 1.3f)
                    .apply { if (existingProfile != null) marginEnd = dp(6) }
            }
            appProfileRow.addView(saveAppBtn)

            if (existingProfile != null) {
                val delAppBtn = buildActionButton(
                    label = "Quitar",
                    primary = false,
                    tag = "cc_size_delete_app_btn"
                ) {
                    scope.launch(Dispatchers.IO) {
                        profileRepository.deleteProfile(targetPkg, targetUserId)
                        withContext(Dispatchers.Main.immediate) {
                            updateStatus("Perfil inicial eliminado para $targetAppLabel.")
                        }
                    }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(36), 0.7f)
                }
                appProfileRow.addView(delAppBtn)
            }
            container.addView(appProfileRow)
        }
    }

    private fun buildDimensionSliderCard(
        label: String,
        valueDp: Int,
        minDp: Int,
        maxDp: Int,
        seekBarTag: String,
        minusTag: String,
        plusTag: String,
        valueTag: String,
        onChanged: (Int) -> Unit
    ): View {
        val safeMax = maxDp.coerceAtLeast(minDp + 20)
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = pillDrawable("#172338", "#273652", radiusDp = 12f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleTv = TextView(context).apply {
            text = label
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val valueTv = TextView(context).apply {
            text = "$valueDp dp"
            tag = valueTag
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, dp(8), 0)
        }

        lateinit var seekBar: SeekBar
        val minusBtn = buildCompactChip("-10", selected = false, tag = minusTag) {
            val next = (valueDp - 10).coerceIn(minDp, safeMax)
            onChanged(next)
            seekBar.progress = next - minDp
            valueTv.text = "$next dp"
            renderSizesTab()
        }
        val plusBtn = buildCompactChip("+10", selected = false, tag = plusTag) {
            val next = (valueDp + 10).coerceIn(minDp, safeMax)
            onChanged(next)
            seekBar.progress = next - minDp
            valueTv.text = "$next dp"
            renderSizesTab()
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginStart = dp(4)
        }

        topRow.addView(titleTv)
        topRow.addView(valueTv)
        topRow.addView(minusBtn)
        topRow.addView(plusBtn)
        card.addView(topRow)

        seekBar = SeekBar(context).apply {
            tag = seekBarTag
            max = safeMax - minDp
            progress = (valueDp - minDp).coerceIn(0, max)
            setPadding(dp(4), dp(6), dp(4), dp(2))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val next = minDp + progress
                        onChanged(next)
                        valueTv.text = "$next dp"
                    }
                }

                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        }
        card.addView(seekBar)
        return card
    }

    private fun enableFocusableForInput(editText: View) {
        val params = layoutParams ?: return
        val root = rootView ?: return
        if ((params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0) {
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            wmController.updateOverlayView(root, params)
        }
        editText.isFocusable = true
        editText.isFocusableInTouchMode = true
        editText.requestFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun restoreNonFocusableFlag() {
        val params = layoutParams ?: return
        val root = rootView ?: return
        val desired = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        if (params.flags != desired) {
            params.flags = desired
            wmController.updateOverlayView(root, params)
        }
        appsSearchEditText?.clearFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(root.windowToken, 0)
    }

    private fun sectionLabel(text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(Color.parseColor("#94A3B8"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(dp(2), dp(2), dp(2), dp(4))
    }

    private fun emptyMessageView(text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(Color.parseColor("#CBD5E1"))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        background = pillDrawable("#172338", "#273652", radiusDp = 12f)
        setPadding(dp(12), dp(12), dp(12), dp(12))
    }

    private fun buildCompactChip(
        label: String,
        selected: Boolean,
        tag: String,
        onClick: () -> Unit
    ): TextView {
        return TextView(context).apply {
            text = label
            this.tag = tag
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(9), dp(6), dp(9), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(32)
            )
            styleCompactChip(this, selected)
            setOnClickListener { onClick() }
        }
    }

    private fun styleCompactChip(view: TextView, selected: Boolean) {
        view.background = pillDrawable(
            fillHex = if (selected) "#2563EB" else "#1E293B",
            strokeHex = if (selected) "#60A5FA" else "#334155",
            radiusDp = 10f
        )
        view.setTextColor(if (selected) Color.WHITE else Color.parseColor("#CBD5E1"))
    }

    private fun buildActionButton(
        label: String,
        primary: Boolean,
        tag: String,
        onClick: () -> Unit
    ): TextView {
        return TextView(context).apply {
            text = label
            this.tag = tag
            setTextColor(if (primary) Color.WHITE else Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = pillDrawable(
                fillHex = if (primary) "#2563EB" else "#1E293B",
                strokeHex = if (primary) "#60A5FA" else "#334155",
                radiusDp = 10f
            )
            setOnClickListener { onClick() }
        }
    }

    private fun pillDrawable(fillHex: String, strokeHex: String, radiusDp: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * density
            setColor(Color.parseColor(fillHex))
            setStroke((1 * density).roundToInt().coerceAtLeast(1), Color.parseColor(strokeHex))
        }
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()

    private class MaxHeightScrollView(
        context: Context,
        private val maxHeightPx: Int
    ) : ScrollView(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val cappedHeightSpec = if (maxHeightPx > 0) {
                val existingSize = MeasureSpec.getSize(heightMeasureSpec)
                val existingMode = MeasureSpec.getMode(heightMeasureSpec)
                val bounded = if (existingMode == MeasureSpec.UNSPECIFIED) {
                    maxHeightPx
                } else {
                    existingSize.coerceAtMost(maxHeightPx)
                }
                MeasureSpec.makeMeasureSpec(bounded, MeasureSpec.AT_MOST)
            } else {
                heightMeasureSpec
            }
            super.onMeasure(widthMeasureSpec, cappedHeightSpec)
        }
    }

    companion object {
        private const val TAG = "UnifiedControlCenter"
    }
}
