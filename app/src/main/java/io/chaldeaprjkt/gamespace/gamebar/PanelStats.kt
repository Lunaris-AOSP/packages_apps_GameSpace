package io.chaldeaprjkt.gamespace.gamebar

import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(
            stringResource(R.string.panel_ping, latency?.let { stringResource(R.string.panel_ms, it) } ?: "—"),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium
        )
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
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        val shape = RoundedCornerShape(50)
        Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
            Row(
                Modifier
                    .clip(shape)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(R.string.panel_battery_details),
                        onClick = onBatteryClick,
                    )
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 9.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(icon), stringResource(R.string.panel_battery), Modifier.size(17.dp))
                Text(percentText(level?.toFloat()), style = MaterialTheme.typography.labelLarge)
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(14.dp))
            }
        }
        battery?.temperatureC?.let {
            Text(
                stringResource(R.string.panel_temperature, it.roundToInt()),
                style = MaterialTheme.typography.bodyMedium,
                color = if (hotTempC != null && it >= hotTempC) MaterialTheme.colorScheme.error else Color.Unspecified,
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

@Composable
internal fun LiveStats(
    monitor: SessionPerformanceMonitor,
    fps: FpsInteractor,
    showFps: Boolean,
    selectedCpu: Int?,
    onCpuSelected: (Int) -> Unit,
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
        if (showFps) add(LiveReading(stringResource(R.string.panel_fps), fpsText(frames?.current), PanelScreen.Fps))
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
    val readingStyle = MaterialTheme.typography.titleSmall
    val clockExample = stringResource(R.string.panel_mhz, 9999)
    BoxWithConstraints(Modifier.fillMaxWidth().animateContentSize()) {
        val density = LocalDensity.current
        val clockWidth = with(density) { textMeasurer.measure(clockExample, readingStyle).size.width.toDp() }
        val minCellWidth = maxOf(76.dp * density.fontScale, clockWidth + 14.dp)
        val columns = ((maxWidth + 6.dp) / (minCellWidth + 6.dp)).toInt().coerceIn(1, readings.size)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            readings.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { reading ->
                        StatCell(
                            reading = reading,
                            modifier = Modifier.weight(1f),
                            cycleCore = if (reading.details == PanelScreen.Cpu && cores.size > 1) {
                                { onCpuSelected(cores[(coreIndex + 1) % cores.size].id) }
                            } else null,
                            openDetails = reading.details?.let { { onDetails(it) } },
                        )
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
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
    if (frames != null) CompactFpsChart(frames) { onDetails(PanelScreen.Fps) }
}

@Composable
internal fun coreValue(core: CpuCore?): String = when {
    core?.online == false -> stringResource(R.string.panel_cpu_offline)
    core?.frequencyMHz != null -> stringResource(R.string.panel_mhz, core.frequencyMHz)
    else -> percentText(core?.usage)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StatCell(
    reading: LiveReading,
    modifier: Modifier,
    cycleCore: (() -> Unit)?,
    openDetails: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(16.dp)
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
            modifier = action.heightIn(min = 52.dp),
            label = "stat selection",
        ) { displayed ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 8.dp)) {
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
                            Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    displayed.value,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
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
