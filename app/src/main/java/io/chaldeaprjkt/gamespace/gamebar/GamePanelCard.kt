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
import android.os.BatteryManager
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
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.painter.*
import androidx.compose.ui.hapticfeedback.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
fun GamePanelCard(
    appSettings: AppSettings,
    musicController: MusicController,
    interactor: BrightnessInteractor,
    fpsInteractor: FpsInteractor,
    panelWidth: Dp,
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
    val initialMode = remember {
        fromSystemGameMode(gameModeUtils.activeGame?.mode ?: GameManager.GAME_MODE_STANDARD)
    }
    var selectedMode by remember { mutableStateOf(initialMode) }

    val time = rememberCurrentTime()

    Card(
        modifier = Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .width(panelWidth)
            .wrapContentHeight(),
        shape = RoundedCornerShape(28.dp),
        elevation = CardDefaults.cardElevation(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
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
                selectedMode = mode
                gameModeUtils.setActiveGameMode(systemSettings, mode.toSystemGameMode())
            },
            interactor = interactor,
            fpsInteractor = fpsInteractor,
            time = time,
            tileRepository = tileRepository,
            maxHeight = maxHeight,
        )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun GamePanelContent(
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
    time: String,
    tileRepository: TileRepository,
    maxHeight: Dp = Dp.Unspecified,
) {
    var isEditing by remember { mutableStateOf(false) }
    var controls by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()

    val resolvedMaxHeight = if (maxHeight != Dp.Unspecified) maxHeight else {
        (LocalConfiguration.current.screenHeightDp - 64).dp
    }

    AnimatedContent(
        targetState = isEditing,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = resolvedMaxHeight),
        label = "panel screen",
    ) { editing ->
        if (editing) {
            TileEditPanel(
                tileRepository = tileRepository,
                columns = tileColumns,
                maxHeight = resolvedMaxHeight,
                onClose = { isEditing = false }
            )
            return@AnimatedContent
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (gameIcon != null) {
                    Image(
                        painter = rememberDrawablePainter(gameIcon),
                        contentDescription = title,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(time, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    IconButton(onClick = { isEditing = true }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            painterResource(R.drawable.materialsymbols_ic_edit_rounded_filled),
                            stringResource(R.string.cd_edit_tiles),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Rounded.Close,
                            stringResource(R.string.cd_dismiss),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            val battery = rememberBatteryInfo()
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (battery.level >= 0) BatteryIndicator(battery.level)
                battery.temperatureC?.let { Text("${it.roundToInt()} °C", style = MaterialTheme.typography.bodyMedium) }
                PanelPing()
            }
            if (quickStartApps.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .horizontalScroll(rememberScrollState())
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    quickStartApps.forEach { app -> key(app.packageName) { QuickStartAppIcon(app, onDismiss) } }
                }
            }
            tileRepository.tiles.firstOrNull { it.id == "boost_memory" }?.let { boost ->
                FilledTonalButton(
                    onClick = boost::toggle,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 38.dp),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                ) {
                    Icon(painterResource(boost.icon), null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(boost.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                listOf(R.string.panel_live, R.string.panel_controls).forEachIndexed { index, label ->
                    SegmentedButton(
                        selected = controls == (index == 1),
                        onClick = { controls = index == 1 },
                        shape = SegmentedButtonDefaults.itemShape(index, 2)
                    ) { Text(stringResource(label)) }
                }
            }
            AnimatedContent(targetState = controls, label = "dashboard section") { showControls ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        LiveStats(fpsInteractor, tileRepository.isFpsGraphVisible.value)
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
    val tileHeight = with(LocalDensity.current) { (32.sp.toDp() + 28.dp).coerceAtLeast(76.dp) }

    Column(
        modifier = modifier.padding(start = 4.dp, end = 4.dp, bottom = 0.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (tileRepository.isBrightnessVisible.value) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
                    .padding(start = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BrightnessSlider(interactor = interactor)
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth(),
            key = { pageIndex -> "page_$pageIndex" }
        ) { pageIndex ->
            val pageTiles = pages.getOrNull(pageIndex).orEmpty()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(tileHeight * 2 + 8.dp)
                    .padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Top)
            ) {
                pageTiles.chunked(columns).forEach { rowTiles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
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

        if (pages.size > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                repeat(pages.size) { index ->
                    val isSelected = index == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .size(if (isSelected) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected)
                                    MaterialTheme.colorScheme.primary
                                else
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoItem(
    icon: Any?,
    value: String,
    onClick: (() -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    ) {
        if (icon != null) {
            when (icon) {
                is ImageVector -> Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                is Painter -> Icon(
                    painter = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium
        )
    }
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
            .padding(top = 4.dp, start = 12.dp, end = 12.dp, bottom = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back)
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Button(
                onClick = {
                    tileRepository.updateTileSelection(dragDropState.tileIds())
                    onClose()
                }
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
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            Text(stringResource(R.string.panel_options), style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(8.dp))

            SettingToggleRow(
                title = stringResource(R.string.brightness_slider),
                checked = tileRepository.isBrightnessVisible.value,
                onCheckedChange = { tileRepository.setBrightnessEnabled(it) }
            )

            SettingToggleRow(
                title = stringResource(R.string.fps_graph),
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
        if (isEnabled) colors.primaryContainer else colors.surfaceContainerHighest,
        label = "tile color"
    )
    val corner by animateDpAsState(
        if (isEnabled) 20.dp else 12.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "tile shape"
    )
    Surface(
        onClick = tile::toggle,
        modifier = modifier,
        shape = RoundedCornerShape(corner),
        color = background,
        contentColor = if (isEnabled) colors.onPrimaryContainer else colors.onSurfaceVariant
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
        ) {
            Icon(painterResource(tile.icon), null, Modifier.size(22.dp))
            Text(tile.label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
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

    Row {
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
            enabled = true,
            valueRange = 0f..1f,
            modifier = Modifier.weight(1f)
        )

        IconButton(
            onClick = { interactor.toggleAutoMode() },
            enabled = brightnessInfo != null,
            modifier = Modifier.padding(start = 8.dp)
        ) {
            Icon(
                painter =
                    if (isAuto == true)
                        painterResource(R.drawable.materialsymbols_ic_brightness_auto_rounded_filled)
                    else
                        painterResource(R.drawable.materialsymbols_ic_brightness_7_rounded_filled),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
fun BatteryIndicator(
    batteryLevel: Int,
    modifier: Modifier = Modifier
) {
    val icon = when {
        batteryLevel >= 90 -> painterResource(R.drawable.materialsymbols_ic_battery_android_full_rounded_filled)
        batteryLevel >= 70 -> painterResource(R.drawable.materialsymbols_ic_battery_android_4_rounded_filled)
        batteryLevel >= 50 -> painterResource(R.drawable.materialsymbols_ic_battery_android_3_rounded_filled)
        batteryLevel >= 30 -> painterResource(R.drawable.materialsymbols_ic_battery_android_2_rounded_filled)
        batteryLevel >= 10 -> painterResource(R.drawable.materialsymbols_ic_battery_android_1_rounded_filled)
        else -> painterResource(R.drawable.materialsymbols_ic_battery_android_0_rounded_filled)
    }

    val batteryText = "$batteryLevel%"

    InfoItem(
        icon = icon,
        value = batteryText
    )
}

@Composable
fun FpsGraph(
    modifier: Modifier = Modifier,
    interactor: FpsInteractor
) {
    val fpsHistory by interactor.fpsHistory.collectAsState(initial = emptyList())
    val maxFps by interactor.dynamicMaxFps.collectAsState()
    
    val graphData = remember(fpsHistory, maxFps) {
        if (fpsHistory.isNotEmpty()) {
            val minFps = fpsHistory.minOrNull() ?: 0f
            val avgFps = fpsHistory.average().toFloat()
            val maxFpsSeen = fpsHistory.maxOrNull() ?: 0f
            val clampedMaxFps = maxFps.takeIf { it > 0f } ?: 60f
            val fpsColor = when {
                avgFps >= clampedMaxFps * 0.9f -> Color(0xFF4CAF50)
                avgFps >= clampedMaxFps * 0.75f -> Color(0xFFFFA000)
                else -> Color(0xFFD32F2F)
            }
            Triple(Triple(minFps, avgFps, maxFpsSeen), clampedMaxFps, fpsColor)
        } else {
            Triple(Triple(0f, 0f, 0f), 60f, Color.Gray)
        }
    }
    
    val normalizedPoints = remember(fpsHistory, graphData.second) {
        val clampedMaxFps = graphData.second
        fpsHistory.map { fps -> (fps / clampedMaxFps).coerceIn(0f, 1f) }
    }
    
    Surface(
        modifier = modifier
            .height(46.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (normalizedPoints.isNotEmpty()) {
                    val width = size.width
                    val height = size.height
                    val topPad = 6.dp.toPx()
                    val drawHeight = (height - topPad).coerceAtLeast(1f)
                    val yFor = { norm: Float -> height - (norm * drawHeight) }

                    val fillPath = Path().apply {
                        moveTo(0f, height)
                        val firstY = yFor(normalizedPoints[0])
                        lineTo(0f, firstY)
                        if (normalizedPoints.size == 1) {
                            lineTo(width, firstY)
                        } else {
                            val stepX = width / (normalizedPoints.size - 1)
                            for (i in 1 until normalizedPoints.size) {
                                val currentX = i * stepX
                                val currentY = yFor(normalizedPoints[i])
                                if (i == 1) {
                                    lineTo(currentX, currentY)
                                } else {
                                    val prevX = (i - 1) * stepX
                                    val prevY = yFor(normalizedPoints[i - 1])
                                    quadraticBezierTo((prevX + currentX) / 2f, (prevY + currentY) / 2f, currentX, currentY)
                                }
                            }
                        }
                        lineTo(width, height)
                        close()
                    }

                    val gradient = Brush.verticalGradient(
                        colors = listOf(
                            graphData.third.copy(alpha = 0.35f),
                            graphData.third.copy(alpha = 0.05f)
                        ),
                        startY = topPad,
                        endY = height
                    )
                    drawPath(path = fillPath, brush = gradient)

                    val linePath = Path().apply {
                        val firstY = yFor(normalizedPoints[0])
                        moveTo(0f, firstY)
                        if (normalizedPoints.size == 1) {
                            lineTo(width, firstY)
                        } else {
                            val stepX = width / (normalizedPoints.size - 1)
                            for (i in 1 until normalizedPoints.size) {
                                val currentX = i * stepX
                                val currentY = yFor(normalizedPoints[i])
                                if (i == 1) {
                                    lineTo(currentX, currentY)
                                } else {
                                    val prevX = (i - 1) * stepX
                                    val prevY = yFor(normalizedPoints[i - 1])
                                    quadraticBezierTo((prevX + currentX) / 2f, (prevY + currentY) / 2f, currentX, currentY)
                                }
                            }
                        }
                    }

                    drawPath(
                        path = linePath,
                        color = graphData.third,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val (minFps, avgFps, maxFpsSeen) = graphData.first
                Text(
                    text = if (fpsHistory.isEmpty()) "—" else {
                        stringResource(R.string.fps_stats, minFps.toInt(), avgFps.toInt(), maxFpsSeen.toInt())
                    },
                    color = if (fpsHistory.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else graphData.third,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun GameModeSelector(
    selectedMode: GameMode,
    onModeSelected: (GameMode) -> Unit
) {
    val modes = GameMode.values()
    val haptic = LocalHapticFeedback.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        modes.forEach { mode ->
            val isSelected = mode == selectedMode

            val colors = MaterialTheme.colorScheme
            val background by animateColorAsState(
                if (isSelected) colors.secondaryContainer else colors.surfaceContainerHighest,
                label = "game mode"
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(background)
                    .clickable {
                        if (!isSelected) {
                            onModeSelected(mode)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = mode.icon,
                    contentDescription = stringResource(mode.label),
                    tint = if (isSelected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
fun QuickStartAppSidebar(apps: List<AppInfo>, maxHeight: Dp, onAppLaunched: () -> Unit) {
    Column(
        modifier = Modifier.width(56.dp).heightIn(max = maxHeight)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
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

@Composable
fun rememberBatteryInfo(): BatteryInfo {
    val context = LocalContext.current
    val batteryInfo = remember { mutableStateOf(BatteryInfo()) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent) {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                val temperature = intent.takeIf { it.hasExtra(BatteryManager.EXTRA_TEMPERATURE) }
                    ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)?.div(10f)
                batteryInfo.value = BatteryInfo(
                    level = if (level >= 0 && scale > 0) level * 100 / scale else -1,
                    temperatureC = temperature
                )
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        onDispose { context.unregisterReceiver(receiver) }
    }

    return batteryInfo.value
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

data class BatteryInfo(
    val level: Int = -1,
    val temperatureC: Float? = null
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
        0xFF00FF00.toInt() to Color(0xFF00FF00), // Green
        0xFFFF0000.toInt() to Color(0xFFFF0000), // Red
        0xFF00FFFF.toInt() to Color(0xFF00FFFF), // Cyan
        0xFFFFFF00.toInt() to Color(0xFFFFFF00), // Yellow
        0xFFFFFFFF.toInt() to Color(0xFFFFFFFF), // White
        0xFF2196F3.toInt() to Color(0xFF2196F3)  // Blue
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
            .padding(12.dp),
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
        if (isPlaying) 12.dp else 19.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "playback shape"
    )
    Surface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(8.dp)) {
            val compact = maxWidth < 252.dp * LocalDensity.current.fontScale
            val details = @Composable { width: Modifier ->
                Row(width, verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                        Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                            val art = albumArt
                            if (art != null) {
                                Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            } else {
                                Icon(painterResource(R.drawable.ic_music_note), null, Modifier.size(20.dp))
                            }
                        }
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(if (hasActiveMedia) trackTitle else stringResource(R.string.no_music_playing),
                            style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.basicMarquee())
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
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    IconButton(onClick = musicController::skipToPrevious, modifier = Modifier.size(32.dp)) {
                        Icon(painterResource(R.drawable.ic_arrow_right), stringResource(R.string.panel_previous), Modifier.size(18.dp))
                    }
                    FilledIconButton(
                        onClick = musicController::togglePlayPause,
                        modifier = Modifier.size(38.dp),
                        shape = RoundedCornerShape(playShape),
                    ) {
                        Crossfade(isPlaying, label = "playback") { playing ->
                            Icon(
                                painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                                stringResource(if (playing) R.string.panel_pause else R.string.panel_play),
                                Modifier.size(20.dp),
                            )
                        }
                    }
                    IconButton(onClick = musicController::skipToNext, modifier = Modifier.size(32.dp)) {
                        Icon(painterResource(R.drawable.ic_arrow_left), stringResource(R.string.panel_next), Modifier.size(18.dp))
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
