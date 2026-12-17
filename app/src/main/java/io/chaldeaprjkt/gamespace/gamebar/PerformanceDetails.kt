@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.chaldeaprjkt.gamespace.gamebar

import android.os.SystemClock
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.chaldeaprjkt.gamespace.R
import io.chaldeaprjkt.gamespace.gamebar.fps.FpsInteractor
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.max

@Composable
internal fun PerformanceDetails(
    screen: PanelScreen,
    monitor: SessionPerformanceMonitor,
    fps: FpsInteractor,
    selectedCpu: Int?,
    onCpuSelected: (Int) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.panel_back_to_live))
            }
            Text(
                stringResource(screen.title),
                Modifier.weight(1f).padding(horizontal = 4.dp),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Close, stringResource(R.string.cd_dismiss))
            }
        }
        Column(
            Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (screen) {
                PanelScreen.Cpu -> CpuDetails(monitor, selectedCpu) { id ->
                    onCpuSelected(id)
                    scope.launch { scrollState.animateScrollTo(0) }
                }
                PanelScreen.Fps -> FpsDetails(fps)
                PanelScreen.Ram -> MemoryDetails(monitor)
                PanelScreen.Battery -> BatteryDetails(monitor)
                else -> Unit
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CpuDetails(monitor: SessionPerformanceMonitor, selectedCpu: Int?, onCpuSelected: (Int) -> Unit) {
    val history by monitor.cpu.collectAsState()
    val cores = history.lastOrNull()?.cores.orEmpty()
    val core = cores.firstOrNull { it.id == selectedCpu } ?: cores.firstOrNull()
    if (core == null) {
        DetailCard {
            val status = if (history.isEmpty()) R.string.panel_cpu_waiting else R.string.panel_cpu_no_cores
            DetailNote(stringResource(status))
        }
        return
    }
    var comparedId by remember { mutableStateOf<Int?>(null) }
    var choosingComparison by remember { mutableStateOf(false) }
    val comparison = cores.firstOrNull { it.id == comparedId && it.id != core.id }
    val coreLabel = stringResource(R.string.panel_cpu_core, core.id)

    DetailCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f)) {
                DetailHeading(stringResource(R.string.panel_cpu_usage))
                Text(coreLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (cores.size > 1) {
                FilterChip(
                    selected = comparison != null || choosingComparison,
                    onClick = { choosingComparison = !choosingComparison },
                    label = { Text(stringResource(R.string.panel_cpu_compare)) },
                )
            }
        }
        AnimatedVisibility(choosingComparison) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                cores.forEach { other ->
                    if (other.id != core.id) {
                        FilterChip(
                            selected = other.id == comparison?.id,
                            label = { Text(stringResource(R.string.panel_cpu_core, other.id)) },
                            onClick = {
                                comparedId = other.id.takeUnless { it == comparedId }
                                choosingComparison = false
                            },
                        )
                    }
                }
                if (comparison != null) {
                    AssistChip(
                        label = { Text(stringResource(R.string.panel_cpu_remove_comparison)) },
                        onClick = {
                            comparedId = null
                            choosingComparison = false
                        },
                    )
                }
            }
        }
        DetailReadings(
            stringResource(R.string.panel_current) to percentText(core.usage),
            stringResource(R.string.panel_cpu_clock) to
                (core.frequencyMHz?.let { stringResource(R.string.panel_mhz, it) } ?: "—"),
        )
        val first = history.first().timeMs
        val last = history.last().timeMs
        Crossfade(
            targetState = core.id to comparison?.id,
            animationSpec = tween(160),
            label = "CPU chart selection",
        ) { (primaryId, secondaryId) ->
            val primary = remember(history, primaryId) { history.forCore(primaryId) }
            val secondary = remember(history, secondaryId) { secondaryId?.let { history.forCore(it) }.orEmpty() }
            val offline = cores.firstOrNull { it.id == primaryId }?.online == false
            PerformanceChart(
                primary = primary,
                secondary = secondary,
                primaryLabel = stringResource(R.string.panel_cpu_core, primaryId),
                secondaryLabel = secondaryId?.let { stringResource(R.string.panel_cpu_core, it) },
                unit = ChartUnit.Percent,
                startMs = first,
                endMs = last,
                ceiling = 100f,
                emptyMessage = stringResource(if (offline) R.string.panel_cpu_offline else R.string.panel_cpu_no_usage),
            )
        }
        DetailNote(stringResource(R.string.panel_cpu_window))
    }
    DetailCard {
        DetailHeading(pluralStringResource(R.plurals.panel_cpu_cores, cores.size, cores.size))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 332.dp * LocalDensity.current.fontScale) 2 else 1
            FlowRow(
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                maxItemsInEachRow = columns,
            ) {
                cores.forEach { reading ->
                    key(reading.id) {
                        CpuCoreRow(
                            cpu = reading,
                            selected = core.id == reading.id,
                            compared = comparison?.id == reading.id,
                            modifier = Modifier.weight(1f).fillMaxRowHeight(),
                        ) {
                            if (comparedId == reading.id) comparedId = core.id
                            onCpuSelected(reading.id)
                        }
                    }
                }
            }
        }
    }
}

