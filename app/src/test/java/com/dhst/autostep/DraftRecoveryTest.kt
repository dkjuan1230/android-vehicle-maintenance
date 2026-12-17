package com.dhst.autostep

import android.app.Application
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.GlideBuilder
import com.bumptech.glide.load.engine.cache.DiskCacheAdapter
import com.dhst.autostep.api.ApiClient
import com.dhst.autostep.manager.resolveBrand
import com.dhst.autostep.model.BrandVS
import com.dhst.autostep.model.StepData
import com.dhst.autostep.model.TaskModel
import com.dhst.autostep.util.DataManager
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class DraftRecoveryTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val main get() = shadowOf(Looper.getMainLooper())
    private val release = CountDownLatch(1)
    private val upload = CountDownLatch(1)
    private val clients = mutableMapOf<OkHttpClient, List<Interceptor>>()
    private val interceptors = OkHttpClient::class.java.getDeclaredField("interceptors").apply { isAccessible = true }

    @Before fun offline() {
        // Exercise real Activity + Room, without sending requests or initializing the speech SDK.
        for (name in listOf("client", "uploadClient")) {
            val client = ApiClient::class.java.getDeclaredField(name).apply { isAccessible = true }
                .get(ApiClient) as OkHttpClient
            clients[client] = client.interceptors
            interceptors.set(client, listOf(Interceptor { chain ->
                if (chain.request().url.encodedPath.endsWith("/step_image")) {
                    upload.countDown()
                } else {
                    release.await(20, TimeUnit.SECONDS)
                }
                throw SocketTimeoutException("offline test")
            }))
        }
        Glide.init(app, GlideBuilder().setDiskCache(DiskCacheAdapter.Factory()))
        DataManager.init(app)
        DataManager.clearTasks()
        DataManager.saveLastCarModel("Other")
        DataManager.saveLastCarModelId("99")
        val photo = File(app.cacheDir, "draft.jpg")
        DataManager.saveDraft(TaskModel(
            id = "local", carModel = "N80KS-C04", carModelId = "17", taskName = "原名",
            groupSn = "E04", groupName = "后围板", maintainItemId = "23",
            steps = mutableListOf(StepData(1, "拆卸", photos = mutableListOf(photo.path), duration = 9000))
        ))
    }

    @After fun cleanup() {
        Glide.tearDown()
        release.countDown()
        clients.forEach { (client, previous) -> interceptors.set(client, previous) }
    }

    @Test fun immediateSubmitBeforeBrandsReturnAndFailedPhotoPreservesSnapshot() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val screen = controller.get()
        assertEquals("N80KS-C04", screen.findViewById<TextView>(R.id.carModelText).text.toString())
        screen.findViewById<EditText>(R.id.taskNameInput).setText("最新记录")
        File(app.cacheDir, "draft.jpg").writeBytes(byteArrayOf(1, 2))
        screen.findViewById<View>(R.id.btnSubmit).performClick()
        val before = DataManager.getDraft()!!
        assertEquals("最新记录", before.taskName)
        assertEquals("17", before.carModelId)
        assertEquals("E04", before.groupSn)
        assertEquals("23", before.maintainItemId)
        for (i in 1..150) {
            main.idle()
            if (DataManager.getUploadProgress("local") != null) break
            Thread.sleep(10)
        }
        assertEquals(0L, upload.count)
        assertNotNull(DataManager.getUploadProgress("local"))
        assertEquals(before, DataManager.getDraft())
        assertEquals(9000L, before.steps.single().duration)
        controller.pause().stop().destroy()
    }

    @Test fun textDebounceAndBackgroundFlushAndPhotoDeletion() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val screen = controller.get()
        val list = screen.findViewById<RecyclerView>(R.id.recyclerView)
        val row = list.findViewHolderForAdapterPosition(0)!!.itemView
        row.findViewById<EditText>(R.id.etText).setText("第一次修改")
        main.idleFor(450, TimeUnit.MILLISECONDS)
        assertEquals("第一次修改", DataManager.getDraft()!!.steps.first().description)
        screen.deleteImage(0, 0)
        assertTrue(DataManager.getDraft()!!.steps.first().photos.isEmpty())
        row.findViewById<EditText>(R.id.etText).setText("退出前修改")
        controller.pause().stop().destroy()
        assertEquals("退出前修改", DataManager.getDraft()!!.steps.first().description)
    }

    @Test fun timerCheckpointPauseAndResumePersistBeforeSubmit() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val screen = controller.get()
        val list = screen.findViewById<RecyclerView>(R.id.recyclerView)
        val row = list.findViewHolderForAdapterPosition(0)!!.itemView
        val started = android.os.SystemClock.elapsedRealtime()
        row.findViewById<View>(R.id.btnVoice).performClick()
        main.idleFor(5200, TimeUnit.MILLISECONDS)
        val saved = DataManager.getDraft()!!.steps.first().duration
        assertTrue("checkpoint: $saved", saved in 5000L..(android.os.SystemClock.elapsedRealtime() - started))
        screen.findViewById<View>(R.id.btnActTimer).performClick()
        val paused = DataManager.getDraft()!!.steps.first().duration
        assertTrue(paused >= 5200L)
        main.idleFor(2000, TimeUnit.MILLISECONDS)
        assertEquals(paused, DataManager.getDraft()!!.steps.first().duration)
        val beforeResume = android.os.SystemClock.elapsedRealtime()
        screen.findViewById<View>(R.id.btnActTimer).performClick()
        val afterResume = android.os.SystemClock.elapsedRealtime()
        main.idleFor(350, TimeUnit.MILLISECONDS)
        val beforeStop = android.os.SystemClock.elapsedRealtime()
        screen.findViewById<View>(R.id.btnStopTimer).performClick()
        val afterStop = android.os.SystemClock.elapsedRealtime()
        val resumed = DataManager.getDraft()!!.steps.first().duration - paused
        assertTrue("resumed: $resumed", resumed in (beforeStop - afterResume)..(afterStop - beforeResume))
        controller.pause().stop().destroy()
    }

    @Test fun resetCancelsOutstandingTextAndTimerSaves() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val screen = controller.get()
        val list = screen.findViewById<RecyclerView>(R.id.recyclerView)
        list.findViewHolderForAdapterPosition(0)!!.itemView.findViewById<View>(R.id.btnVoice).performClick()
        screen.findViewById<EditText>(R.id.taskNameInput).setText("即将重录")
        MainActivity::class.java.getDeclaredMethod("rerecord").apply { isAccessible = true }.invoke(screen)
        main.idleFor(5500, TimeUnit.MILLISECONDS)
        controller.pause().stop().destroy()
        assertNull(DataManager.getDraft())
    }

    @Test fun missingIdNeverBorrowsAnUnrelatedModel() {
        assertNull(resolveBrand("A", null, "B", "9", emptyList()))
        assertEquals(7, resolveBrand("A", "7", "A", "9", emptyList())?.id)
        assertEquals(9, resolveBrand("A", null, "A", "9", emptyList())?.id)
        assertEquals(3, resolveBrand("A", null, "B", "9", listOf(BrandVS(3, "A")))?.id)
        assertNull(resolveBrand("A", null, "B", "9", listOf(BrandVS(3, "A"), BrandVS(4, "A"))))
    }
}
