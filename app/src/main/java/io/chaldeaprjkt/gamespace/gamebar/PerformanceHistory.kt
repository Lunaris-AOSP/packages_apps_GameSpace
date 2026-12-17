package io.chaldeaprjkt.gamespace.gamebar

internal data class MetricPoint(
    val timeMs: Long,
    val value: Float?,
    val breakBefore: Boolean = false,
    val flagged: Boolean = false,
    val segment: Int = 0,
)

internal class SessionHistory<T>(private val timeOf: (T) -> Long) {
    private val points = ArrayList<T>(120)
    private var resolutionMs = 1_000L

    fun add(point: T) {
        val previous = points.lastOrNull()
        if (points.size > 1 && previous != null &&
            timeOf(previous) / resolutionMs == timeOf(point) / resolutionMs
        ) {
            points[points.lastIndex] = point
        } else {
            points.add(point)
        }
        while (points.size >= 120) {
            resolutionMs *= 2
            var next = 1
            for (index in 1..points.lastIndex) {
                val reading = points[index]
                if (next > 1 && timeOf(points[next - 1]) / resolutionMs == timeOf(reading) / resolutionMs) {
                    points[next - 1] = reading
                } else {
                    points[next++] = reading
                }
            }
            points.subList(next, points.size).clear()
        }
    }

    fun snapshot(): List<T> = points.toList()
}

internal data class BatteryReading(val level: Int?, val temperatureC: Float?, val plugged: Boolean?)

internal data class BatteryStats(
    val startedAtMs: Long? = null,
    val startLevel: Int? = null,
    val current: BatteryReading? = null,
    val observedDrain: Int? = null,
    val hasExcludedPeriods: Boolean = false,
    val unpluggedSinceMs: Long? = null,
    val unpluggedDrain: Int = 0,
    val peakTemperatureC: Float? = null,
    val history: List<MetricPoint> = emptyList(),
) {
    fun estimatedRate(now: Long): Float? {
        val elapsed = now - (unpluggedSinceMs ?: return null)
        if (elapsed < 600_000L || unpluggedDrain < 2) return null
        return unpluggedDrain * 3_600_000f / elapsed
    }
}

internal class BatterySession(private val startedAtMs: Long) {
    private val history = SessionHistory<MetricPoint> { it.timeMs - startedAtMs }
    private var stats = BatteryStats(startedAtMs = startedAtMs)
    private var lowLevel: Int? = null
    private var segment = 0

    fun onPowerConnected(): BatteryStats = powerChanged(plugged = true)

    fun onPowerDisconnected(): BatteryStats = powerChanged(plugged = false)

    private fun powerChanged(plugged: Boolean): BatteryStats {
        lowLevel = null
        stats = stats.copy(
            current = stats.current?.copy(plugged = plugged),
            hasExcludedPeriods = true,
            unpluggedSinceMs = null,
            unpluggedDrain = 0,
        )
        return stats
    }

    fun record(reading: BatteryReading, now: Long, atStart: Boolean = false): BatteryStats {
        val previous = stats.current
        val level = reading.level
        val unpluggedLevel = level.takeIf { reading.plugged == false }
        val previousLow = lowLevel
        val drop = if (unpluggedLevel != null && previousLow != null) {
            (previousLow - unpluggedLevel).coerceAtLeast(0)
        } else 0
        lowLevel = unpluggedLevel?.let { minOf(previousLow ?: it, it) }
        val unplugged = unpluggedLevel != null
        val unpluggedSince = if (unplugged) stats.unpluggedSinceMs ?: now else null
        val previousDrain = stats.observedDrain
        val measuredDrain = if (unplugged && (previousLow != null || atStart)) (previousDrain ?: 0) + drop else previousDrain
        val changedLevel = previous == null || level != previous.level || reading.plugged != previous.plugged
        if (changedLevel) {
            if (previous?.level == null) segment++
            history.add(MetricPoint(now, level?.toFloat(), segment = segment))
        }
        stats = BatteryStats(
            startedAtMs = startedAtMs,
            startLevel = if (atStart) level else stats.startLevel,
            current = reading,
            observedDrain = measuredDrain,
            hasExcludedPeriods = stats.hasExcludedPeriods || !unplugged || (previous == null && !atStart),
            unpluggedSinceMs = unpluggedSince,
            unpluggedDrain = if (unplugged) stats.unpluggedDrain + drop else 0,
            peakTemperatureC = listOfNotNull(stats.peakTemperatureC, reading.temperatureC).maxOrNull(),
            history = if (changedLevel) history.snapshot() else stats.history,
        )
        return stats
    }
}
