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
import android.app.TaskStackListener
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import android.window.TaskFpsCallback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class FpsInteractor(private val context: Context) {

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val taskManager = ActivityTaskManager.getInstance()
    private val handler = Handler(Looper.getMainLooper())
    private val _stats = MutableStateFlow(FpsStats())
    internal val stats = _stats.asStateFlow()
    private val _current = MutableStateFlow<Float?>(null)
    internal val current = _current.asStateFlow()

    private var history: FpsHistory? = null
    private var pendingTaskCheck = false
    private val checkTask = Runnable {
        pendingTaskCheck = false
        updateTask()
    }
    private val taskListener = object : TaskStackListener() {
        override fun onTaskStackChanged() {
            handler.post {
                if (enabled && !pendingTaskCheck) {
                    pendingTaskCheck = true
                    handler.postDelayed(checkTask, 150)
                }
            }
        }
    }
    private val expire = Runnable {
        clearCurrent()
        updateTask()
    }
    private var listeningForTasks = false
    private var packageName: String? = null
    private var enabled = false
    private var trackedTaskId: Int? = null

    private var callback: TaskFpsCallback? = null

    fun startSession(packageName: String, enabled: Boolean) {
        dispose()
        this.packageName = packageName
        history = FpsHistory(SystemClock.elapsedRealtime())
        setEnabled(enabled)
    }

    fun setEnabled(enabled: Boolean) {
        if (packageName == null || this.enabled == enabled) return
        this.enabled = enabled
        if (enabled) {
            listeningForTasks = runCatching { taskManager.registerTaskStackListener(taskListener) }.isSuccess
            updateTask()
            if (callback == null) {
                pendingTaskCheck = true
                handler.postDelayed(checkTask, 500)
            }
        } else {
            if (listeningForTasks) runCatching { taskManager.unregisterTaskStackListener(taskListener) }
            listeningForTasks = false
            handler.removeCallbacks(checkTask)
            pendingTaskCheck = false
            unregisterCallback()
        }
    }

    private fun updateTask() {
        val target = packageName?.takeIf { enabled } ?: return
        val taskId = runCatching {
            taskManager.getTasks(12).firstOrNull { task ->
                (task.isVisible || task.isVisibleRequested) &&
                    (task.topActivity?.packageName ?: task.baseActivity?.packageName) == target
            }?.taskId
        }.getOrElse { return }
        if (trackedTaskId == taskId) return
        unregisterCallback()
        if (taskId == null) return

        val listener = object : TaskFpsCallback() {
            override fun onFpsReported(fps: Float) {
                if (callback === this && fps.isFinite() && fps >= 0f) record(fps)
            }
        }
        if (runCatching { wm.registerTaskFpsCallback(taskId, context.mainExecutor, listener) }.isSuccess) {
            callback = listener
            trackedTaskId = taskId
        }
    }

    private fun record(fps: Float) {
        val stats = history?.record(fps, SystemClock.elapsedRealtime()) ?: return
        _current.value = fps
        _stats.value = stats
        handler.removeCallbacks(expire)
        handler.postDelayed(expire, FpsHistory.STALE_AFTER_MS)
    }

    private fun clearCurrent() {
        _current.value = null
        _stats.value = history?.interrupt() ?: FpsStats()
    }

    private fun unregisterCallback() {
        val oldCallback = callback
        callback = null
        trackedTaskId = null
        oldCallback?.let { runCatching { wm.unregisterTaskFpsCallback(it) } }
        handler.removeCallbacks(expire)
        clearCurrent()
    }

    fun dispose() {
        setEnabled(false)
        packageName = null
        history = null
        _stats.value = FpsStats()
    }
}