private fun List<CpuSample>.forCore(id: Int): List<MetricPoint> = mapIndexed { index, sample ->
    MetricPoint(
        sample.timeMs,
        sample.cores.firstOrNull { it.id == id }?.usage,
        breakBefore = index > 0 && sample.timeMs - this[index - 1].timeMs > 5_000L,
    )
}

@Composable
private fun CpuCoreRow(
    cpu: CpuCore,
    selected: Boolean,
    compared: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val color by animateColorAsState(
        when {
            selected -> colors.primaryContainer
            compared -> colors.tertiaryContainer
            else -> colors.surfaceContainerHighest
        },
        label = "core selection",
    )
    val textColor by animateColorAsState(
        when {
            selected -> colors.onPrimaryContainer
            compared -> colors.onTertiaryContainer
            else -> colors.onSurface
        },
        label = "core label color",
    )
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier
            .clip(shape)
            .background(color)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.panel_cpu_core, cpu.id),
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val frequency = cpu.frequencyMHz?.let { stringResource(R.string.panel_mhz, it) }
            if (frequency != null || cpu.online == false) {
                Text(
                    frequency ?: stringResource(R.string.panel_cpu_offline),
                    style = MaterialTheme.typography.labelMedium,
                    color = textColor,
                )
            }
            Text(percentText(cpu.usage), style = MaterialTheme.typography.labelLarge, color = textColor)
        }
        if (cpu.usage != null) {
            val fraction by animateFloatAsState(cpu.usage / 100f, tween(300), label = "core utilization")
            val indicatorColor = if (compared) colors.tertiary else colors.primary
            Spacer(Modifier.fillMaxWidth().height(4.dp).drawBehind {
                val radius = CornerRadius(size.height / 2)
                drawRoundRect(textColor.copy(alpha = 0.15f), cornerRadius = radius)
                drawRoundRect(indicatorColor, size = Size(size.width * fraction.coerceIn(0f, 1f), size.height), cornerRadius = radius)
            })
        }
    }
}

@Composable
private fun FpsDetails(fps: FpsInteractor) {
    val stats by fps.stats.collectAsState()
    val history = stats.history
    val first = history.firstOrNull()?.timeMs ?: 0L
    val last = history.lastOrNull()?.timeMs ?: first
    val start = max(first, last - 120_000L)
    val sessionStart = stats.startedAtMs
    val intervals = remember(history) {
        history.map { point -> point.copy(value = point.value?.takeIf { it > 0f }?.let { 1_000f / it }) }
    }
    val recentRange = remember(history) {
        val reports = history.asReversed().takeWhile { last - it.timeMs <= 10_000 }
        val runStart = reports.indexOfFirst { it.breakBefore }
        val values = (if (runStart >= 0) reports.take(runStart + 1) else reports).mapNotNull { it.value }
        if (values.size >= 2) values.min() to values.max() else null
    }
    DetailCard {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DetailHeading(stringResource(R.string.panel_fps_history), Modifier.weight(1f))
            Text(
                ChartUnit.Fps.format(stats.current),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        PerformanceChart(
            history, ChartUnit.Fps, start, last, fpsCeiling(history),
            stringResource(R.string.panel_fps_waiting),
            elapsedFrom = sessionStart,
        )
        if (stats.current == null && history.isNotEmpty()) DetailNote(stringResource(R.string.panel_fps_waiting))
        if (history.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                val error = MaterialTheme.colorScheme.error
                Box(Modifier.size(8.dp).background(error, CircleShape))
                DetailNote(stringResource(R.string.panel_fps_drop_legend))
            }
        }
        if (stats.current != null && recentRange != null) {
            DetailNote(stringResource(R.string.panel_fps_recent_range, recentRange.first, recentRange.second))
        }
    }
    DetailCard {
        DetailHeading(stringResource(R.string.panel_fps_session))
        DetailReadings(
            stringResource(R.string.panel_average) to ChartUnit.Fps.format(stats.average),
            stringResource(R.string.panel_minimum) to ChartUnit.Fps.format(stats.minimum),
            stringResource(R.string.panel_maximum) to ChartUnit.Fps.format(stats.maximum),
            stringResource(R.string.panel_fps_dips) to (stats.minimum?.let { stats.drops.toString() } ?: "—"),
            stringResource(R.string.panel_fps_stability) to percentText(stats.stability?.toFloat()),
        )
    }
    DetailCard {
        DetailHeading(stringResource(R.string.panel_frame_interval))
        val maxInterval = intervals.maxOfOrNull { it.value ?: 0f } ?: 0f
        PerformanceChart(
            intervals, ChartUnit.Milliseconds, start, last,
            ceiling = (ceil(maxInterval / 8) * 8).coerceAtLeast(16f),
            emptyMessage = stringResource(R.string.panel_frame_interval_unavailable),
            elapsedFrom = sessionStart,
        )
        DetailNote(stringResource(R.string.panel_frame_interval_note))
    }
}

