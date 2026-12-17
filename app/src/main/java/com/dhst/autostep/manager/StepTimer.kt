package com.dhst.autostep.manager

import android.os.SystemClock
import com.dhst.autostep.model.StepModel

/** 运行时使用单调时钟，持久化时只保存累计毫秒数。 */
internal class StepTimer(private val now: () -> Long = { SystemClock.elapsedRealtime() }) {
    private var active: StepModel? = null
    private var startedAt = 0L
    private var accumulated = 0L

    fun start(step: StepModel, resume: Boolean = false) {
        active = step
        startedAt = now()
        accumulated = if (resume) step.duration else 0L
        step.startTime = startedAt
        step.isTiming = true
    }

    fun tick(step: StepModel): Boolean {
        if (active !== step || !step.isTiming) return false
        val duration = accumulated + (now() - startedAt)
        if (step.duration == duration) return false
        step.duration = duration
        return true
    }

    fun stop(step: StepModel, pause: Boolean = false): Boolean {
        if (active !== step) return false
        tick(step)
        if (!pause) step.endTime = now()
        reset()
        return true
    }

    fun reset() {
        active?.isTiming = false
        active = null
    }
}
