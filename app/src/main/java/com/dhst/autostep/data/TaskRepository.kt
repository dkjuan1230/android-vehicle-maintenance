package com.dhst.autostep.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.room.Room
import com.dhst.autostep.model.TaskModel
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.concurrent.Executors

/** One row per task. The original preference is retained as a pre-migration backup. */
internal class TaskRepository(
    private val database: TaskDatabase,
    private val legacy: SharedPreferences,
    private val pending: SharedPreferences
) {
    companion object {
        private const val LEGACY = "task_list"
        private const val CLEAR = "clear"
        private const val PREFIX = "row:"
        fun open(context: Context, legacy: SharedPreferences) = TaskRepository(
            Room.databaseBuilder(context, TaskDatabase::class.java, "recordings.db").build(),
            legacy, context.getSharedPreferences("pending_tasks", Context.MODE_PRIVATE)
        )
    }

    private val gson = Gson()
    private val writer = Executors.newSingleThreadExecutor()
    private val dao = database.tasks()
    private val journalLock = Any()
    private val initial = writer.submit<LinkedHashMap<String, Pair<Long, TaskModel>>> {
        database.runInTransaction {
            if (!dao.imported()) {
                val type = object : TypeToken<List<TaskModel>>() {}.type
                val tasks = gson.fromJson<List<TaskModel>>(legacy.getString(LEGACY, null), type).orEmpty()
                val ids = mutableSetOf<String>()
                tasks.forEachIndexed { i, task ->
                    // 旧版用毫秒时间戳生成 ID；同毫秒记录不能互相覆盖。
                    val id = task.id.takeUnless { it.isNullOrBlank() || !ids.add(it) }
                        ?: java.util.UUID.randomUUID().toString()
                    val record = normalize(task.copy(id = id))
                    dao.put(TaskDatabase.Record(id, (tasks.size - i).toLong(), gson.toJson(record)))
                }
                dao.markImported(TaskDatabase.State())
            }
        }
        flush()
        dao.all().asReversed().associateTo(linkedMapOf()) { it.id to (it.position to decode(it)) }
    }

    private fun normalize(task: TaskModel): TaskModel {
        if (task.isSynced && task.submitTime == null) task.submitTime = task.syncTime ?: task.createTime
        return task
    }

    // References are replaced, never edited in place. Callers get independent editable copies.
    private val rows get() = initial.get()
    fun awaitReady() { initial.get() }

    @Synchronized fun get(id: String): TaskModel? = rows[id]?.second?.detached()

    private fun TaskModel.detached() = copy(steps = steps.orEmpty().mapTo(mutableListOf()) { step ->
        step.copy(photos = step.photos.orEmpty().toMutableList(), images = step.images.orEmpty().toMutableList())
    })

    private fun decode(row: TaskDatabase.Record) =
        normalize(gson.fromJson(row.payload, TaskModel::class.java))

    @Synchronized fun draft(): TaskModel? =
        rows.values.lastOrNull { it.second.isDraft }?.second?.detached()

    fun all(): List<TaskModel> =
        synchronized(this) { rows.values.toList() }.asReversed().map { it.second.detached() }

    @Synchronized fun save(task: TaskModel, updateOnly: Boolean = false) {
        val old = rows[task.id]
        if (updateOnly && old == null) return
        val rank = old?.first ?: ((rows.values.lastOrNull()?.first ?: 0L) + 1)
        val row = TaskDatabase.Record(task.id, rank, gson.toJson(task))
        rows[task.id] = rank to task.detached()
        enqueue(PREFIX + task.id, gson.toJson(row))
    }

    @Synchronized fun delete(id: String) {
        if (rows.remove(id) != null) enqueue(PREFIX + id, "")
    }

    @Synchronized fun clear() {
        rows.clear()
        synchronized(journalLock) { pending.edit().clear().putString(CLEAR, "1").apply() }
        legacy.edit().remove(LEGACY).apply()
        schedule()
    }

    // Journal pending edits before returning to the Activity. Replaying a batch is idempotent.
    private fun enqueue(key: String, value: String) {
        synchronized(journalLock) { pending.edit().putString(key, value).apply() }
        schedule()
    }

    private fun schedule() {
        writer.execute {
            try {
                flush()
            } catch (e: Exception) {
                Log.e("TaskRepository", "写入失败，保留待重试记录", e)
            }
        }
    }

    private fun flush() {
        val batch = pending.all
        if (batch.isEmpty()) return
        database.runInTransaction {
            if (CLEAR in batch) dao.clear()
            for ((key, value) in batch) {
                if (!key.startsWith(PREFIX)) continue
                if (value == "") dao.delete(key.removePrefix(PREFIX))
                else dao.put(gson.fromJson(value as String, TaskDatabase.Record::class.java))
            }
        }
        synchronized(journalLock) {
            val editor = pending.edit()
            for ((key, value) in batch) {
                if (pending.getString(key, null) == value) editor.remove(key)
            }
            editor.apply()
        }
    }

    internal fun close() {
        writer.submit { database.close() }.get()
        writer.shutdown()
    }
}