@Composable
private fun MemoryDetails(monitor: SessionPerformanceMonitor) {
    val memory by monitor.memory.collectAsState()
    val reading = memory.reading
    val context = LocalContext.current
    val formatBytes: (Long?) -> String = { bytes -> bytes?.let { Formatter.formatShortFileSize(context, it) } ?: "—" }
    val start = memory.startedAtMs ?: 0L
    val end = memory.history.lastOrNull()?.timeMs ?: start
    DetailCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DetailHeading(stringResource(R.string.panel_ram_history), Modifier.weight(1f))
            Text(
                percentText(reading?.percent),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        PerformanceChart(
            memory.history, ChartUnit.Percent, start, end, 100f,
            stringResource(R.string.panel_ram_unavailable),
        )
        DetailNote(stringResource(R.string.panel_ram_source))
    }
    DetailCard {
        DetailHeading(stringResource(R.string.panel_ram_current))
        DetailReadings(
            stringResource(R.string.panel_ram_used) to formatBytes(reading?.used),
            stringResource(R.string.panel_ram_available) to formatBytes(reading?.available),
            stringResource(R.string.panel_ram_total) to formatBytes(reading?.total),
            stringResource(R.string.panel_ram_peak) to percentText(memory.peakPercent),
        )
        if (reading?.lowMemory == true) {
            Text(
                stringResource(R.string.panel_ram_low),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun BatteryDetails(monitor: SessionPerformanceMonitor) {
    val stats by monitor.battery.collectAsState()
    val now by produceState(SystemClock.elapsedRealtime()) {
        while (isActive) {
            value = SystemClock.elapsedRealtime()
            delay(1_000)
        }
    }
    val start = stats.startedAtMs ?: now
    val reading = stats.current
    val currentLevel = reading?.level
    val lastPoint = stats.history.lastOrNull()
    DetailCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DetailHeading(stringResource(R.string.panel_battery_drain), Modifier.weight(1f))
            Text(
                stats.observedDrain?.let { stringResource(R.string.panel_battery_points, it) } ?: "—",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        DetailReadings(
            stringResource(R.string.panel_battery_start) to percentText(stats.startLevel?.toFloat()),
            stringResource(R.string.panel_current) to percentText(currentLevel?.toFloat()),
            stringResource(R.string.panel_duration) to elapsedText(now - start),
            stringResource(R.string.panel_battery_rate) to
                (stats.estimatedRate(now)?.let { stringResource(R.string.panel_battery_rate_value, it) } ?: "—"),
        )
        if (reading?.plugged == true) DetailNote(stringResource(R.string.panel_battery_plugged))
    }
    DetailCard {
        DetailHeading(stringResource(R.string.panel_battery_history))
        PerformanceChart(
            stats.history, ChartUnit.Percent, start, max(now, lastPoint?.timeMs ?: start), 100f,
            stringResource(R.string.panel_battery_waiting),
            stepped = true,
            extendToEnd = currentLevel != null,
        )
        DetailNote(stringResource(
            if (stats.hasExcludedPeriods) R.string.panel_battery_partial else R.string.panel_battery_discharge_note,
        ))
        DetailNote(stringResource(R.string.panel_battery_rate_note))
    }
}

@Composable
private fun DetailCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier.padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}

@Composable
private fun DetailHeading(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun DetailNote(note: String) {
    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailReadings(vararg readings: Pair<String, String>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 215.dp * LocalDensity.current.fontScale) 2 else 1
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
            maxItemsInEachRow = columns,
        ) {
            readings.forEach { (label, value) ->
                Column(
                    Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}
