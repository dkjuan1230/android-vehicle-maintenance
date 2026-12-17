package com.dhst.autostep.util

import android.content.Context

/** No microphone or vendor service is used in the portable build. */
@Suppress("UNUSED_PARAMETER")
class VoiceRecognizer(context: Context, loadConfig: suspend () -> String?) {
    companion object { const val USE_MOCK_MODE = true }
    interface RecognitionListener {
        fun onResult(text: String)
        fun onError(error: String)
    }
    fun startListening(stepIndex: Int = -1, listener: RecognitionListener) =
        listener.onError("Speech SDK unavailable. Please type the step.")
    fun startRecording() = Unit
    fun stopRecording(listener: RecognitionListener) =
        listener.onError("Speech SDK unavailable. Please type the step.")
    fun stopListening() = Unit
    fun cancel() = Unit
    fun destroy() = Unit
}
