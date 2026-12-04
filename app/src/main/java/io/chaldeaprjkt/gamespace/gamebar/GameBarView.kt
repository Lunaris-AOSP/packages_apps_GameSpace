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

import kotlin.math.abs
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.android.compose.animation.scene.SceneTransitionLayout
import com.android.compose.animation.scene.SwipeDetector
import com.android.compose.animation.scene.content.state.TransitionState
import com.android.compose.animation.scene.rememberMutableSceneTransitionLayoutState
import io.chaldeaprjkt.gamespace.R
import kotlinx.coroutines.flow.first

private const val PILL_WIDTH_DP = 56
private const val PILL_BUTTON_SIZE_DP = 48
private const val NOTCH_WIDTH_DP = 14
private const val NOTCH_HEIGHT_DP = 36
private const val NOTCH_CHEVRON_SIZE_DP = 10
private const val NOTCH_TOUCH_WIDTH_DP = 28
private const val DRAG_THRESHOLD_DP = 12

@Composable
fun GameBarView(
    apps: List<AppInfo>,
    showFps: Boolean,
    fpsText: String,
    isLocked: Boolean,
    isRecording: Boolean,
    isRecordingStarting: Boolean,
    isIdle: Boolean,
    idleAlpha: Float,
    dockedOnLeft: Boolean,
    mapperEnabled: Boolean,
    onShowPanel: () -> Unit,
    onToggleLock: () -> Unit,
    onMapControls: () -> Unit,
    pillExpanded: Boolean,
    barTopPx: Int,
    onToggleFps: () -> Unit,
    onToggleRecording: () -> Unit,
    onExpanded: () -> Unit,
    onCollapsed: () -> Unit,
    collapseRequestKey: Int,
    onDragStart: () -> Pair<Int, Int>,
    onDragUpdate: (Int, Int) -> Unit,
    onDragEnd: (Int, Int) -> Unit,
) {
    val state = rememberMutableSceneTransitionLayoutState(
        initialScene = GameBarScenes.Pill,
        transitions = GameBarTransitions,
    )
    val scope = rememberCoroutineScope()
    val noSwipe = remember {
        object : SwipeDetector {
            override fun detectSwipe(change: PointerInputChange) = false
        }
    }

    val animatedPillAlpha by animateFloatAsState(
        targetValue = if (isIdle) idleAlpha else 1f,
        label = "pillAlpha",
    )

    LaunchedEffect(collapseRequestKey) {
        if (collapseRequestKey > 0) {
            state.snapTo(GameBarScenes.Pill)
        }
    }

    LaunchedEffect(pillExpanded) {
        if (pillExpanded) {
            snapshotFlow { state.transitionState }.first {
                it is TransitionState.Idle && it.currentScene == GameBarScenes.Pill
            }
            onCollapsed()
        }
    }

    var startWindowX by remember { mutableIntStateOf(0) }
    var startWindowY by remember { mutableIntStateOf(0) }
    var accDragX by remember { mutableFloatStateOf(0f) }
    var accDragY by remember { mutableFloatStateOf(0f) }
    var repositioning by remember { mutableStateOf(false) }

    val pointerModifier = Modifier
        .pointerInput(dockedOnLeft) {
            val dragThresholdPx = DRAG_THRESHOLD_DP.dp.toPx()
            detectDragGestures(
                onDragStart = { _ ->
                    val pos = onDragStart()
                    startWindowX = pos.first
                    startWindowY = pos.second
                    accDragX = 0f
                    accDragY = 0f
                    repositioning = false
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    accDragX += dragAmount.x
                    accDragY += dragAmount.y
                    if (!repositioning &&
                        (abs(accDragY) > dragThresholdPx || abs(accDragX) > dragThresholdPx)
                    ) {
                        repositioning = true
                    }
                    if (repositioning) {
                        onDragUpdate(
                            startWindowX + accDragX.toInt(),
                            startWindowY + accDragY.toInt(),
                        )
                    }
                },
                onDragEnd = {
                    if (repositioning) {
                        onDragEnd(
                            startWindowX + accDragX.toInt(),
                            startWindowY + accDragY.toInt(),
                        )
                    } else {
                        onDragEnd(startWindowX, startWindowY)
                    }
                },
                onDragCancel = {
                    onDragEnd(startWindowX, startWindowY)
                },
            )
        }

    val sceneContent = @Composable {
        SceneTransitionLayout(
            state = state,
            swipeDetector = noSwipe,
        ) {
            scene(GameBarScenes.Pill) {
                PillTab(
                    dockedOnLeft = dockedOnLeft,
                    showFps = showFps,
                    fpsText = fpsText,
                    idleAlpha = animatedPillAlpha,
                    pointerModifier = if (pillExpanded) Modifier else pointerModifier,
                    onTap = {
                        if (!pillExpanded) {
                            state.setTargetScene(GameBarScenes.VerticalPill, scope)
                            onExpanded()
                        }
                    },
                    modifier = Modifier.element(GameBarElements.PillContent),
                )
            }
            scene(GameBarScenes.VerticalPill) {
                VerticalPill(
                    apps = apps,
                    onAppLaunched = {
                        state.setTargetScene(GameBarScenes.Pill, scope)
                    },
                    isLocked = isLocked,
                    isRecording = isRecording,
                    isRecordingStarting = isRecordingStarting,
                    mapperEnabled = mapperEnabled,
                    dockedOnLeft = dockedOnLeft,
                    showFps = showFps,
                    onToggleFps = onToggleFps,
                    onToggleRecording = onToggleRecording,
                    onShowPanel = onShowPanel,
                    onToggleLock = onToggleLock,
                    onMapControls = onMapControls,
                    modifier = Modifier.element(GameBarElements.VerticalPillContent),
                )
            }
        }
    }

    val safeInsets = WindowInsets.safeDrawing
    Layout(
        modifier = if (pillExpanded) Modifier.fillMaxSize() else Modifier,
        content = {
            sceneContent()
            if (pillExpanded) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            state.setTargetScene(GameBarScenes.Pill, scope)
                        },
                )
            }
        },
    ) { measurables, constraints ->
        if (!pillExpanded) {
            val pill = measurables[0].measure(constraints)
            layout(pill.width, pill.height) { pill.place(0, 0) }
        } else {
            val leftInset = safeInsets.getLeft(this, layoutDirection)
            val rightInset = safeInsets.getRight(this, layoutDirection)
            val topInset = safeInsets.getTop(this)
            val bottomInset = safeInsets.getBottom(this)
            val width = (constraints.maxWidth - leftInset - rightInset).coerceAtLeast(0)
            val height = (constraints.maxHeight - topInset - bottomInset).coerceAtLeast(0)
            val pill = measurables[0].measure(Constraints(maxWidth = width, maxHeight = height))
            val dismiss = measurables[1].measure(constraints)
            val pillTop = barTopPx.coerceIn(topInset, topInset + (height - pill.height).coerceAtLeast(0))
            val pillLeft = if (dockedOnLeft) leftInset else constraints.maxWidth - rightInset - pill.width
            layout(constraints.maxWidth, constraints.maxHeight) {
                dismiss.place(0, 0)
                pill.place(pillLeft, pillTop, zIndex = 1f)
            }
        }
    }
}

