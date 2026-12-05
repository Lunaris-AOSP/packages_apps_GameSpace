package io.chaldeaprjkt.gamespace.gamebar

import android.text.format.DateUtils
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.chaldeaprjkt.gamespace.R
import io.chaldeaprjkt.gamespace.gamebar.fps.FpsStats
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal enum class ChartUnit {
    Percent, Fps, Milliseconds;

    @Composable
    fun format(value: Float?): String = when (this) {
        Percent -> percentText(value)
        Fps -> value?.let { stringResource(R.string.panel_fps_value, it) } ?: "—"
        Milliseconds -> value?.let { intervalText(it) } ?: "—"
    }
}

@Composable
internal fun intervalText(value: Float?): String =
    value?.let { stringResource(R.string.panel_frame_interval_value, it) } ?: "—"

internal fun elapsedText(milliseconds: Long): String =
    DateUtils.formatElapsedTime(milliseconds.coerceAtLeast(0) / 1_000)

internal fun fpsCeiling(history: List<MetricPoint>): Float {
    val maximum = history.maxOfOrNull { it.value ?: 0f } ?: 0f
    return (ceil(maximum / 15) * 15).coerceAtLeast(30f)
}

@Composable
internal fun CompactFpsChart(stats: FpsStats, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val latest = stats.history.lastOrNull()?.timeMs ?: 0L
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            if (stats.history.isNotEmpty()) {
                ChartPlot(
                    primary = stats.history,
                    secondary = emptyList(),
                    startMs = maxOf(stats.history.first().timeMs, latest - 120_000L),
                    endMs = latest,
                    ceiling = fpsCeiling(stats.history),
                    stepped = false,
                    selectedTime = null,
                    modifier = Modifier.fillMaxWidth().height(33.dp),
                )
            }
            val summary = if (stats.minimum != null && stats.average != null && stats.maximum != null) {
                stringResource(R.string.fps_stats, stats.minimum.roundToInt(), stats.average.roundToInt(), stats.maximum.roundToInt())
            } else {
                stringResource(R.string.panel_fps_waiting)
            }
            Text(summary, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun PerformanceChart(
    primary: List<MetricPoint>,
    unit: ChartUnit,
    startMs: Long,
    endMs: Long,
    ceiling: Float,
    emptyMessage: String,
    elapsedFrom: Long = startMs,
    secondary: List<MetricPoint> = emptyList(),
    primaryLabel: String? = null,
    secondaryLabel: String? = null,
    stepped: Boolean = false,
    extendToEnd: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    var selectedTime by remember { mutableStateOf<Long?>(null) }
    val span = (endMs - startMs).coerceAtLeast(1L)
    val times = remember(primary, secondary, startMs, endMs) {
        sequenceOf(primary, secondary).flatMap { it.asSequence() }
            .filter { it.value != null && it.timeMs in startMs..endMs }
            .map { it.timeMs }
            .distinct()
            .sorted()
            .toList()
    }
    val selected = selectedTime?.takeIf { times.binarySearch(it) >= 0 }

    if (primaryLabel != null && secondaryLabel != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(primaryLabel, color = colors.primary, style = MaterialTheme.typography.labelLarge)
            Text(secondaryLabel, color = colors.tertiary, style = MaterialTheme.typography.labelLarge)
        }
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(
                Modifier.height(112.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                Text(unit.format(ceiling), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                Text(unit.format(0f), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            Column(Modifier.weight(1f)) {
                val plotModifier = Modifier.fillMaxWidth().height(112.dp)
                if (times.isNotEmpty()) {
                    val previousLabel = stringResource(R.string.panel_chart_previous_sample)
                    val nextLabel = stringResource(R.string.panel_chart_next_sample)
                    val chartDescription = stringResource(R.string.panel_chart_readings)
                    val latestSelection by rememberUpdatedState<(Float) -> Unit> { fraction ->
                        val time = startMs + (span * fraction).roundToLong()
                        val closest = times.minByOrNull { abs(it - time) }
                        selectedTime = closest?.takeUnless { it == selectedTime }
                    }
                    ChartPlot(
                        primary, secondary, startMs, endMs, ceiling, stepped, selected,
                        modifier = plotModifier
                            .semantics {
                                contentDescription = chartDescription
                                customActions = listOf(
                                    CustomAccessibilityAction(previousLabel) {
                                        val previous = if (selected == null) times.last() else times.lastOrNull { it < selected }
                                        if (previous != null) selectedTime = previous
                                        previous != null
                                    },
                                    CustomAccessibilityAction(nextLabel) {
                                        val next = if (selected == null) times.first() else times.firstOrNull { it > selected }
                                        if (next != null) selectedTime = next
                                        next != null
                                    },
                                )
                            }
                            .pointerInput(Unit) {
                                detectTapGestures {
                                    val inset = 4.dp.toPx().coerceAtMost(size.width / 2f)
                                    val width = (size.width - 2 * inset).coerceAtLeast(1f)
                                    latestSelection(((it.x - inset) / width).coerceIn(0f, 1f))
                                }
                            },
                        extendToEnd = extendToEnd,
                    )
                } else {
                    Box(plotModifier, contentAlignment = Alignment.Center) {
                        Text(emptyMessage, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(elapsedText(startMs - elapsedFrom), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    Text(elapsedText(endMs - elapsedFrom), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
            }
        }
    }
    if (selected != null) {
        val first = unit.format(primary.firstOrNull { it.timeMs == selected }?.value)
        val value = if (secondaryLabel != null) {
            val second = unit.format(secondary.firstOrNull { it.timeMs == selected }?.value)
            stringResource(R.string.panel_chart_comparison, first, second)
        } else first
        Text(
            stringResource(R.string.panel_chart_sample, elapsedText(selected - elapsedFrom), value),
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurface,
        )
    }
}

private class ChartPaths(
    val line: Path,
    val areas: Path,
    val flagged: List<Offset>,
    val points: List<Offset>,
    val tail: ChartTail?,
)

private data class ChartTail(
    val from: Offset,
    val to: Offset,
    val fromMs: Long,
    val toMs: Long,
    val flagged: Boolean,
)

@Composable
private fun ChartPlot(
    primary: List<MetricPoint>,
    secondary: List<MetricPoint>,
    startMs: Long,
    endMs: Long,
    ceiling: Float,
    stepped: Boolean,
    selectedTime: Long?,
    modifier: Modifier,
    extendToEnd: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val newest = if (stepped) null else primary.lastOrNull { it.value != null }?.timeMs
    val timeOrigin = remember { startMs }
    val drawnTime by animateFloatAsState(
        targetValue = newest?.let { (it - timeOrigin).toFloat() } ?: 0f,
        animationSpec = tween(220),
        label = "chart sample",
    )
    val cursor by rememberUpdatedState(selectedTime)
    Spacer(modifier.drawWithCache {
        val inset = 4.dp.toPx().coerceAtMost(size.width / 2)
        val bottom = size.height - inset
        val span = (endMs - startMs).coerceAtLeast(1L)
        val xOf: (Long) -> Float = { time ->
            inset + (size.width - 2 * inset) * if (endMs == startMs) 0.5f else (time - startMs).toFloat() / span
        }
        val yOf: (Float) -> Float = { value ->
            bottom - (bottom - inset) * (value / ceiling).coerceIn(0f, 1f)
        }
        val first = chartPaths(primary, startMs, endMs, bottom, stepped, newest, extendToEnd, xOf, yOf)
        val second = chartPaths(secondary, startMs, endMs, bottom, stepped, null, false, xOf, yOf)
        val grid = colors.outlineVariant.copy(alpha = 0.65f)
        val shade = Brush.verticalGradient(listOf(colors.primary.copy(alpha = 0.23f), Color.Transparent))
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val dot = 2.4.dp.toPx()
        val tailFill = Path()
        onDrawBehind {
            for (step in 0..4) {
                val y = inset + (bottom - inset) * step / 4
                drawLine(grid, Offset(inset, y), Offset(size.width - inset, y), 1.dp.toPx())
            }
            drawPath(first.areas, shade)
            drawPath(first.line, colors.primary, style = stroke)
            first.tail?.let { (from, to, fromMs, toMs, flagged) ->
                val progress = ((drawnTime - (fromMs - timeOrigin)) / (toMs - fromMs)).coerceIn(0f, 1f)
                val point = from + (to - from) * progress
                tailFill.rewind()
                tailFill.moveTo(from.x, bottom)
                tailFill.lineTo(from.x, from.y)
                tailFill.lineTo(point.x, point.y)
                tailFill.lineTo(point.x, bottom)
                tailFill.close()
                drawPath(tailFill, shade)
                drawLine(colors.primary, from, point, stroke.width, StrokeCap.Round)
                drawCircle(if (flagged) colors.error else colors.primary, if (flagged) 3.7.dp.toPx() else dot, point)
            }
            drawPath(second.line, colors.tertiary, style = stroke)
            first.points.forEach { drawCircle(colors.primary, dot, it) }
            second.points.forEach { drawCircle(colors.tertiary, dot, it) }
            first.flagged.forEach { drawCircle(colors.error, 3.7.dp.toPx(), it) }
            cursor?.takeIf { it in startMs..endMs }?.let { time ->
                val x = xOf(time)
                drawLine(colors.onSurfaceVariant, Offset(x, inset), Offset(x, bottom), 1.dp.toPx())
            }
        }
    })
}

private fun chartPaths(
    samples: List<MetricPoint>,
    startMs: Long,
    endMs: Long,
    bottom: Float,
    stepped: Boolean,
    animatedTime: Long?,
    extendToEnd: Boolean,
    xOf: (Long) -> Float,
    yOf: (Float) -> Float,
): ChartPaths {
    val line = Path()
    val area = Path()
    val markers = mutableListOf<Offset>()
    val dots = mutableListOf<Offset>()
    var tail: ChartTail? = null
    var last: Offset? = null
    var lastMs = startMs
    var connected = false
    var segment = 0
    fun finishSegment() {
        last?.let {
            area.lineTo(it.x, bottom)
            area.close()
            if (!connected && tail?.from != it) dots.add(it)
        }
        last = null
        connected = false
    }
    for (sample in samples) {
        if (sample.timeMs !in startMs..endMs) continue
        if (sample.value == null || sample.breakBefore || segment != sample.segment) finishSegment()
        segment = sample.segment
        val value = sample.value ?: continue
        val point = Offset(xOf(sample.timeMs), yOf(value))
        val previous = last
        if (previous == null) {
            line.moveTo(point.x, point.y)
            area.moveTo(point.x, bottom)
        } else {
            if (sample.timeMs == animatedTime && sample.timeMs > lastMs) {
                tail = ChartTail(previous, point, lastMs, sample.timeMs, sample.flagged)
                continue
            }
            if (stepped) {
                line.lineTo(point.x, previous.y)
                area.lineTo(point.x, previous.y)
            }
            line.lineTo(point.x, point.y)
            connected = true
        }
        area.lineTo(point.x, point.y)
        if (sample.flagged) markers.add(point)
        last = point
        lastMs = sample.timeMs
    }
    val latest = last
    if (extendToEnd && latest != null && lastMs < endMs) {
        val end = xOf(endMs)
        line.lineTo(end, latest.y)
        area.lineTo(end, latest.y)
        last = Offset(end, latest.y)
        connected = true
    }
    finishSegment()
    if (latest != null && tail == null && dots.lastOrNull() != latest) dots.add(latest)
    return ChartPaths(line, area, markers, dots, tail)
}
