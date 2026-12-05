package io.chaldeaprjkt.gamespace.gamebar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

internal data class CpuSample(val timeMs: Long, val cores: List<CpuCore>)
internal data class GpuReading(val frequencyMHz: Long?)

internal data class MemoryStats(
    val reading: MemoryReading? = null,
    val startedAtMs: Long? = null,
    val peakPercent: Float? = null,
    val history: List<MetricPoint> = emptyList(),
)

internal class SessionPerformanceMonitor(private val context: Context) {
    private val _cpu = MutableStateFlow<List<CpuSample>>(emptyList())
    val cpu = _cpu.asStateFlow()
    private val _memory = MutableStateFlow(MemoryStats())
    val memory = _memory.asStateFlow()
    private val _battery = MutableStateFlow(BatteryStats())
    val battery = _battery.asStateFlow()
    private val _gpu = MutableStateFlow<GpuReading?>(null)
    val gpu = _gpu.asStateFlow()

    private var sampling: Job? = null
    private var batteryReceiver: BroadcastReceiver? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    var panelVisible = false
        set(value) {
            val opened = value && !field
            field = value
            if (!value && _gpu.value != null) _gpu.value = GpuReading(null)
            if (opened) wake.trySend(Unit)
        }

    fun start() {
        stop()
        val start = SystemClock.elapsedRealtime()
        val batterySession = BatterySession(start)
        var lastBatterySequence = -1
        var lastLevelSequence = -1
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (batteryReceiver !== this || isInitialStickyBroadcast) return
                val sequence = intent.getIntExtra(BatteryManager.EXTRA_SEQUENCE, -1)
                if (sequence >= 0 && sequence < lastBatterySequence) return
                if (sequence >= 0) lastBatterySequence = sequence
                when (intent.action) {
                    Intent.ACTION_BATTERY_CHANGED -> {
                        lastLevelSequence = sequence
                        _battery.value = batterySession.record(intent.toBatteryReading(), SystemClock.elapsedRealtime())
                    }
                    Intent.ACTION_POWER_CONNECTED -> _battery.value = batterySession.onPowerConnected()
                    Intent.ACTION_POWER_DISCONNECTED -> {
                        if (sequence < 0 || sequence != lastLevelSequence) {
                            _battery.value = batterySession.onPowerDisconnected()
                        }
                    }
                }
            }
        }
        _battery.value = BatteryStats(startedAtMs = start)
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        val initial = runCatching {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        }
        if (initial.isSuccess) batteryReceiver = receiver
        initial.getOrNull()?.let {
            lastBatterySequence = it.getIntExtra(BatteryManager.EXTRA_SEQUENCE, -1)
            lastLevelSequence = lastBatterySequence
            _battery.value = batterySession.record(it.toBatteryReading(), start, atStart = true)
        }

        val memoryHistory = SessionHistory<MetricPoint> { it.timeMs - start }
        val cpuHistory = ArrayDeque<CpuSample>(61)
        sampling = CoroutineScope(Dispatchers.Main.immediate).launch {
            val source = withContext(Dispatchers.IO) { DevicePerformanceSource(context) }
            var nextMemorySample = start
            var previousCpuSample = start
            var memorySegment = 0
            while (isActive) {
                val tick = SystemClock.elapsedRealtime()
                val visible = panelVisible
                val sampleMemory = tick >= nextMemorySample
                val interrupted = tick - previousCpuSample > 5_000L
                val (cores, memoryReading, gpuClock) = withContext(Dispatchers.IO) {
                    Triple(
                        source.readCpu(interrupted),
                        if (sampleMemory) source.readMemory() else null,
                        if (visible) source.readGpu() else null,
                    )
                }
                previousCpuSample = tick
                val now = SystemClock.elapsedRealtime()
                while (cpuHistory.isNotEmpty() && now - cpuHistory.first().timeMs > 120_000L) {
                    cpuHistory.removeFirst()
                }
                if (cores.isNotEmpty() || _cpu.value.isEmpty() || _cpu.value.last().cores.isNotEmpty()) {
                    cpuHistory.addLast(CpuSample(now, cores))
                    _cpu.value = cpuHistory.toList()
                }
                if (sampleMemory) {
                    val percent = memoryReading?.percent
                    val peak = _memory.value.peakPercent
                    if (tick - nextMemorySample > 4_000L || percent == null) memorySegment++
                    memoryHistory.add(MetricPoint(now, percent, segment = memorySegment))
                    _memory.value = MemoryStats(
                        reading = memoryReading,
                        startedAtMs = start,
                        peakPercent = if (percent == null) peak else maxOf(peak ?: percent, percent),
                        history = memoryHistory.snapshot(),
                    )
                    nextMemorySample = tick + 4_000L
                }
                if (visible && panelVisible && (gpuClock != null || _gpu.value != null)) {
                    _gpu.value = GpuReading(gpuClock)
                }
                withTimeoutOrNull((tick + 2_000L - SystemClock.elapsedRealtime()).coerceAtLeast(100L)) {
                    wake.receive()
                }
            }
        }
    }

    fun stop() {
        sampling?.cancel()
        sampling = null
        batteryReceiver?.let { runCatching { context.unregisterReceiver(it) } }
        batteryReceiver = null
        panelVisible = false
        _cpu.value = emptyList()
        _memory.value = MemoryStats()
        _battery.value = BatteryStats()
        _gpu.value = null
    }

    private fun Intent.toBatteryReading(): BatteryReading {
        val level = getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = getIntExtra(BatteryManager.EXTRA_SCALE, 0)
        val present = getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)
        return BatteryReading(
            level = if (present && scale > 0 && level in 0..scale) (level * 100f / scale).roundToInt() else null,
            temperatureC = if (present && hasExtra(BatteryManager.EXTRA_TEMPERATURE)) {
                getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
            } else null,
            plugged = getIntExtra(BatteryManager.EXTRA_PLUGGED, -1).takeIf { it >= 0 }?.let { it != 0 },
        )
    }
}
