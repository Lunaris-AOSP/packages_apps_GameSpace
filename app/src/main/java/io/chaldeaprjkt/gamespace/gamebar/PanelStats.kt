package io.chaldeaprjkt.gamespace.gamebar

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.chaldeaprjkt.gamespace.R
import io.chaldeaprjkt.gamespace.gamebar.fps.FpsInteractor
import java.io.File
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

private data class DeviceStats(val ramPercent: Int, val cpuMHz: Long?, val gpuMHz: Long?)

private fun clockMHz(path: String, divisor: Long): Long? = try {
    File(path).readText().trim().toLongOrNull()?.takeIf { it > 0 }?.div(divisor)
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
}

@Composable
internal fun LiveStats(interactor: FpsInteractor, showFps: Boolean) {
    val context = LocalContext.current
    val stats by produceState<DeviceStats?>(null, context) {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo()
        while (isActive) {
            value = withContext(Dispatchers.IO) {
                manager.getMemoryInfo(memory)
                DeviceStats(
                    ((1.0 - memory.availMem.toDouble() / memory.totalMem) * 100).roundToInt(),
                    clockMHz("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq", 1000),
                    clockMHz("/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq", 1000000)
                )
            }
            delay(2000)
        }
    }
    val frames by interactor.fpsHistory.collectAsState()
    val readings = mutableListOf<Pair<String, String>>()
    if (showFps) readings.add("FPS" to (frames.lastOrNull()?.roundToInt()?.toString() ?: "—"))
    stats?.cpuMHz?.let { readings.add("CPU 0" to stringResource(R.string.panel_mhz, it)) }
    stats?.gpuMHz?.let { readings.add("GPU" to stringResource(R.string.panel_mhz, it)) }
    readings.add("RAM" to (stats?.ramPercent?.let { "$it%" } ?: "—"))

    BoxWithConstraints(Modifier.fillMaxWidth().animateContentSize()) {
        val minCellWidth = 76.dp * LocalDensity.current.fontScale
        val columns = ((maxWidth + 6.dp) / (minCellWidth + 6.dp)).toInt().coerceIn(1, readings.size)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            readings.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { (label, value) -> StatCell(label, value, Modifier.weight(1f)) }
                }
            }
        }
    }
    if (showFps) FpsGraph(interactor = interactor)
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
