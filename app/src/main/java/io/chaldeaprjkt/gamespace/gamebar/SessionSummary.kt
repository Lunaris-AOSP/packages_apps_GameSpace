/*
 * SPDX-FileCopyrightText: crDroid Android Project
 * SPDX-License-Identifier: Apache-2.0
 */
package io.chaldeaprjkt.gamespace.gamebar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.os.SystemClock
import io.chaldeaprjkt.gamespace.R
import io.chaldeaprjkt.gamespace.gamebar.fps.FpsStats
import java.util.Locale
import kotlin.math.roundToInt

internal class SessionSummary(private val context: Context) {

    private val nm = context.getSystemService(NotificationManager::class.java)

    private var packageName: String? = null
    private var startTime = 0L

    fun start(packageName: String) {
        this.packageName = packageName
        startTime = SystemClock.elapsedRealtime()
    }

    fun finish(fps: FpsStats, battery: BatteryStats, show: Boolean) {
        val pkg = packageName ?: return
        packageName = null
        val playedMs = SystemClock.elapsedRealtime() - startTime
        if (!show || playedMs < MIN_SESSION_MS) return

        val played = context.getString(R.string.session_summary_played, formatDuration(playedMs))
        val lines = buildList {
            add(played)
            if (fps.average != null && fps.minimum != null && fps.maximum != null) {
                add(context.getString(
                    R.string.session_summary_fps,
                    fps.average.roundToInt(), fps.minimum.roundToInt(), fps.maximum.roundToInt(),
                ))
            }
            fps.stability?.let { add(context.getString(R.string.session_summary_stability, it)) }
            if (!battery.hasExcludedPeriods && battery.observedDrain != null) {
                add(context.getString(R.string.session_summary_battery, battery.observedDrain))
            }
            battery.peakTemperatureC?.let {
                add(context.getString(R.string.session_summary_temperature, it.roundToInt()))
            }
        }
        post(pkg, played, lines.joinToString("\n"))
    }

    private fun formatDuration(ms: Long): String {
        val minutes = ms / 60_000
        val measures = buildList {
            if (minutes >= 60) add(Measure(minutes / 60, MeasureUnit.HOUR))
            if (minutes % 60 > 0 || minutes < 60) add(Measure(minutes % 60, MeasureUnit.MINUTE))
        }
        return MeasureFormat.getInstance(Locale.getDefault(), MeasureFormat.FormatWidth.SHORT)
            .formatMeasures(*measures.toTypedArray())
    }

    private fun post(pkg: String, summary: String, details: String) {
        val title = runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.session_summary_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.materialsymbols_ic_sports_esports_rounded_filled)
            .setContentTitle(context.getString(R.string.session_summary_title, title))
            .setContentText(summary)
            .setStyle(Notification.BigTextStyle().bigText(details))
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIFICATION_ID, notification)
    }

    private companion object {
        const val CHANNEL_ID = "session_summary"
        const val NOTIFICATION_ID = 1
        const val MIN_SESSION_MS = 60_000L
    }
}
