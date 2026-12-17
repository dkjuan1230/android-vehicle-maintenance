package com.dhst.autostep.manager

import com.dhst.autostep.model.StepModel
import com.dhst.autostep.model.TaskModel
import org.junit.Assert.*
import org.junit.Test

class RecordingTest {
    @Test fun pauseAndResumeExcludeIdleTime() {
        var now = 0L
        val timer = StepTimer { now }
        val step = StepModel(1)
        timer.start(step)
        now = 1250
        assertTrue(timer.tick(step))
        assertFalse(timer.tick(step))
        now = 1500
        assertTrue(timer.stop(step, pause = true))
        now = 60000
        assertFalse(timer.tick(step))
        assertEquals(1500L, step.duration)
        timer.start(step, resume = true)
        now += 750
        assertTrue(timer.stop(step))
        assertFalse(step.isTiming)
        assertEquals(2250L, step.duration)
    }

    @Test fun resetAndRestartIgnoreOldCallbacks() {
        var now = 100L
        val timer = StepTimer { now }
        val first = StepModel(1)
        val second = StepModel(2, duration = 9000)
        timer.start(first)
        timer.reset()
        timer.start(second)
        now += 400
        assertFalse(timer.tick(first))
        assertFalse(timer.stop(first))
        assertTrue(timer.stop(second))
        assertEquals(400L, second.duration)
    }

    @Test fun snapshotDetachedFromEditorAndPhotos() {
        val editor = StepModel(7, "拆下", mutableListOf("a", "b"), 2500, isBigStep = true)
        val steps = listOf(editor, StepModel(8, " ")).snapshotSteps()
        editor.images.clear()
        editor.text = "修改"
        val task = TaskModel(carModel = "car", taskName = "task", steps = steps)
        val payload = task.submissionSteps(mapOf("b" to "B", "a" to "A")).single()
        assertEquals("拆下", payload.stepName)
        assertEquals(1, payload.seq)
        assertEquals(1, payload.isUnion)
        assertEquals(2, payload.stepTime)
        assertEquals(listOf("A", "B"), payload.images)
        assertEquals(2, task.steps.size)
        assertEquals(2500L, task.steps.first().duration)
    }

    @Test fun keepExistingDurationAndMissingImageRules() {
        val steps = listOf(
            StepModel(1, "A", mutableListOf("missing")),
            StepModel(2, "B", duration = 999)
        ).snapshotSteps()
        val task = TaskModel(carModel = "car", taskName = "task", steps = steps)
        val payload = task.submissionSteps(emptyMap())
        assertTrue(payload.first().images.isEmpty())
        assertEquals(listOf(1, 0), payload.map { it.stepTime })
    }

    @Test fun syncPreservesLocalIdAndFirstSubmissionTime() {
        val task = TaskModel(id = "local", carModel = "car", taskName = "task")
        val saved = task.synced("first", 100L).synced("second", 200L)
        assertEquals("local", saved.id)
        assertEquals("second", saved.serverDraftId)
        assertEquals(100L, saved.submitTime)
        assertEquals(200L, saved.syncTime)
        assertFalse(saved.isDraft)
        assertTrue(saved.isSynced)
        assertTrue(task.isDraft)
    }
}
