package com.dhst.autostep

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.widget.EditText
import android.widget.ImageButton
import androidx.recyclerview.widget.RecyclerView
import com.dhst.autostep.api.ApiClient
import com.dhst.autostep.model.StepData
import com.dhst.autostep.model.TaskModel
import com.dhst.autostep.util.DataManager
import com.google.android.material.appbar.MaterialToolbar
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class DetailReturnTest {
    private enum class Source { SERVER, LOADING, LOCAL }
    private enum class Edit { NONE, TITLE, STEP, REVERT }

    @Test fun systemBackPreservesLocalRecord() = checkReturn(true)
    @Test fun toolbarPreservesLocalRecord() = checkReturn(false)
    @Test fun systemBackWhileLoading() = checkReturn(true, Source.LOADING)
    @Test fun toolbarWhileLoading() = checkReturn(false, Source.LOADING)
    @Test fun titleDuringLoadingKeepsLocalSteps() = checkReturn(true, Source.LOADING, Edit.TITLE)
    @Test fun systemBackSavesTitleOnly() = checkReturn(true, edit = Edit.TITLE)
    @Test fun toolbarSavesTitleOnly() = checkReturn(false, edit = Edit.TITLE)
    @Test fun toolbarSavesStepEdit() = checkReturn(false, edit = Edit.STEP)
    @Test fun systemBackSavesStepEdit() = checkReturn(true, edit = Edit.STEP)
    @Test fun revertingTitleIsNotAnEdit() = checkReturn(true, edit = Edit.REVERT)
    @Test fun localPlaceholderIsNotAnEdit() = checkReturn(true, Source.LOCAL)

    private fun checkReturn(system: Boolean, source: Source = Source.SERVER, edit: Edit = Edit.NONE) {
        val app = RuntimeEnvironment.getApplication()
        val client = ApiClient::class.java.getDeclaredField("client").apply { isAccessible = true }
            .get(ApiClient) as OkHttpClient
        val field = OkHttpClient::class.java.getDeclaredField("interceptors").apply { isAccessible = true }
        val previous = client.interceptors
        val gate = CountDownLatch(1)
        val rows = (1..8).joinToString(",") { """{"seq":$it,"step_name":"步骤$it","step_time":1}""" }
        val json = """{"code":1,"data":{"id":123,"vs_id":"7","vs_code":"C37TB","group_sn":"A00",
            "group_name":"分组名称(A00)","item_name":"电驱动总成","step_json":[$rows]}}"""
        field.set(client, listOf(Interceptor { chain ->
            val req = chain.request()
            if (!req.url.encodedPath.endsWith("/getDraftDetail") || source != Source.SERVER) {
                gate.await(15, TimeUnit.SECONDS)
                throw java.io.IOException("offline")
            }
            Response.Builder().request(req).code(200).message("OK").protocol(Protocol.HTTP_1_1)
                .body(json.toResponseBody()).build()
        }))
        try {
            DataManager.init(app)
            DataManager.clearTasks()
            val local = TaskModel(
                id = "test", carModel = "C37TB", carModelId = "7", groupSn = "A00",
                groupName = "前驱动力总成(A00)", taskName = "第1步。", maintainItemId = "55",
                serverDraftId = if (source == Source.LOCAL) null else "123",
                isSynced = true, isDraft = false, submitTime = 123L,
                steps = mutableListOf(StepData(1,"步骤1"), StepData(2,"步骤2"), StepData(3,""))
            )
            DataManager.addTask(local)
            val intent = Intent(app, TaskDetailActivity::class.java).putExtra("task_id", "test")
            val controller = Robolectric.buildActivity(TaskDetailActivity::class.java, intent).setup()
            val screen = controller.get()
            val list = screen.findViewById<RecyclerView>(R.id.recyclerView)
            val main = shadowOf(Looper.getMainLooper())
            if (source == Source.SERVER) {
                for (i in 1..200) {
                    main.idle()
                    if (list.adapter!!.itemCount == 9) break
                    Thread.sleep(10)
                }
                main.idleFor(50, TimeUnit.MILLISECONDS)
                assertEquals(9, list.adapter!!.itemCount)
            }
            val title = screen.findViewById<EditText>(R.id.etTaskName)
            assertEquals(if (source == Source.SERVER) "电驱动总成" else local.taskName, title.text.toString())
            assertEquals(local, DataManager.getTask("test"))
            when (edit) {
                Edit.NONE -> Unit
                Edit.TITLE -> title.setText("新名称")
                Edit.STEP -> list.findViewHolderForAdapterPosition(0)!!.itemView
                    .findViewById<EditText>(R.id.etText).setText("新步骤")
                Edit.REVERT -> {
                    title.setText("临时修改")
                    title.setText("电驱动总成")
                }
            }
            if (system) screen.onBackPressedDispatcher.onBackPressed()
            else {
                val bar = screen.findViewById<MaterialToolbar>(R.id.toolbar)
                (0 until bar.childCount).map { bar.getChildAt(it) }
                    .filterIsInstance<ImageButton>().first().performClick()
            }
            assertTrue(screen.isFinishing)
            controller.pause().stop().destroy()
            val saved = DataManager.getTask("test")!!
            when (edit) {
                Edit.TITLE -> assertEquals(local.copy(taskName = "新名称"), saved)
                Edit.STEP -> {
                    assertEquals("新步骤", saved.steps.first().description)
                    assertEquals(9, saved.steps.size)
                    assertEquals(local.copy(steps = saved.steps), saved)
                }
                else -> assertEquals(local, saved)
            }
        } finally {
            gate.countDown()
            field.set(client, previous)
        }
    }
}
