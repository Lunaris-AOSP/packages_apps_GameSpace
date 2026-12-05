package io.chaldeaprjkt.gamespace.gamebar

import android.app.ActivityManager
import android.content.Context
import android.os.HardwarePropertiesManager
import java.io.File
import java.io.IOException

internal data class CpuCore(
    val id: Int,
    val online: Boolean?,
    val usage: Float?,
    val frequencyMHz: Long?,
)

internal data class CpuCounters(val active: Long, val total: Long) {
    fun usageSince(previous: CpuCounters?): Float? {
        if (previous == null) return null
        val elapsed = total - previous.total
        val busy = active - previous.active
        return if (elapsed > 0 && busy in 0..elapsed) busy * 100f / elapsed else null
    }
}

internal data class MemoryReading(val total: Long, val available: Long, val lowMemory: Boolean) {
    val used get() = total - available
    val percent get() = used * 100f / total
}

internal class DevicePerformanceSource(context: Context) {
    private val activityManager = context.getSystemService(ActivityManager::class.java)
    private val hardware = context.getSystemService(HardwarePropertiesManager::class.java)
    private val memory = ActivityManager.MemoryInfo()
    private var procAccessible = true
    private var hardwareAllowed = true
    private var previousCounters = emptyMap<Int, CpuCounters>()
    private var previousFromProc = false
    private val coreIds = sortedSetOf<Int>()
    private val cpuRoot = File("/sys/devices/system/cpu")
    private val procStat = File("/proc/stat")
    private val onlineFile = File(cpuRoot, "online")
    private val gpuClock = File("/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq")
    private val policyClocks = mutableMapOf<Int, File>()
    private val coreClocks = mutableMapOf<Int, File>()

    init {
        coreIds.addAll(parseCpuList(File(cpuRoot, "present").readValue().orEmpty()))
        if (coreIds.isEmpty()) {
            cpuRoot.list()?.mapNotNullTo(coreIds) { name ->
                name.takeIf { it.startsWith("cpu") }?.drop(3)?.toIntOrNull()
            }
        }
        File(cpuRoot, "cpufreq").listFiles()?.forEach { policy ->
            if (policy.name.startsWith("policy")) {
                val clock = File(policy, "scaling_cur_freq")
                parseCpuList(File(policy, "related_cpus").readValue().orEmpty()).forEach { id ->
                    policyClocks[id] = clock
                }
            }
        }
    }

    fun readCpu(afterInterruption: Boolean): List<CpuCore> {
        val online = onlineFile.readValue()?.let(::parseCpuList)?.takeIf { it.isNotEmpty() }
        val proc = if (procAccessible) readProcCounters() else null
        val counters = proc ?: readHardwareCounters()
        val previous = if (!afterInterruption && previousFromProc == (proc != null)) previousCounters else emptyMap()
        previousFromProc = proc != null
        previousCounters = if (online == null) counters else counters.filterKeys { it in online }
        coreIds.addAll(counters.keys)
        if (online != null) coreIds.addAll(online)
        val frequencies = mutableMapOf<File, Long?>()
        return coreIds.map { id ->
            val isOnline = online?.contains(id) ?: true.takeIf { id in counters }
            val frequency = if (isOnline == false) null else {
                val clock = policyClocks[id] ?: coreClocks.getOrPut(id) {
                    File(cpuRoot, "cpu$id/cpufreq/scaling_cur_freq")
                }
                if (clock !in frequencies) frequencies[clock] = clock.rateMHz(1_000)
                frequencies[clock] ?: policyClocks[id]?.let {
                    coreClocks.getOrPut(id) { File(cpuRoot, "cpu$id/cpufreq/scaling_cur_freq") }.rateMHz(1_000)
                }
            }
            CpuCore(
                id = id,
                online = if (frequency != null && isOnline == null) true else isOnline,
                usage = if (isOnline == false) null else counters[id]?.usageSince(previous[id]),
                frequencyMHz = frequency,
            )
        }
    }

    fun readMemory(): MemoryReading? = runCatching {
        activityManager?.getMemoryInfo(memory)
        memory.totalMem.takeIf { it > 0 }?.let { total ->
            MemoryReading(total, memory.availMem.coerceIn(0, total), memory.lowMemory)
        }
    }.getOrNull()

    fun readGpu(): Long? = gpuClock.rateMHz(1_000_000)

    private fun readProcCounters(): Map<Int, CpuCounters>? = try {
        procStat.useLines { lines ->
            lines.takeWhile { it.startsWith("cpu") }
                .mapNotNull(::parseCpuCounters)
                .toMap()
                .takeIf { it.isNotEmpty() }
        }
    } catch (_: IOException) {
        procAccessible = false
        null
    } catch (_: SecurityException) {
        procAccessible = false
        null
    }

    private fun readHardwareCounters(): Map<Int, CpuCounters> {
        if (!hardwareAllowed) return emptyMap()
        return try {
            buildMap {
                hardware?.cpuUsages?.forEachIndexed { id, cpu ->
                    if (cpu != null && cpu.active in 0..cpu.total) {
                        put(id, CpuCounters(cpu.active, cpu.total))
                    }
                }
            }
        } catch (_: SecurityException) {
            hardwareAllowed = false
            emptyMap()
        } catch (_: RuntimeException) {
            emptyMap()
        }
    }

    private fun File.rateMHz(divisor: Long): Long? = readValue()?.toLongOrNull()
        ?.takeIf { it >= divisor / 2 }?.let { (it + divisor / 2) / divisor }

    private fun File.readValue(): String? = try {
        bufferedReader(bufferSize = 256).use { it.readLine()?.trim() }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}

private val cpuListSeparator = Regex("[,\\s]+")
private val counterSeparator = Regex("\\s+")

internal fun parseCpuList(value: String): Set<Int> = buildSet {
    value.trim().split(cpuListSeparator).forEach { item ->
        val start = item.substringBefore('-').toIntOrNull() ?: return@forEach
        val end = item.substringAfter('-', item).toIntOrNull() ?: return@forEach
        if (start in 0..4095 && end in start..4095) addAll(start..end)
    }
}

internal fun parseCpuCounters(line: String): Pair<Int, CpuCounters>? {
    val parts = line.trimEnd().split(counterSeparator, limit = 10)
    val id = parts.firstOrNull()?.takeIf { it.startsWith("cpu") }
        ?.substring(3)?.toIntOrNull() ?: return null
    if (parts.size < 5) return null
    var total = 0L
    var idle = 0L
    for (index in 1..minOf(8, parts.lastIndex)) {
        val value = parts[index].toLongOrNull()?.takeIf { it >= 0 } ?: return null
        total += value
        if (index == 4 || index == 5) idle += value
    }
    return id to CpuCounters(total - idle, total)
}
