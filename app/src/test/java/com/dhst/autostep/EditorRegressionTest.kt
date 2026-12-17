package com.dhst.autostep

import android.app.Application
import android.view.ContextThemeWrapper
import android.widget.EditText
import android.widget.LinearLayout
import androidx.recyclerview.widget.RecyclerView
import com.dhst.autostep.adapter.StepAdapter
import com.dhst.autostep.api.ApiClient
import com.dhst.autostep.manager.*
import com.dhst.autostep.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class EditorRegressionTest {
    @org.junit.Before fun noDiskCache() {
        com.bumptech.glide.Glide.init(RuntimeEnvironment.getApplication(),
            com.bumptech.glide.GlideBuilder().setDiskCache(
                com.bumptech.glide.load.engine.cache.DiskCacheAdapter.Factory()))
    }

    @org.junit.After fun releaseGlide() = com.bumptech.glide.Glide.tearDown()

    private fun parent() = RecyclerView(
        ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_AutoStep)
    ).apply { layoutManager = androidx.recyclerview.widget.LinearLayoutManager(context) }

    @Test fun reusingViewHolderDoesNotWriteIntoPreviousStep() {
        val steps = mutableListOf(StepModel(1, "first"), StepModel(2, "second"))
        val adapter = StepAdapter(steps, {})
        val holder = adapter.onCreateViewHolder(parent(), 0)
        val text = holder.itemView.findViewById<EditText>(R.id.etText)
        adapter.onBindViewHolder(holder, 0)
        text.setText("edited")
        adapter.onBindViewHolder(holder, 1)
        text.setText("another")
        assertEquals("edited", steps[0].text)
        assertEquals("another", steps[1].text)
        adapter.onViewRecycled(holder)
        text.setText("")
        assertEquals("another", steps[1].text)
    }

    @Test fun imagePayloadReusesViewsAndPreservesEditorAndTimer() {
        val step = StepModel(1, "recording", mutableListOf("/local/example.jpg"))
        val adapter = StepAdapter(mutableListOf(step), {})
        val holder = adapter.onCreateViewHolder(parent(), 0)
        adapter.onBindViewHolder(holder, 0)
        val images = holder.itemView.findViewById<LinearLayout>(R.id.layoutImages)
        val original = images.getChildAt(0)
        val text = holder.itemView.findViewById<EditText>(R.id.etText)
        var now = 0L
        val timer = StepTimer { now }
        timer.start(step)
        now = 1000
        timer.tick(step)
        step.text = "changed"
        adapter.onBindViewHolder(holder, 0, mutableListOf("TEXT"))
        text.setSelection(2)
        step.images.add("/local/second.jpg")
        adapter.onBindViewHolder(holder, 0, mutableListOf("IMAGES"))
        assertEquals("changed", text.text.toString())
        assertEquals(2, text.selectionStart)
        assertEquals(2, images.childCount)
        assertSame(original, images.getChildAt(0))
        step.images.clear()
        adapter.onBindViewHolder(holder, 0, mutableListOf("IMAGES"))
        assertEquals(0, images.childCount)
        now = 1742
        assertTrue(timer.stop(step))
        assertEquals(1742L, step.duration)
    }

    @Test fun mapsServerSecondsAndCopiesLocalPhotos() {
        val step = DraftStepInfo(8, "拆", 1, 3, listOf("https://example.org/photo")).toEditor(1)
        assertEquals(3000L, step.duration)
        assertTrue(step.isBigStep)
        val saved = listOf(step).snapshotSteps().single()
        val edited = saved.toEditor()
        assertEquals(step, edited)
        edited.images.clear()
        assertEquals(1, saved.photos.size)
    }

    @Test fun parsesFlatSuccessAndArrayErrorWithoutChangingCode() {
        val success = ApiClient.parseObject(
            """{"code":1,"show":1,"data":{"draft_id":"d4","step_count":3}}""",
            SubmitStepDataInfo::class.java)
        assertEquals("d4", success.getActualData()?.draftId)
        assertEquals(3, success.getActualData()?.stepCount)
        val error = ApiClient.parseObject(
            """{"code":-1,"msg":"invalid token","data":[]}""", DraftDetailInfo::class.java)
        assertEquals(-1, error.code)
        assertEquals("invalid token", error.msg)
        assertNull(error.data)
    }

    @Test fun destroyCancelsPendingVoiceConfigurationAndIgnoresLateStart() {
        var started = false
        var cancelled = false
        val voice = com.dhst.autostep.util.VoiceRecognizer(RuntimeEnvironment.getApplication()) {
            started = true
            try {
                kotlinx.coroutines.awaitCancellation()
            } finally {
                cancelled = true
            }
        }
        val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        main.idle()
        assertTrue(started)
        voice.destroy()
        voice.destroy()
        main.idle()
        assertTrue(cancelled)
        voice.startListening(listener = object : com.dhst.autostep.util.VoiceRecognizer.RecognitionListener {
            override fun onResult(text: String) = fail("late result")
            override fun onError(error: String) = fail("late error")
        })
    }
}
