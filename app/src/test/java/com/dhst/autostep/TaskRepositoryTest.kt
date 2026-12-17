package com.dhst.autostep.data

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.dhst.autostep.model.StepData
import com.dhst.autostep.model.TaskModel
import com.google.gson.Gson
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class TaskRepositoryTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val legacy get() = context.getSharedPreferences("legacy", 0)
    private val pending get() = context.getSharedPreferences("queue", 0)
    private lateinit var repo: TaskRepository
    private val draft = TaskModel(id = "draft", carModel = "A", taskName = "拆装",
        steps = mutableListOf(StepData(1, "拆卸", true, mutableListOf("a.jpg"), duration = 1234)))
    private val synced = draft.copy(id = "done", isSynced = true, isDraft = false, syncTime = 123L)

    private fun open() = TaskRepository(
        Room.databaseBuilder(context, TaskDatabase::class.java, "test.db").build(), legacy, pending
    )
    private fun restart() {
        repo.close()
        repo = open()
    }

    @Before fun setup() {
        context.deleteDatabase("test.db")
        legacy.edit().clear().putString("task_list", Gson().toJson(listOf(draft, synced))).commit()
        pending.edit().clear().commit()
        repo = open()
    }

    @After fun finish() = repo.close()

    @Test fun importsOnceAndKeepsOriginalOrderAndFields() {
        assertEquals(listOf("draft", "done"), repo.all().map { it.id })
        assertEquals(draft, repo.draft())
        assertEquals(123L, repo.get("done")!!.submitTime)
        assertTrue(legacy.contains("task_list"))
        repo.delete("draft")
        restart()
        assertNull(repo.draft())
        assertEquals("done", repo.all().single().id)
    }

    @Test fun editsAreIndependentAndLatestWriteSurvivesRestart() {
        val copy = repo.get("draft")!!
        copy.steps.single().photos.clear()
        assertEquals(draft, repo.get("draft"))
        repeat(15) { repo.save(draft.copy(taskName = "task$it"), updateOnly = true) }
        repo.save(draft.copy(id = "new"))
        restart()
        assertEquals("task14", repo.get("draft")!!.taskName)
        assertEquals(listOf("new", "draft", "done"), repo.all().map { it.id })
        assertTrue(pending.all.isEmpty())
    }

    @Test fun clearDoesNotResurrectOldData() {
        repo.save(draft.copy(id = "old"))
        repo.clear()
        repo.save(draft.copy(id = "after"))
        restart()
        assertEquals("after", repo.all().single().id)
    }

    @Test fun replayInterruptedWriteAndDeletion() {
        repo.close()
        val edit = TaskDatabase.Record("draft", 2, Gson().toJson(draft.copy(taskName = "recovered")))
        pending.edit().putString("row:draft", Gson().toJson(edit)).putString("row:done", "").commit()
        repo = open()
        assertEquals("recovered", repo.all().single().taskName)
        restart()
        assertNull(repo.get("done"))
    }

    @Test fun largeImportPreservesOrderAndDuplicateTimestampRows() {
        repo.close()
        context.deleteDatabase("test.db")
        val tasks = List(500) { draft.copy(id = it.toString(), taskName = "任务$it") } + draft.copy(id = "2")
        legacy.edit().putString("task_list", Gson().toJson(tasks)).commit()
        repo = open()
        assertEquals(tasks.map { it.taskName }, repo.all().map { it.taskName })
        assertEquals(501, repo.all().map { it.id }.distinct().size)
        val ids = repo.all().map { it.id }
        restart()
        assertEquals(ids, repo.all().map { it.id })
    }
}
