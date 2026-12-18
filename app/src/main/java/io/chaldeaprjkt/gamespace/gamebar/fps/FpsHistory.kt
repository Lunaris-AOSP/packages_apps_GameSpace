package io.chaldeaprjkt.gamespace.gamebar.fps

import io.chaldeaprjkt.gamespace.gamebar.MetricPoint

internal data class FpsStats(
    val startedAtMs: Long = 0L,
    val current: Float? = null,
    val minimum: Float? = null,
    val average: Float? = null,
    val maximum: Float? = null,
    val drops: Int = 0,
    val stability: Int? = null,
    val history: List<MetricPoint> = emptyList(),
)

internal class FpsHistory(startedAtMs: Long) {
    private val points = ArrayDeque<MetricPoint>(241)
    private val recent = ArrayDeque<Float>(5)
    private var count = 0L
    private var sum = 0.0
    private val histogram = IntArray(FpsStability.MAX_FPS + 1)
    var stats = FpsStats(startedAtMs = startedAtMs)
        private set

    fun record(fps: Float, now: Long): FpsStats {
        val contiguous = stats.current != null && now - points.last().timeMs <= STALE_AFTER_MS
        if (!contiguous) recent.clear()
        val baseline = if (recent.size >= 3) recent.average() else 0.0
        val drop = baseline - fps >= 5 && fps <= baseline * 0.8
        if (recent.size == 5) recent.removeFirst()
        recent.addLast(fps)
        while (points.isNotEmpty() && (points.size >= 241 || now - points.first().timeMs > 120_000L)) {
            points.removeFirst()
        }
        points.addLast(MetricPoint(now, fps, breakBefore = !contiguous, flagged = drop))
        // Idle reports stay in the graph but don't count towards the session stats
        val active = fps > 0f
        if (active) {
            count++
            sum += fps
            FpsStability.add(histogram, fps)
        }
        stats = stats.copy(
            current = fps,
            minimum = if (active) minOf(stats.minimum ?: fps, fps) else stats.minimum,
            average = if (count > 0) (sum / count).toFloat() else null,
            maximum = if (active) maxOf(stats.maximum ?: fps, fps) else stats.maximum,
            drops = stats.drops + if (drop) 1 else 0,
            stability = FpsStability.percent(histogram),
            history = points.toList(),
        )
        return stats
    }

    fun interrupt(): FpsStats {
        recent.clear()
        stats = stats.copy(current = null)
        return stats
    }

    companion object {
        const val STALE_AFTER_MS = 4_000L
    }
}