private const val FPS_CIRCLE_SIZE_DP = 28

@Composable
private fun PillTab(
    dockedOnLeft: Boolean,
    showFps: Boolean,
    fpsText: String,
    idleAlpha: Float,
    pointerModifier: Modifier,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (showFps) {
        Box(
            modifier = modifier
                .size(FPS_CIRCLE_SIZE_DP.dp)
                .alpha(idleAlpha)
                .then(pointerModifier)
                .pointerInput(onTap) { detectTapGestures(onTap = { onTap() }) }
                .border(0.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f), CircleShape)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = fpsText,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    } else {
        val dockedAtStart = dockedOnLeft == (LocalLayoutDirection.current == LayoutDirection.Ltr)
        val notchShape = if (dockedAtStart) {
            RoundedCornerShape(topEndPercent = 100, bottomEndPercent = 100)
        } else {
            RoundedCornerShape(topStartPercent = 100, bottomStartPercent = 100)
        }
        Box(
            modifier = modifier
                .width(NOTCH_TOUCH_WIDTH_DP.dp)
                .height(NOTCH_HEIGHT_DP.dp)
                .then(pointerModifier)
                .pointerInput(onTap) { detectTapGestures(onTap = { onTap() }) },
            contentAlignment = if (dockedAtStart) Alignment.CenterStart else Alignment.CenterEnd,
        ) {
            Box(
                modifier = Modifier
                    .width(NOTCH_WIDTH_DP.dp)
                    .height(NOTCH_HEIGHT_DP.dp)
                    .alpha(idleAlpha)
                    .border(0.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f), notchShape)
                    .clip(notchShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(
                        if (dockedOnLeft) R.drawable.ic_arrow_left
                        else R.drawable.ic_arrow_right
                    ),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    modifier = Modifier.size(NOTCH_CHEVRON_SIZE_DP.dp),
                )
            }
        }
    }
}

