package io.chaldeaprjkt.gamespace.gamebar

import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.chaldeaprjkt.gamespace.R
import io.chaldeaprjkt.gamespace.gamebar.fps.FpsInteractor
import io.chaldeaprjkt.gamespace.gamebar.tiles.TileAction
import java.io.IOException
import java.net.InetSocketAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
internal fun PanelPing() {
    val context = LocalContext.current
    val latency by produceState<Long?>(null, context) {
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        while (isActive) {
            value = withContext(Dispatchers.IO) {
                try {
                    val network = connectivity.activeNetwork ?: return@withContext null
                    val dns = connectivity.getLinkProperties(network)?.dnsServers?.firstOrNull()
                        ?: return@withContext null
                    network.socketFactory.createSocket().use { socket ->
                        val start = SystemClock.elapsedRealtime()
                        socket.connect(InetSocketAddress(dns, 53), 1000)
                        SystemClock.elapsedRealtime() - start
                    }
                } catch (_: SecurityException) {
                    null
                } catch (_: IOException) {
                    null
                }
            }
            delay(5000)
        }
    }
    StatusPill(
        icon = R.drawable.materialsymbols_ic_network_ping_rounded_filled,
        text = stringResource(R.string.panel_ping, latency?.let { stringResource(R.string.panel_ms, it) } ?: "—"),
    )
}

@Composable
private fun StatusPill(
    icon: Int,
    text: String,
    iconLabel: String? = null,
    warning: Boolean = false,
    onClickLabel: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        if (warning) colors.errorContainer else colors.surfaceContainerHighest,
        label = "status color",
    )
    Surface(
        shape = CircleShape,
        color = container,
        contentColor = if (warning) colors.onErrorContainer else colors.onSurface,
    ) {
        Row(
            Modifier
                .then(
                    if (onClick == null) Modifier
                    else Modifier.clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
                )
                .heightIn(min = 36.dp)
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(icon), iconLabel, Modifier.size(16.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            if (onClick != null) {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    null,
                    Modifier.size(14.dp),
                    tint = colors.onSurfaceVariant,
                )
            }
        }
    }
}

internal enum class PanelScreen(val title: Int) {
    Dashboard(R.string.panel_live),
    Edit(R.string.cd_edit_tiles),
    Cpu(R.string.panel_cpu_details),
    Fps(R.string.panel_fps_details),
    Ram(R.string.panel_ram_details),
    Battery(R.string.panel_battery_details);

    val isPerformanceDetail get() = this != Dashboard && this != Edit
}

internal const val PANEL_CONTENT_MOTION_MS = 225
private val STAT_CELL_PADDING = 12.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PanelStatus(monitor: SessionPerformanceMonitor, hotTempC: Int?, onBatteryClick: () -> Unit) {
    val battery = monitor.battery.collectAsState().value.current
    val level = battery?.level
    val icon = when {
        battery?.plugged == true -> R.drawable.materialsymbols_ic_battery_charging_full_rounded_filled
        level == null -> R.drawable.battery_outline
        level >= 90 -> R.drawable.materialsymbols_ic_battery_android_full_rounded_filled
        level >= 70 -> R.drawable.materialsymbols_ic_battery_android_4_rounded_filled
        level >= 50 -> R.drawable.materialsymbols_ic_battery_android_3_rounded_filled
        level >= 30 -> R.drawable.materialsymbols_ic_battery_android_2_rounded_filled
        level >= 10 -> R.drawable.materialsymbols_ic_battery_android_1_rounded_filled
        else -> R.drawable.materialsymbols_ic_battery_android_0_rounded_filled
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(PanelStyle.TileGap),
        verticalArrangement = Arrangement.spacedBy(PanelStyle.TileGap),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        StatusPill(
            icon = icon,
            text = percentText(level?.toFloat()),
            iconLabel = stringResource(R.string.panel_battery),
            onClickLabel = stringResource(R.string.panel_battery_details),
            onClick = onBatteryClick,
        )
        battery?.temperatureC?.let {
            StatusPill(
                icon = R.drawable.materialsymbols_ic_thermostat_rounded_filled,
                text = stringResource(R.string.panel_temperature, it.roundToInt()),
                warning = hotTempC != null && it >= hotTempC,
            )
        }
        PanelPing()
    }
}

