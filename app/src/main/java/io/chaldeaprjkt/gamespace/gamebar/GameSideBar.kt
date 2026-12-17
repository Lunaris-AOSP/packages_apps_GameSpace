/*
 * Copyright (C) 2025-2026 AxionOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.chaldeaprjkt.gamespace.gamebar

import android.annotation.SuppressLint
import android.content.*
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.view.*
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.*
import com.android.axion.compose.lifecycle.repeatWhenAttached
import com.android.axion.platform.AxPlatformClient
import io.chaldeaprjkt.gamespace.BuildFlags
import io.chaldeaprjkt.gamespace.R
import io.chaldeaprjkt.gamespace.data.AppSettings
import io.chaldeaprjkt.gamespace.data.SystemSettings
import io.chaldeaprjkt.gamespace.gamebar.brightness.*
import io.chaldeaprjkt.gamespace.gamebar.fps.*
import io.chaldeaprjkt.gamespace.gamebar.mapper.MapperController
import io.chaldeaprjkt.gamespace.gamebar.tiles.*
import io.chaldeaprjkt.gamespace.utils.*
import kotlin.math.roundToInt

internal class GameSidebar(
    private val context: Context,
    private val wm: WindowManager,
    private val handler: Handler,
    private val appSettings: AppSettings,
    private val screenUtils: ScreenUtils,
    private val danmakuService: DanmakuService,
    private val brightnessInteractor: BrightnessInteractor,
    private val fpsInteractor: FpsInteractor,
    private val performance: SessionPerformanceMonitor,
    private val gameModeUtils: GameModeUtils,
    private val settings: SystemSettings,
    private val tileRepository: TileRepository,
    private val platform: AxPlatformClient,
    private val mapperController: MapperController,
    private val musicController: MusicController,
) {
    private val gameBarLayoutParam = createGameBarLayoutParam()
    private val panelLayoutParam = createPanelLayoutParam()

    private var halfWidth = 0
    private var safeHeight = 0
    private var safeArea = 0
    private var shouldClose = false
    private var panelShowing = false

    private lateinit var gameBarView: ComposeView
    private var panelView: View? = null

    private val firstPaint = Runnable { initActions() }

    private var circleOnLeft = false
    private val dockedOnLeftState = mutableStateOf(false)

    private val noOpBackDispatcherOwner = object : OnBackPressedDispatcherOwner {
        override val onBackPressedDispatcher = OnBackPressedDispatcher()
        private val reg = LifecycleRegistry(this).apply {
            currentState = Lifecycle.State.RESUMED
        }
        override val lifecycle: Lifecycle get() = reg
    }

    private val panelDismissing = mutableStateOf(false)

    private val showFpsState = mutableStateOf(false)
    private var selectedCpu by mutableStateOf<Int?>(null)
    private val isLockedState = mutableStateOf(false)
    private val isRecordingState = mutableStateOf(false)
    private val isRecordingStartingState = mutableStateOf(false)
    private val isIdleState = mutableStateOf(true)
    private val collapseRequestState = mutableIntStateOf(0)
    private var pillExpanded = false
    private val pillExpandedState = mutableStateOf(false)
    private val barTopState = mutableIntStateOf(0)

    private val recordingListener = object : AxPlatformClient.Listener() {
        override fun onStateChanged(key: String, state: Bundle) {
            if (key == AxPlatformClient.FEATURE_SCREEN_RECORD) {
                updateRecordingState(state)
            }
        }
    }

    private fun updateRecordingState(state: Bundle) {
        isRecordingState.value = state.getBoolean("active", false)
        isRecordingStartingState.value = state.getBoolean("starting", false)
    }

    fun onCreate() {
        gameBarView = ComposeView(context).apply {
            repeatWhenAttached {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                    setContent {
                        CompositionLocalProvider(
                            LocalOnBackPressedDispatcherOwner provides noOpBackDispatcherOwner,
                        ) {
                            MaterialExpressiveTheme(
                            colorScheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context)
                                else dynamicLightColorScheme(context),
                            motionScheme = MotionScheme.expressive(),
                        ) {
                            val expanded = pillExpandedState.value
                            val apps = remember(expanded) {
                                if (expanded) getQuickStartApps(context) else emptyList()
                            }
                            val showFps = showFpsState.value
                            val fps = if (showFps) fpsInteractor.current.collectAsState().value else null
                            GameBarView(
                                apps = apps,
                                showFps = showFps,
                                fpsText = fps?.roundToInt()?.toString() ?: "—",
                                isLocked = isLockedState.value,
                                isRecording = isRecordingState.value,
                                isRecordingStarting = isRecordingStartingState.value,
                                isIdle = isIdleState.value,
                                idleAlpha = (appSettings.iconIdleAlpha / 100f).coerceAtLeast(0.05f),
                                dockedOnLeft = dockedOnLeftState.value,
                                mapperEnabled = BuildFlags.MAPPER_ENABLED,
                                onShowPanel = { handler.post { showPanel() } },
                                onMapControls = { handler.post { enterMapperEdit() } },
                                onToggleLock = {
                                    setGestureLock(!isLockedState.value)
                                    scheduleIdle()
                                },
                                onToggleFps = {
                                    appSettings.showFps = !showFpsState.value
                                    scheduleIdle()
                                },
                                onToggleRecording = {
                                    handler.post {
                                        collapseVerticalPill()
                                        setPillExpanded(false)
                                        platform.toggle(AxPlatformClient.FEATURE_SCREEN_RECORD)
                                        scheduleIdle()
                                    }
                                },
                                pillExpanded = expanded,
                                barTopPx = barTopState.intValue,
                                onExpanded = { handler.post { setPillExpanded(true) } },
                                onCollapsed = {
                                    handler.post {
                                        if (pillExpanded) {
                                            setPillExpanded(false)
                                            scheduleIdle()
                                        }
                                    }
                                },
                                collapseRequestKey = collapseRequestState.intValue,
                                onDragStart = {
                                    val loc = IntArray(2)
                                    gameBarView.getLocationOnScreen(loc)
                                    gameBarLayoutParam.gravity = Gravity.TOP or Gravity.LEFT
                                    gameBarLayoutParam.x = loc[0]
                                    gameBarLayoutParam.y = loc[1]
                                    runCatching { wm.updateViewLayout(gameBarView, gameBarLayoutParam) }
                                    Pair(loc[0], loc[1])
                                },
                                onDragUpdate = { x, y ->
                                    gameBarLayoutParam.x = x
                                    gameBarLayoutParam.y = y
                                    runCatching { wm.updateViewLayout(gameBarView, gameBarLayoutParam) }
                                },
                                onDragEnd = { x, y ->
                                    circleOnLeft = x < halfWidth
                                    dockedOnLeftState.value = circleOnLeft
                                    appSettings.x = if (circleOnLeft) -1 else 1
                                    appSettings.y = y
                                    dockGameBar()
                                    runCatching { wm.updateViewLayout(gameBarView, gameBarLayoutParam) }
                                    scheduleIdle()
                                },
                            )
                        }
                        }
                    }
                }
            }
            addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                v.setSystemGestureExclusionRects(
                    listOf(Rect(0, 0, v.width, v.height))
                )
            }
        }

        updateScreenMetrics()
        danmakuService.init()
    }

    fun onGameStart(packageName: String) {
        shouldClose = false
        selectedCpu = null
        quickStartCache = null
        updateFpsPreference()
        collapseVerticalPill()
        setPillExpanded(false)
        if (BuildFlags.MAPPER_ENABLED) {
            mapperController.onGameStart(packageName)
        }
        platform.addListener(recordingListener)
        updateRecordingState(platform.getState(AxPlatformClient.FEATURE_SCREEN_RECORD))
        handler.post {
            if (!::gameBarView.isInitialized) return@post
            runCatching {
                dockGameBar()
                wm.addView(gameBarView, gameBarLayoutParam)
                gameBarView.visibility = View.INVISIBLE
                gameBarView.alpha = 0f
                handler.postDelayed(firstPaint, 500)
            }
        }
    }

    fun onGameLeave() {
        mapperController.onGameLeave()
        if (appSettings.stopRecordingOnExit) stopScreenRecord()
        platform.removeListener(recordingListener)
        shouldClose = true
        setGestureLock(false)
        handler.removeCallbacksAndMessages(null)
        forceRemovePanel()
        runCatching { wm.removeViewImmediate(gameBarView) }
    }

    private fun stopScreenRecord() {
        val feature = AxPlatformClient.FEATURE_SCREEN_RECORD
        when {
            platform.isFeatureStarting(feature) -> platform.toggle(feature)
            platform.isFeatureActive(feature) -> platform.setEnabled(feature, false)
        }
    }

    fun setGestureLock(value: Boolean) {
        isLockedState.value = value
        Settings.Secure.putIntForUser(
            context.contentResolver,
            "ax_gaming_gesture_lock",
            if (value) 1 else 0,
            UserHandle.USER_CURRENT
        )
    }

    fun onConfigurationChanged(newConfig: Configuration) {
        mapperController.onConfigurationChanged(newConfig)
        updateScreenMetrics()
        when {
            pillExpanded -> barTopState.intValue = barTopState.intValue.coerceIn(safeArea, safeHeight)
            panelShowing || gameBarView.visibility == View.VISIBLE -> {
                dockGameBar()
                runCatching { wm.updateViewLayout(gameBarView, gameBarLayoutParam) }
            }
            else -> {
                handler.removeCallbacks(firstPaint)
                handler.postDelayed(firstPaint, 100)
            }
        }
        danmakuService.updateConfiguration(newConfig)
    }

    private fun showPanel() {
        if (panelShowing || shouldClose) return
        collapseVerticalPill()
        setPillExpanded(false)
        panelShowing = true
        panelDismissing.value = false
        handler.removeCallbacks(idleRunnable)
        isIdleState.value = false

        tileRepository.refreshPlatformStates()
        brightnessInteractor.start()
        performance.panelVisible = true

        val pv = createPanelView()
        panelView = pv

        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY)
            Process.setThreadGroupAndCpuset(Process.myTid(), Process.THREAD_GROUP_SYSTEM)
            Process.setProcessGroup(Process.myPid(), Process.THREAD_GROUP_SYSTEM)
            wm.addView(pv, panelLayoutParam)
            gameBarView.visibility = View.GONE
        } catch (_: Exception) {
            removePanelAndRestoreCircle()
        }
    }

    private fun requestDismissPanel() {
        panelDismissing.value = true
    }

    private fun removePanelAndRestoreCircle(animateGameBar: Boolean = false) {
        if (!panelShowing) return
        panelShowing = false

        brightnessInteractor.dispose()
        performance.panelVisible = false

        panelView?.let { pv ->
            runCatching { wm.removeViewImmediate(pv) }
            panelView = null
        }
        runCatching {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            Process.setThreadGroupAndCpuset(Process.myTid(), Process.THREAD_GROUP_BACKGROUND)
            Process.setProcessGroup(Process.myPid(), Process.THREAD_GROUP_BACKGROUND)
        }

        if (!shouldClose) {
            if (animateGameBar) {
                gameBarView.animate().cancel()
                gameBarView.alpha = 0f
            }
            gameBarView.visibility = View.VISIBLE
            if (animateGameBar) gameBarView.animate().alpha(1f).setDuration(150).start()
            scheduleIdle()
        }
    }

    private fun forceRemovePanel() {
        if (!panelShowing) return
        panelDismissing.value = true
        removePanelAndRestoreCircle()
    }

    private fun createPanelView(): ComposeView {
        val view = ComposeView(context)
        return view.apply {
            repeatWhenAttached {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                    setContent {
                        MaterialExpressiveTheme(
                            colorScheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context)
                                else dynamicLightColorScheme(context),
                            motionScheme = MotionScheme.expressive(),
                        ) {
                            PanelContent {
                                if (panelView === view) {
                                    removePanelAndRestoreCircle(animateGameBar = true)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun PanelContent(onDismissed: () -> Unit) {
        val apps = remember { getQuickStartApps(context) }
        val dismissing by panelDismissing
        var screen by remember { mutableStateOf(PanelScreen.Dashboard) }
        val visibility = remember { MutableTransitionState(false) }
        visibility.targetState = !dismissing
        val transition = rememberTransition(visibility, label = "panel")
        val slideSign = if (circleOnLeft) -1f else 1f

        val panelMotion by transition.animateFloat(
            transitionSpec = {
                if (targetState) tween(350) else tween(PANEL_EXIT_DURATION_MS)
            },
            label = "motion",
        ) { if (it) 1f else 0f }
        val panelAlpha by transition.animateFloat(
            transitionSpec = {
                if (targetState) tween(280) else tween(PANEL_EXIT_DURATION_MS)
            },
            label = "alpha",
        ) { if (it) 1f else 0f }

        val exitFinished = dismissing && visibility.isIdle
        LaunchedEffect(exitFinished) {
            if (exitFinished) {
                withFrameNanos { }
                onDismissed()
            }
        }

        val railAtStart = circleOnLeft == (LocalLayoutDirection.current == LayoutDirection.Ltr)
        val alignment = if (railAtStart) Alignment.CenterStart else Alignment.CenterEnd
        Box(Modifier.fillMaxSize()) {
            Spacer(
                Modifier.matchParentSize().pointerInput(dismissing) {
                    detectTapGestures { if (!dismissing) requestDismissPanel() }
                }
            )
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(8.dp),
                contentAlignment = alignment,
            ) {
                val panelMaxHeight = maxHeight
                val showAppRail = apps.isNotEmpty() && maxWidth >= COMPACT_PANEL_WIDTH + APP_RAIL_SPACE
                val widthAvailable = maxWidth - (if (showAppRail) APP_RAIL_SPACE else 0.dp)
                val targetWidth = if (screen.isPerformanceDetail) DETAIL_PANEL_WIDTH else COMPACT_PANEL_WIDTH
                val animatedWidth by animateDpAsState(
                    targetValue = widthAvailable.coerceAtMost(targetWidth),
                    animationSpec = tween(PANEL_CONTENT_MOTION_MS),
                    label = "panel width",
                )
                val panelWidth = animatedWidth.coerceAtMost(widthAvailable)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .graphicsLayer {
                            val progress = panelMotion
                            translationX = size.width * slideSign * (1f - progress)
                            alpha = panelAlpha
                            scaleX = 0.88f + 0.12f * progress
                            scaleY = scaleX
                            transformOrigin = TransformOrigin(if (circleOnLeft) 0f else 1f, 0.5f)
                        }
                        .pointerInput(Unit) {}
                ) {
                    if (railAtStart && showAppRail) QuickStartAppSidebar(apps, panelMaxHeight, ::requestDismissPanel)
                    GamePanelCard(
                        panelWidth = panelWidth,
                        screen = screen,
                        onScreenChange = { if (!dismissing) screen = it },
                        quickStartApps = if (showAppRail) emptyList() else apps,
                        onDismiss = ::requestDismissPanel,
                        appSettings = appSettings,
                        musicController = musicController,
                        interactor = brightnessInteractor,
                        fpsInteractor = fpsInteractor,
                        performance = performance,
                        selectedCpu = selectedCpu,
                        onCpuSelected = { selectedCpu = it },
                        gameModeUtils = gameModeUtils,
                        systemSettings = settings,
                        tileRepository = tileRepository,
                        maxHeight = panelMaxHeight,
                    )
                    if (!railAtStart && showAppRail) QuickStartAppSidebar(apps, panelMaxHeight, ::requestDismissPanel)
                }
            }
        }
    }

    private fun setPillExpanded(expanded: Boolean) {
        if (pillExpanded == expanded) return
        pillExpanded = expanded
        pillExpandedState.value = expanded
        if (expanded) {
            barTopState.intValue = gameBarLayoutParam.y
            gameBarLayoutParam.y = 0
            gameBarLayoutParam.width = WindowManager.LayoutParams.MATCH_PARENT
            gameBarLayoutParam.height = WindowManager.LayoutParams.MATCH_PARENT
            gameBarLayoutParam.flags = gameBarLayoutParam.flags and
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL.inv()
        } else {
            gameBarLayoutParam.y = barTopState.intValue
            gameBarLayoutParam.width = WindowManager.LayoutParams.WRAP_CONTENT
            gameBarLayoutParam.height = WindowManager.LayoutParams.WRAP_CONTENT
            gameBarLayoutParam.flags = gameBarLayoutParam.flags or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            dockGameBar()
        }
        runCatching { wm.updateViewLayout(gameBarView, gameBarLayoutParam) }
    }

    private fun collapseVerticalPill() {
        if (!pillExpanded) return
        collapseRequestState.intValue = collapseRequestState.intValue + 1
    }

    fun updateFpsPreference() {
        showFpsState.value = appSettings.showFps
    }

    private fun updateScreenMetrics() {
        val bounds = wm.maximumWindowMetrics.bounds
        halfWidth = bounds.width() / 2
        safeArea = context.statusbarHeight + (4 * context.resources.displayMetrics.density).toInt()
        safeHeight = bounds.height() - safeArea
    }

    private fun initActions() {
        if (shouldClose) return
        gameBarView.visibility = View.VISIBLE
        gameBarView.animate().alpha(1f).setDuration(300).start()
        circleOnLeft = appSettings.x < 0
        dockedOnLeftState.value = circleOnLeft
        gameBarLayoutParam.y = appSettings.y
        dockGameBar()
        runCatching { wm.updateViewLayout(gameBarView, gameBarLayoutParam) }
        setGestureLock(appSettings.lockGesture)
        scheduleIdle()
    }

    private fun dockGameBar() {
        gameBarLayoutParam.gravity = Gravity.TOP or (if (circleOnLeft) Gravity.LEFT else Gravity.RIGHT)
        gameBarLayoutParam.x = 0
        gameBarLayoutParam.y = gameBarLayoutParam.y.coerceIn(safeArea, safeHeight)
    }

    private val idleRunnable = Runnable {
        isIdleState.value = true
    }

    private fun enterMapperEdit() {
        forceRemovePanel()
        gameBarView.animate().alpha(0f).setDuration(150).withEndAction {
            gameBarView.visibility = View.GONE
        }.start()
        mapperController.onEditStarted = null
        mapperController.onEditFinished = {
            handler.post {
                gameBarView.visibility = View.VISIBLE
                gameBarView.animate().alpha(1f).setDuration(200).start()
                scheduleIdle()
            }
        }
        mapperController.enterEditMode()
    }

    private fun scheduleIdle() {
        handler.removeCallbacks(idleRunnable)
        isIdleState.value = false
        handler.postDelayed(idleRunnable, IDLE_TIMEOUT_MS)
    }

    private var quickStartCache: Pair<String, List<AppInfo>>? = null

    private fun getQuickStartApps(context: Context): List<AppInfo> {
        val setting = appSettings.quickStartApps
        quickStartCache?.let { (key, apps) -> if (key == setting) return apps }
        val appList = mutableListOf<AppInfo>()
        val packageManager = context.packageManager
        if (setting.isNotEmpty()) {
            val packages = setting.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            for (pkg in packages) {
                try {
                    val appInfo = packageManager.getApplicationInfo(pkg, 0)
                    val appName = packageManager.getApplicationLabel(appInfo).toString()
                    val icon = packageManager.getApplicationIcon(appInfo)
                    appList.add(AppInfo(name = appName, icon = icon, packageName = pkg))
                } catch (_: Exception) {}
            }
        }
        quickStartCache = setting to appList
        return appList
    }

    private fun createGameBarLayoutParam() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    ).apply {
        width = WindowManager.LayoutParams.WRAP_CONTENT
        height = WindowManager.LayoutParams.WRAP_CONTENT
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        preferMinimalPostProcessing = true
        gravity = Gravity.TOP or Gravity.RIGHT
    }

    private fun createPanelLayoutParam() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    ).apply {
        width = WindowManager.LayoutParams.MATCH_PARENT
        height = WindowManager.LayoutParams.MATCH_PARENT
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        preferMinimalPostProcessing = true
    }

    companion object {
        private val COMPACT_PANEL_WIDTH = 348.dp
        private val DETAIL_PANEL_WIDTH = 424.dp
        private val APP_RAIL_SPACE = 62.dp
        private const val IDLE_TIMEOUT_MS = 3000L
        private const val PANEL_EXIT_DURATION_MS = 250
    }
}