@Composable
private fun VerticalPill(
    apps: List<AppInfo>,
    onAppLaunched: () -> Unit,
    isLocked: Boolean,
    isRecording: Boolean,
    isRecordingStarting: Boolean,
    mapperEnabled: Boolean,
    dockedOnLeft: Boolean,
    showFps: Boolean,
    onToggleFps: () -> Unit,
    onToggleRecording: () -> Unit,
    onShowPanel: () -> Unit,
    onToggleLock: () -> Unit,
    onMapControls: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dockedAtStart = dockedOnLeft == (LocalLayoutDirection.current == LayoutDirection.Ltr)
    val pillShape = RoundedCornerShape((PILL_WIDTH_DP / 2).dp)
    Column(
        modifier = modifier
            .padding(
                start = if (dockedAtStart) 12.dp else 0.dp,
                end = if (dockedAtStart) 0.dp else 12.dp,
            )
            .width(PILL_WIDTH_DP.dp)
            .clip(pillShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconButton(
            onClick = onToggleFps,
            modifier = Modifier.size(PILL_BUTTON_SIZE_DP.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_fps),
                contentDescription = stringResource(R.string.tile_fps_info),
                tint = if (showFps) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(
            onClick = onShowPanel,
            modifier = Modifier.size(PILL_BUTTON_SIZE_DP.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
        ) {
            Icon(
                painter = painterResource(R.drawable.materialsymbols_ic_dashboard_rounded_filled),
                contentDescription = stringResource(R.string.settings_title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(
            onClick = onToggleRecording,
            modifier = Modifier.size(PILL_BUTTON_SIZE_DP.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
        ) {
            Icon(
                painter = painterResource(
                    if (isRecording || isRecordingStarting) R.drawable.ic_action_stop_recording
                    else R.drawable.ic_action_record
                ),
                contentDescription = stringResource(
                    when {
                        isRecordingStarting -> R.string.cd_cancel_recording
                        isRecording -> R.string.cd_stop_recording
                        else -> R.string.cd_start_recording
                    }
                ),
                tint = if (isRecording || isRecordingStarting) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(
            onClick = onToggleLock,
            modifier = Modifier.size(PILL_BUTTON_SIZE_DP.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
        ) {
            Icon(
                painter = painterResource(
                    if (isLocked) R.drawable.materialsymbols_ic_lock_rounded_filled
                    else R.drawable.materialsymbols_ic_lock_open_rounded_filled
                ),
                contentDescription = stringResource(R.string.lock_gesture_title),
                tint = if (isLocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        if (mapperEnabled) {
            IconButton(
                onClick = onMapControls,
                modifier = Modifier.size(PILL_BUTTON_SIZE_DP.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
            ) {
                Icon(
                    painter = painterResource(R.drawable.materialsymbols_ic_sports_esports_rounded_filled),
                    contentDescription = stringResource(R.string.mapper_map_controls),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        apps.forEach { app -> QuickStartAppIcon(app, onAppLaunched) }
    }
}
