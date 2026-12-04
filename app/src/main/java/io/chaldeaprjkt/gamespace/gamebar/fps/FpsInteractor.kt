/*
 * Copyright (C) 2025 AxionOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.chaldeaprjkt.gamespace.gamebar.fps

import android.app.ActivityTaskManager
import android.content.Context
import android.os.SystemClock
import android.view.WindowManager
import android.window.TaskFpsCallback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FpsInteractor @Inject constructor(private val context: Context) {

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val taskManager = ActivityTaskManager.getService()

    private val _fpsHistory = MutableStateFlow<List<Float>>(emptyList())
    val fpsHistory: StateFlow<List<Float>> get() = _fpsHistory

    private val _dynamicMaxFps = MutableStateFlow(60f)
    val dynamicMaxFps: StateFlow<Float> get() = _dynamicMaxFps

    val maxRefreshRate: Float by lazy {
        wm.defaultDisplay?.mode?.refreshRate ?: 60f
    }

    private var callback: TaskFpsCallback? = null

    fun start() {
        dispose()
        val taskId = taskManager?.focusedRootTaskInfo?.taskId ?: return
        val listener = object : TaskFpsCallback() {
            private var lastSampleMs = 0L

            override fun onFpsReported(fps: Float) {
                val now = SystemClock.elapsedRealtime()
                if (callback !== this || !fps.isFinite() || fps < 0f || now - lastSampleMs < 1000) return
                lastSampleMs = now
                val history = _fpsHistory.value
                val smoothed = (history.lastOrNull() ?: fps) * 0.75f + fps * 0.25f
                val samples = history.takeLast(99) + smoothed
                _dynamicMaxFps.value = samples.maxOrNull()?.coerceAtLeast(15f) ?: 60f
                _fpsHistory.value = samples
            }
        }
        wm.registerTaskFpsCallback(taskId, context.mainExecutor, listener)
        callback = listener
    }

    fun dispose() {
        callback?.let { wm.unregisterTaskFpsCallback(it) }
        callback = null
        _fpsHistory.value = emptyList()
        _dynamicMaxFps.value = 60f
    }
}