private data class LiveReading(
    val title: String,
    val value: String,
    val details: PanelScreen? = null,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LiveStats(
    monitor: SessionPerformanceMonitor,
    fps: FpsInteractor,
    showFps: Boolean,
    selectedCpu: Int?,
    onCpuSelected: (Int) -> Unit,
    boost: TileAction?,
    onDetails: (PanelScreen) -> Unit,
) {
    val cpu by monitor.cpu.collectAsState()
    val memory by monitor.memory.collectAsState()
    val gpu by monitor.gpu.collectAsState()
    val frames = if (showFps) fps.stats.collectAsState().value else null
    val cores = cpu.lastOrNull()?.cores.orEmpty()
    val coreIndex = cores.indexOfFirst { it.id == selectedCpu }.coerceAtLeast(0)
    val core = cores.getOrNull(coreIndex)
    val readings = buildList {
        if (frames != null) add(LiveReading(stringResource(R.string.panel_fps), fpsText(frames.current), PanelScreen.Fps))
        add(LiveReading(
            core?.let { stringResource(R.string.panel_cpu_core, it.id) } ?: stringResource(R.string.panel_cpu),
            coreValue(core),
            PanelScreen.Cpu,
        ))
        add(LiveReading(stringResource(R.string.panel_ram), percentText(memory.reading?.percent), PanelScreen.Ram))
        gpu?.let {
            val frequency = it.frequencyMHz?.let { mhz -> stringResource(R.string.panel_mhz, mhz) }
            add(LiveReading(stringResource(R.string.panel_gpu), frequency ?: "—"))
        }
    }

    val textMeasurer = rememberTextMeasurer()
    val readingStyle = MaterialTheme.typography.titleMediumEmphasized
    val clockExample = stringResource(R.string.panel_mhz, 9999)
    BoxWithConstraints(Modifier.fillMaxWidth().animateContentSize()) {
        val density = LocalDensity.current
        val clockWidth = with(density) { textMeasurer.measure(clockExample, readingStyle).size.width.toDp() }
        val minCellWidth = maxOf(76.dp * density.fontScale, clockWidth + STAT_CELL_PADDING * 2)
        val gap = PanelStyle.JoinedGap
        val cells = readings.size + if (boost != null) 1 else 0
        val columns = ((maxWidth + gap) / (minCellWidth + gap)).toInt().coerceIn(1, cells)
        val rows = readings.chunked(columns)
        val inlineBoost = boost.takeIf { rows.last().size < columns }
        val rowBoost = boost.takeIf { inlineBoost == null }
        val rowCount = rows.size + if (rowBoost != null) 1 else 0
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            rows.forEachIndexed { rowIndex, row ->
                val top = rowIndex == 0
                val bottom = rowIndex == rowCount - 1
                val action = inlineBoost.takeIf { rowIndex == rows.lastIndex }
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    row.forEachIndexed { index, reading ->
                        val end = index == row.lastIndex && action == null
                        StatCell(
                            reading = reading,
                            shape = PanelStyle.joinedShape(top, bottom, start = index == 0, end = end),
                            modifier = Modifier.weight(if (end) (columns - index).toFloat() else 1f).fillMaxHeight(),
                            cycleCore = if (reading.details == PanelScreen.Cpu && cores.size > 1) {
                                { onCpuSelected(cores[(coreIndex + 1) % cores.size].id) }
                            } else null,
                            openDetails = reading.details?.let { { onDetails(it) } },
                        )
                    }
                    if (action != null) {
                        BoostCell(
                            action,
                            PanelStyle.joinedShape(top, bottom, start = false, end = true),
                            Modifier.weight((columns - row.size).toFloat()).fillMaxHeight(),
                        )
                    }
                }
            }
            if (rowBoost != null) {
                BoostCell(
                    rowBoost,
                    PanelStyle.joinedShape(top = false, bottom = true, start = true, end = true),
                    Modifier.fillMaxWidth(),
                )
            }
        }
    }
    if (cores.size > 1) {
        Text(
            stringResource(R.string.panel_cpu_tile_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun coreValue(core: CpuCore?): String = when {
    core?.online == false -> stringResource(R.string.panel_cpu_offline)
    core?.frequencyMHz != null -> stringResource(R.string.panel_mhz, core.frequencyMHz)
    else -> percentText(core?.usage)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BoostCell(boost: TileAction, shape: CornerBasedShape, modifier: Modifier) {
    FilledTonalButton(
        onClick = boost::toggle,
        shapes = ButtonDefaults.shapes(shape = shape, pressedShape = MaterialTheme.shapes.medium),
        modifier = modifier.heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = STAT_CELL_PADDING, vertical = 8.dp),
    ) {
        Icon(painterResource(boost.icon), null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            boost.label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StatCell(
    reading: LiveReading,
    shape: Shape,
    modifier: Modifier,
    cycleCore: (() -> Unit)?,
    openDetails: (() -> Unit)?,
) {
    val detailsLabel = reading.details?.let { stringResource(it.title) }
    Surface(modifier, shape = shape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        val action = if (openDetails == null) Modifier else Modifier
            .clip(shape)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = if (cycleCore == null) detailsLabel else stringResource(R.string.panel_next_core),
                onClick = cycleCore ?: openDetails,
                onLongClickLabel = detailsLabel,
                onLongClick = openDetails,
            )
        AnimatedContent(
            targetState = reading,
            contentKey = { it.title },
            transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(90)) },
            modifier = action.heightIn(min = 56.dp),
            label = "stat selection",
        ) { displayed ->
            Column(Modifier.fillMaxWidth().padding(horizontal = STAT_CELL_PADDING, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        displayed.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (openDetails != null) {
                        Icon(
                            if (cycleCore != null) Icons.Rounded.Refresh else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            null,
                            Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    displayed.value,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun percentText(value: Float?): String =
    value?.let { stringResource(R.string.panel_percent, it.roundToInt()) } ?: "—"

internal fun fpsText(value: Float?): String = value?.roundToInt()?.toString() ?: "—"
