/*
 * Copyright (C) 2025 AxionOS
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
@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalAnimationApi::class, ExperimentalFoundationApi::class)

package io.chaldeaprjkt.gamespace.gamebar

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.Point
import android.graphics.Rect
import android.graphics.drawable.*
import android.net.Uri
import android.os.UserHandle
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import android.widget.Toast
import com.android.settingslib.display.BrightnessUtils.*
import androidx.collection.LruCache
import androidx.core.graphics.drawable.*
import androidx.compose.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.EnergySavingsLeaf
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.painter.*
import androidx.compose.ui.hapticfeedback.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.*
import io.chaldeaprjkt.gamespace.R
import io.chaldeaprjkt.gamespace.data.AppSettings
import io.chaldeaprjkt.gamespace.data.SystemSettings
import io.chaldeaprjkt.gamespace.gamebar.brightness.*
import io.chaldeaprjkt.gamespace.gamebar.fps.*
import io.chaldeaprjkt.gamespace.gamebar.tiles.*
import io.chaldeaprjkt.gamespace.settings.SettingsActivity
import io.chaldeaprjkt.gamespace.utils.GameModeUtils
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.*
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

private val TAG = "GamePanelCard"

@Composable
internal fun GamePanelCard(
    appSettings: AppSettings,
    musicController: MusicController,
    interactor: BrightnessInteractor,
    fpsInteractor: FpsInteractor,
    performance: SessionPerformanceMonitor,
    selectedCpu: Int?,
    onCpuSelected: (Int) -> Unit,
    panelWidth: Dp,
    screen: PanelScreen,
    onScreenChange: (PanelScreen) -> Unit,
    quickStartApps: List<AppInfo>,
    onDismiss: () -> Unit,
    gameModeUtils: GameModeUtils,
    systemSettings: SystemSettings,
    tileRepository: TileRepository,
    maxHeight: Dp = Dp.Unspecified,
) {

    val context = LocalContext.current
    val packageName = gameModeUtils.activeGame?.packageName
    val gameLabel = remember(packageName) {
        packageName?.let { pkg ->
            runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            }.getOrNull()
        }
    }
    val gameIcon = remember(packageName) {
        packageName?.let { pkg ->
            runCatching {
                context.packageManager.getApplicationIcon(pkg)
            }.getOrNull()
        }
    }
    val selectedMode = fromSystemGameMode(gameModeUtils.activeGame?.mode ?: GameManager.GAME_MODE_STANDARD)

    val time = rememberCurrentTime()

    Card(
        modifier = Modifier
            .width(panelWidth)
            .wrapContentHeight(),
        shape = PanelStyle.PanelShape,
        elevation = CardDefaults.cardElevation(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        GamePanelContent(
            appSettings = appSettings,
            musicController = musicController,
            tileColumns = ((panelWidth - 56.dp) / (66.dp * LocalDensity.current.fontScale)).toInt().coerceIn(1, 4),
            quickStartApps = quickStartApps,
            title = gameLabel ?: stringResource(R.string.settings_title),
            gameIcon = gameIcon,
            onDismiss = onDismiss,
            selectedMode = selectedMode,
            onModeChange = { mode ->
                gameModeUtils.setActiveGameMode(systemSettings, mode.toSystemGameMode())
            },
            interactor = interactor,
            fpsInteractor = fpsInteractor,
            performance = performance,
            selectedCpu = selectedCpu,
            onCpuSelected = onCpuSelected,
            screen = screen,
            onScreenChange = onScreenChange,
            time = time,
            tileRepository = tileRepository,
            maxHeight = maxHeight,
        )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun GamePanelContent(
    appSettings: AppSettings,
    musicController: MusicController,
    tileColumns: Int,
    quickStartApps: List<AppInfo>,
    title: String,
    gameIcon: Drawable? = null,
    onDismiss: () -> Unit,
    selectedMode: GameMode,
    onModeChange: (GameMode) -> Unit,
    interactor: BrightnessInteractor,
    fpsInteractor: FpsInteractor,
    performance: SessionPerformanceMonitor,
    selectedCpu: Int?,
    onCpuSelected: (Int) -> Unit,
    screen: PanelScreen,
    onScreenChange: (PanelScreen) -> Unit,
    time: String,
    tileRepository: TileRepository,
    maxHeight: Dp = Dp.Unspecified,
) {
    var controls by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    val forward = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1

    val resolvedMaxHeight = if (maxHeight != Dp.Unspecified) maxHeight else {
        (LocalConfiguration.current.screenHeightDp - 64).dp
    }

    AnimatedContent(
        targetState = screen,
        transitionSpec = {
            val direction = if (targetState == PanelScreen.Dashboard) -forward else forward
            (fadeIn(tween(170, delayMillis = 35)) + slideInHorizontally(tween(PANEL_CONTENT_MOTION_MS)) { direction * it / 10 })
                .togetherWith(fadeOut(tween(110)) + slideOutHorizontally(tween(170)) { -direction * it / 12 })
                .using(SizeTransform(clip = true, sizeAnimationSpec = { _, _ -> tween(PANEL_CONTENT_MOTION_MS) }))
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = resolvedMaxHeight),
        label = "panel screen",
    ) { destination ->
        val navigate: (PanelScreen) -> Unit = { if (destination == screen) onScreenChange(it) }
        if (destination == PanelScreen.Edit) {
            TileEditPanel(
                tileRepository = tileRepository,
                columns = tileColumns,
                maxHeight = resolvedMaxHeight,
                onClose = { navigate(PanelScreen.Dashboard) }
            )
            return@AnimatedContent
        }
        if (destination.isPerformanceDetail) {
            PerformanceDetails(
                destination, performance, fpsInteractor, selectedCpu, onCpuSelected,
                onBack = { navigate(PanelScreen.Dashboard) },
                onClose = onDismiss,
            )
            return@AnimatedContent
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(PanelStyle.Padding),
            verticalArrangement = Arrangement.spacedBy(PanelStyle.SectionGap),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (gameIcon != null) {
                    Image(
                        painter = rememberDrawablePainter(gameIcon),
                        contentDescription = title,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp)),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(time, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(title, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PanelIconButton(onClick = { navigate(PanelScreen.Edit) }) {
                        Icon(
                            painterResource(R.drawable.materialsymbols_ic_edit_rounded_filled),
                            stringResource(R.string.cd_edit_tiles),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    PanelIconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Rounded.Close,
                            stringResource(R.string.cd_dismiss),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            PanelStatus(performance, appSettings.heatWarningTemp.takeIf { appSettings.heatWarning }) { navigate(PanelScreen.Battery) }
            if (quickStartApps.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .horizontalScroll(rememberScrollState())
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    quickStartApps.forEach { app -> key(app.packageName) { QuickStartAppIcon(app, onDismiss) } }
                }
            }
            val sections = listOf(
                R.string.panel_live to Icons.Rounded.Speed,
                R.string.panel_controls to Icons.Rounded.Tune,
            )
            ConnectedChoiceRow(
                count = sections.size,
                selected = if (controls) 1 else 0,
                onSelect = { controls = it == 1 },
                checkedContainerColor = MaterialTheme.colorScheme.secondary,
                checkedContentColor = MaterialTheme.colorScheme.onSecondary,
            ) { index ->
                val (label, icon) = sections[index]
                Icon(icon, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            AnimatedContent(targetState = controls, label = "dashboard section") { showControls ->
                Column(verticalArrangement = Arrangement.spacedBy(PanelStyle.SectionGap)) {
                    if (showControls) {
                        GameModeSelector(selectedMode, onModeChange)
                        PanelContent(interactor, tileRepository, tileColumns)
                        val crosshair = tileRepository.allAvailableTiles.find { it.id == "crosshair" }
                        AnimatedVisibility(
                            visible = crosshair?.observeEnabled()?.value ?: appSettings.crosshairEnabled,
                        ) {
                            CrosshairSettingsCard(appSettings)
                        }
                    } else {
                        LiveStats(
                            performance, fpsInteractor, tileRepository.isFpsGraphVisible.value,
                            selectedCpu, onCpuSelected,
                            boost = tileRepository.tiles.firstOrNull { it.id == "boost_memory" },
                            onDetails = navigate,
                        )
                    }
                }
            }
            if (tileRepository.isMusicPlayerVisible.value) MusicPlayerCard(musicController)
        }
    }
}

@Composable
fun PanelContent(
    interactor: BrightnessInteractor,
    tileRepository: TileRepository,
    columns: Int,
    modifier: Modifier = Modifier
) {
    val tiles = tileRepository.tiles
    val tilesPerPage = columns * 2
    val pages by remember(tiles, tilesPerPage) {
        derivedStateOf { tiles.filterNot { it.id == "boost_memory" }.chunked(tilesPerPage) }
    }
    val pagerState = rememberPagerState { pages.size }
    val tileHeight = with(LocalDensity.current) { (32.sp.toDp() + 40.dp).coerceAtLeast(76.dp) }
    val pageRows = pages.maxOfOrNull { (it.size + columns - 1) / columns } ?: 0

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(PanelStyle.SectionGap)
    ) {
        if (tileRepository.isBrightnessVisible.value) BrightnessSlider(interactor)

        if (pageRows > 0) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth(),
                pageSpacing = PanelStyle.SectionGap,
                key = { pageIndex -> "page_$pageIndex" }
            ) { pageIndex ->
                val pageTiles = pages.getOrNull(pageIndex).orEmpty()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(tileHeight * pageRows + PanelStyle.TileGap * (pageRows - 1)),
                    verticalArrangement = Arrangement.spacedBy(PanelStyle.TileGap, Alignment.Top)
                ) {
                    pageTiles.chunked(columns).forEach { rowTiles ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(PanelStyle.TileGap)
                        ) {
                            rowTiles.forEach { tile ->
                                key(tile.id) {
                                    TileButton(
                                        tile = tile,
                                        modifier = Modifier.weight(1f).height(tileHeight)
                                    )
                                }
                            }
                            repeat(columns - rowTiles.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        if (pages.size > 1) {
            Row(
                modifier = Modifier.align(Alignment.CenterHorizontally),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                repeat(pages.size) { index -> PageDot(selected = index == pagerState.currentPage) }
            }
        }
    }
}

@Composable
private fun PageDot(selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val width by animateDpAsState(
        if (selected) 18.dp else 6.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "page dot width",
    )
    val color by animateColorAsState(
        if (selected) colors.primary else colors.outlineVariant,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "page dot color",
    )
    Box(
        Modifier
            .height(6.dp)
            .width(width.coerceAtLeast(6.dp))
            .background(color, CircleShape)
    )
}

@Composable
fun TileEditPanel(
    tileRepository: TileRepository,
    columns: Int,
    maxHeight: Dp,
    onClose: () -> Unit
) {
    val allTiles = remember { tileRepository.allAvailableTiles }
    val dragDropState = remember { TileDragDropState(tileRepository.tiles) }

    val availableList = remember {
        val activeIds = tileRepository.tiles.map { it.id }.toSet()
        allTiles.filter { it.id !in activeIds }
            .map { DragTileData(it.id, it.label, it.icon) }
            .toMutableStateList()
    }

    var activeGridOffset by remember { mutableStateOf(Offset.Zero) }
    val tileHeight = with(LocalDensity.current) { (16.sp.toDp() + 52.dp).coerceAtLeast(80.dp) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .padding(top = 8.dp, start = 12.dp, end = 12.dp, bottom = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PanelIconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                stringResource(R.string.cd_edit_tiles),
                Modifier.weight(1f).padding(horizontal = 12.dp),
                style = MaterialTheme.typography.titleLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Button(
                onClick = {
                    tileRepository.updateTileSelection(dragDropState.tileIds())
                    onClose()
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.save))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {

        Spacer(modifier = Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest, PanelStyle.CardShape)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(stringResource(R.string.panel_options), style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))

            SettingToggleRow(
                title = stringResource(R.string.brightness_slider),
                checked = tileRepository.isBrightnessVisible.value,
                onCheckedChange = { tileRepository.setBrightnessEnabled(it) }
            )

            SettingToggleRow(
                title = stringResource(R.string.panel_fps_details),
                checked = tileRepository.isFpsGraphVisible.value,
                onCheckedChange = { tileRepository.setFpsGraphEnabled(it) }
            )

            SettingToggleRow(
                title = stringResource(R.string.music_player_enabled_title),
                checked = tileRepository.isMusicPlayerVisible.value,
                onCheckedChange = { tileRepository.setMusicPlayerEnabled(it) }
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            stringResource(R.string.selected_tiles),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    activeGridOffset = coords.positionInRoot()
                }
                .dragAndDropActiveGrid(
                    contentOffset = { activeGridOffset },
                    dragDropState = dragDropState,
                ) { ids ->
                    availableList.removeAll { it.id in ids }
                    tileRepository.updateTileSelection(ids)
                },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val tiles = dragDropState.tiles
            val rows = tiles.chunked(columns)
            rows.forEachIndexed { rowIndex, rowTiles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowTiles.forEachIndexed { colIndex, tile ->
                        val index = rowIndex * columns + colIndex
                        val isBeingDragged = dragDropState.isMoving(tile.id)

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(tileHeight)
                                .onGloballyPositioned { coords ->
                                    val posInRoot = coords.positionInRoot()
                                    val relativeOffset = posInRoot - activeGridOffset
                                    dragDropState.updateItemPosition(
                                        tile.id,
                                        index,
                                        IntOffset(relativeOffset.x.toInt(), relativeOffset.y.toInt()),
                                        coords.size,
                                    )
                                }
                        ) {
                            if (isBeingDragged) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)
                                        )
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .dragAndDropTileSource(tile, dragDropState, DragType.Move)
                                ) {
                                    EditorGameTile(
                                        label = tile.label,
                                        icon = tile.icon,
                                        isAdded = true,
                                        onAction = {
                                            val removed = dragDropState.removeTile(tile.id)
                                            if (removed != null) {
                                                availableList.add(removed)
                                                tileRepository.updateTileSelection(dragDropState.tileIds())
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                    repeat(columns - rowTiles.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
            if (tiles.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(80.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.drag_tiles_here),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            stringResource(R.string.available_tiles),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .dragAndDropAvailableZone(dragDropState) { id ->
                    val removed = dragDropState.removeTile(id)
                    if (removed != null) {
                        availableList.add(removed)
                        tileRepository.updateTileSelection(dragDropState.tileIds())
                    }
                },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val rows = availableList.chunked(columns)
            rows.forEach { rowTiles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowTiles.forEach { tile ->
                        val isBeingDragged = dragDropState.isMoving(tile.id)

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(tileHeight)
                                .graphicsLayer { alpha = if (isBeingDragged) 0.3f else 1f }
                                .dragAndDropAvailableTileSource(tile, dragDropState)
                        ) {
                            EditorGameTile(
                                label = tile.label,
                                icon = tile.icon,
                                isAdded = false,
                                onAction = {
                                    availableList.remove(tile)
                                    dragDropState.addTile(tile)
                                    tileRepository.updateTileSelection(dragDropState.tileIds())
                                },
                            )
                        }
                    }
                    repeat(columns - rowTiles.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
            if (availableList.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(80.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.all_tiles_added),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        }
    }
}

@Composable
fun EditorGameTile(
    label: String,
    icon: Int,
    isAdded: Boolean,
    onAction: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceBright)
                    .clickable { onAction() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = label,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }

            Box(
                modifier = Modifier
                    .size(18.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp)
                    .clip(CircleShape)
                    .background(
                        if (isAdded) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary
                    )
                    .clickable { onAction() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isAdded) Icons.Rounded.Remove else Icons.Rounded.Add,
                    contentDescription = null,
                    tint = if (isAdded) MaterialTheme.colorScheme.onError
                    else MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(12.dp),
                )
            }
        }

        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.width(70.dp).basicMarquee(),
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun SettingToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
fun TileButton(tile: TileAction, modifier: Modifier = Modifier) {
    val isEnabled by tile.observeEnabled()
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(
        if (isEnabled) colors.primary else colors.surfaceContainerHighest,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "tile color"
    )
    val corner by animateDpAsState(
        if (isEnabled) 28.dp else 16.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "tile shape"
    )
    Surface(
        onClick = tile::toggle,
        modifier = if (tile is FixedActionTile || tile is RefreshRateTile) modifier else modifier.semantics {
            role = Role.Switch
            toggleableState = ToggleableState(isEnabled)
        },
        shape = RoundedCornerShape(corner.coerceAtLeast(0.dp)),
        color = background,
        contentColor = if (isEnabled) colors.onPrimary else colors.onSurfaceVariant
    ) {
        Column(
            modifier = Modifier.padding(start = 4.dp, top = 12.dp, end = 4.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(painterResource(tile.icon), null, Modifier.size(24.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(tile.label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun BrightnessSlider(interactor: BrightnessInteractor) {
    val brightnessInfo by interactor.brightnessInfo.collectAsState()
    val isAuto by interactor.isAuto.collectAsState()

    var sliderPosition by remember { mutableFloatStateOf(0.5f) }
    var userIsAdjusting by remember { mutableStateOf(false) }

    val targetSliderPosition = remember(brightnessInfo) {
        brightnessInfo?.let { info ->
            val gamma = convertLinearToGammaFloat(
                info.brightness,
                info.brightnessMinimum,
                info.brightnessMaximum
            )
            getPercentage(
                gamma.toDouble(),
                GAMMA_SPACE_MIN.toFloat(),
                GAMMA_SPACE_MAX.toFloat()
            ).toFloat()
        } ?: 0.5f
    }

    LaunchedEffect(targetSliderPosition) {
        if (!userIsAdjusting) {
            sliderPosition = targetSliderPosition
        }
    }

    LaunchedEffect(Unit) {
        snapshotFlow { sliderPosition }
            .distinctUntilChanged()
            .collectLatest { value ->
                if (userIsAdjusting) {
                    interactor.onUserInteracted()
                    interactor.setBrightness(value)
                    delay(100)
                }
            }
    }

    val colors = MaterialTheme.colorScheme
    val sliderLabel = stringResource(R.string.brightness_slider)
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PanelStyle.SectionGap),
    ) {
        Slider(
            value = sliderPosition,
            onValueChange = { newValue ->
                userIsAdjusting = true
                sliderPosition = newValue
                interactor.onUserInteracted()
                interactor.setBrightness(newValue)
            },
            onValueChangeFinished = {
                userIsAdjusting = false
            },
            modifier = Modifier.weight(1f).semantics { contentDescription = sliderLabel },
            interactionSource = interactionSource,
            thumb = {
                SliderDefaults.Thumb(interactionSource, thumbSize = DpSize(4.dp, 48.dp))
            },
            track = { state ->
                Box(contentAlignment = Alignment.CenterStart) {
                    SliderDefaults.Track(
                        sliderState = state,
                        trackCornerSize = 14.dp,
                        modifier = Modifier.height(40.dp),
                        colors = SliderDefaults.colors(inactiveTrackColor = colors.surfaceContainerHighest),
                    )
                    Icon(
                        painterResource(R.drawable.materialsymbols_ic_brightness_7_rounded_filled),
                        contentDescription = null,
                        tint = if (state.value > 0.18f) colors.onPrimary else colors.onSurfaceVariant,
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .size(20.dp)
                            .graphicsLayer { alpha = if (state.value in 0.02f..0.18f) 0f else 1f },
                    )
                }
            },
        )

        FilledTonalIconToggleButton(
            checked = isAuto == true,
            onCheckedChange = { interactor.toggleAutoMode() },
            shapes = IconButtonDefaults.toggleableShapes(),
            modifier = Modifier.size(40.dp),
            enabled = brightnessInfo != null,
            colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                containerColor = colors.surfaceContainerHighest,
                contentColor = colors.onSurfaceVariant,
                checkedContainerColor = colors.primary,
                checkedContentColor = colors.onPrimary,
            ),
        ) {
            Icon(
                painterResource(R.drawable.materialsymbols_ic_brightness_auto_rounded_filled),
                contentDescription = stringResource(R.string.panel_auto_brightness),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun GameModeSelector(
    selectedMode: GameMode,
    onModeSelected: (GameMode) -> Unit
) {
    val modes = GameMode.values()

    ConnectedChoiceRow(
        count = modes.size,
        selected = selectedMode.ordinal,
        onSelect = { onModeSelected(modes[it]) },
        checkedContainerColor = MaterialTheme.colorScheme.primary,
        checkedContentColor = MaterialTheme.colorScheme.onPrimary,
        minHeight = 56.dp,
    ) { index ->
        val mode = modes[index]
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Icon(mode.icon, null, Modifier.size(20.dp))
            Text(
                stringResource(mode.label),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun QuickStartAppSidebar(apps: List<AppInfo>, maxHeight: Dp, onAppLaunched: () -> Unit) {
    Column(
        modifier = Modifier.width(56.dp).heightIn(max = maxHeight)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        apps.forEach { app -> key(app.packageName) { QuickStartAppIcon(app, onAppLaunched) } }
    }
}

@Composable
fun rememberCurrentTime(): String {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val timeFormat = remember(configuration) { android.text.format.DateFormat.getTimeFormat(context) }
    val timeState = remember { mutableStateOf(timeFormat.format(Date())) }

    DisposableEffect(timeFormat) {
        val job = Job()
        val scope = CoroutineScope(Dispatchers.Main.immediate + job)

        scope.launch {
            while (isActive) {
                val now = Date()
                val newTime = timeFormat.format(now)
                if (newTime != timeState.value) {
                    timeState.value = newTime
                }
                val millisUntilNextMinute = 60000L - (now.time % 60000L)
                delay(millisUntilNextMinute)
            }
        }

        onDispose {
            job.cancel()
        }
    }

    return timeState.value
}

private val drawablePainterCache = LruCache<Int, Painter>(100)

@Composable
fun rememberDrawablePainter(drawable: Drawable?): Painter {
    return remember(drawable?.hashCode()) {
        drawable?.let {
            val key = it.hashCode()
            drawablePainterCache.get(key) ?: run {
                val painter = it.toPainter()
                drawablePainterCache.put(key, painter)
                painter
            }
        } ?: ColorPainter(Color.Gray)
    }
}

fun Drawable.toPainter(): Painter {
    return BitmapPainter(this.toBitmap().asImageBitmap())
}

@Composable
fun QuickStartAppIcon(
    appInfo: AppInfo,
    onAppLaunched: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val painter = rememberDrawablePainter(appInfo.icon)
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable {
                if (launchAppInFreeformMode(context, appInfo.packageName)) onAppLaunched()
            },
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painter,
            contentDescription = appInfo.name,
            modifier = Modifier.size(40.dp)
        )
    }
}

fun launchAppInFreeformMode(context: Context, packageName: String): Boolean {
    try {
        val packageManager = context.packageManager
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)

        if (launchIntent != null) {
            val activityName = launchIntent.component?.className ?: return false

            val freeformIntent = Intent("com.libremobileos.freeform.START_FREEFORM").apply {
                setPackage("com.libremobileos.freeform")
                putExtra("packageName", packageName)
                putExtra("activityName", activityName)
                putExtra("userId", UserHandle.myUserId())
            }

            if (packageManager.queryBroadcastReceivers(freeformIntent, 0).isEmpty()) return false
            context.sendBroadcast(freeformIntent)
            return true
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to launch in freeform", e)
    }
    return false
}

private fun getPercentage(value: Double, min: Float, max: Float): Double {
    return ((value - min) / (max - min)).coerceIn(0.0, 1.0)
}

enum class GameMode(val label: Int, val icon: ImageVector) {
    Balanced(R.string.game_mode_balanced, Icons.Filled.SportsEsports),
    PowerSave(R.string.game_mode_battery, Icons.Filled.EnergySavingsLeaf),
    Performance(R.string.game_mode_performance, Icons.Filled.ElectricBolt)
}

fun GameMode.toSystemGameMode(): Int = when (this) {
    GameMode.Balanced -> GameManager.GAME_MODE_STANDARD
    GameMode.PowerSave -> GameManager.GAME_MODE_BATTERY
    GameMode.Performance -> GameManager.GAME_MODE_PERFORMANCE
}

fun fromSystemGameMode(value: Int): GameMode = when (value) {
    GameManager.GAME_MODE_PERFORMANCE -> GameMode.Performance
    GameManager.GAME_MODE_BATTERY -> GameMode.PowerSave
    else -> GameMode.Balanced
}

data class AppInfo(
    val name: String,
    val icon: Drawable,
    val packageName: String
)

@Composable
fun CrosshairSettingsCard(
    appSettings: AppSettings,
    modifier: Modifier = Modifier
) {
    var crosshairStyle by remember { mutableStateOf(appSettings.crosshairStyle) }
    var crosshairSize by remember { mutableStateOf(appSettings.crosshairSize) }
    var crosshairColor by remember { mutableStateOf(appSettings.crosshairColor) }
    var crosshairOpacity by remember { mutableStateOf(appSettings.crosshairOpacity) }
    var crosshairOffsetX by remember { mutableStateOf(appSettings.crosshairOffsetX) }
    var crosshairOffsetY by remember { mutableStateOf(appSettings.crosshairOffsetY) }
    var isExpanded by remember { mutableStateOf(false) }

    val presetColors = listOf(
        0xFF00FF00.toInt() to Color(0xFF00FF00),
        0xFFFF0000.toInt() to Color(0xFFFF0000),
        0xFF00FFFF.toInt() to Color(0xFF00FFFF),
        0xFFFFFF00.toInt() to Color(0xFFFFFF00),
        0xFFFFFFFF.toInt() to Color(0xFFFFFFFF),
        0xFF2196F3.toInt() to Color(0xFF2196F3)
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, PanelStyle.CardShape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { isExpanded = !isExpanded },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Crosshair Settings",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Icon(
                painter = painterResource(R.drawable.ic_arrow_left),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(if (isExpanded) 90f else 270f)
            )
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Style",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val styles = listOf(
                    1 to R.drawable.crosshair_style_1,
                    2 to R.drawable.crosshair_style_2,
                    3 to R.drawable.crosshair_style_3,
                    4 to R.drawable.crosshair_style_4,
                    5 to R.drawable.crosshair_style_5,
                    6 to R.drawable.crosshair_style_6,
                    7 to R.drawable.crosshair_style_7,
                    8 to R.drawable.crosshair_style_8
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    styles.chunked(4).forEach { rowStyles ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowStyles.forEach { (index, resId) ->
                                val isSelected = crosshairStyle == index
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                            else MaterialTheme.colorScheme.surfaceContainerHighest
                                        )
                                        .border(
                                            width = 2.dp,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .clickable {
                                            appSettings.crosshairStyle = index
                                            crosshairStyle = index
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(resId),
                                        contentDescription = "Style $index",
                                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "Color",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start)
                ) {
                    presetColors.forEach { (colorVal, composeColor) ->
                        val isSelected = crosshairColor == colorVal
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(composeColor)
                                .border(
                                    width = 2.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable {
                                    appSettings.crosshairColor = colorVal
                                    crosshairColor = colorVal
                                }
                        )
                    }
                }

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Size",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${crosshairSize}dp",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Slider(
                        value = crosshairSize.toFloat(),
                        onValueChange = {
                            val rounded = it.roundToInt()
                            appSettings.crosshairSize = rounded
                            crosshairSize = rounded
                        },
                        valueRange = 24f..64f,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Opacity",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${(crosshairOpacity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Slider(
                        value = crosshairOpacity,
                        onValueChange = {
                            appSettings.crosshairOpacity = it
                            crosshairOpacity = it
                        },
                        valueRange = 0.2f..1f,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Position Tuning",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (crosshairOffsetX != 0 || crosshairOffsetY != 0) {
                            Text(
                                text = "Reset",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable {
                                    appSettings.crosshairOffsetX = 0
                                    appSettings.crosshairOffsetY = 0
                                    crosshairOffsetX = 0
                                    crosshairOffsetY = 0
                                }
                            )
                        }
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "X Offset",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${if (crosshairOffsetX > 0) "+" else ""}${crosshairOffsetX}dp",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Slider(
                            value = crosshairOffsetX.toFloat(),
                            onValueChange = {
                                val rounded = it.roundToInt()
                                appSettings.crosshairOffsetX = rounded
                                crosshairOffsetX = rounded
                            },
                            valueRange = -100f..100f,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Y Offset",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${if (crosshairOffsetY > 0) "+" else ""}${crosshairOffsetY}dp",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Slider(
                            value = crosshairOffsetY.toFloat(),
                            onValueChange = {
                                val rounded = it.roundToInt()
                                appSettings.crosshairOffsetY = rounded
                                crosshairOffsetY = rounded
                            },
                            valueRange = -100f..100f,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MusicPlayerCard(
    musicController: MusicController,
    modifier: Modifier = Modifier
) {
    val trackTitle by remember { musicController.trackTitle }
    val artistName by remember { musicController.artistName }
    val isPlaying by remember { musicController.isPlaying }
    val hasActiveMedia by remember { musicController.hasActiveMedia }
    val albumArt by remember { musicController.albumArt }
    val duration by musicController.durationMillis
    val playback by musicController.playback
    val progress by produceState<Float?>(null, playback, duration) {
        val state = playback
        if (state == null || duration <= 0 || state.position < 0) {
            value = null
            return@produceState
        }
        val advancing = state.state == android.media.session.PlaybackState.STATE_PLAYING && state.lastPositionUpdateTime > 0
        do {
            val elapsed = if (advancing) android.os.SystemClock.elapsedRealtime() - state.lastPositionUpdateTime else 0L
            value = ((state.position + elapsed * state.playbackSpeed) / duration).coerceIn(0f, 1f)
            if (advancing) delay(1000)
        } while (advancing && isActive)
    }
    val playShape by animateDpAsState(
        if (isPlaying) 14.dp else 24.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "playback shape"
    )
    Surface(modifier = modifier.fillMaxWidth(), shape = PanelStyle.CardShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(8.dp)) {
            val compact = maxWidth < 264.dp * LocalDensity.current.fontScale
            val details = @Composable { width: Modifier ->
                Row(width, verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            val art = albumArt
                            if (art != null) {
                                Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            } else {
                                Icon(painterResource(R.drawable.ic_music_note), null, Modifier.size(20.dp))
                            }
                        }
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
                        Text(if (hasActiveMedia) trackTitle else stringResource(R.string.no_music_playing),
                            style = MaterialTheme.typography.titleSmallEmphasized, maxLines = 1, modifier = Modifier.basicMarquee())
                        Text(if (hasActiveMedia) artistName else stringResource(R.string.tap_to_play),
                            style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        progress?.let { fraction ->
                            Spacer(Modifier.height(4.dp))
                            if (isPlaying) {
                                LinearWavyProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                            } else {
                                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
            val controls = @Composable {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = musicController::skipToPrevious, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.panel_previous), Modifier.size(24.dp))
                    }
                    FilledIconButton(
                        onClick = musicController::togglePlayPause,
                        modifier = Modifier.size(48.dp),
                        shape = RoundedCornerShape(playShape.coerceAtLeast(0.dp)),
                    ) {
                        Crossfade(isPlaying, label = "playback") { playing ->
                            Icon(
                                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                stringResource(if (playing) R.string.panel_pause else R.string.panel_play),
                                Modifier.size(24.dp),
                            )
                        }
                    }
                    IconButton(onClick = musicController::skipToNext, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.SkipNext, stringResource(R.string.panel_next), Modifier.size(24.dp))
                    }
                }
            }
            if (compact) {
                Column {
                    details(Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { controls() }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    details(Modifier.weight(1f))
                    controls()
                }
            }
        }
    }
}
