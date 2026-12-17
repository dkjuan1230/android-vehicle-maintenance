package com.dhst.autostep.util

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.iflytek.cloud.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 语音 SDK 由页面持有，配置由外部加载。 */
class VoiceRecognizer(context: Context, loadConfig: suspend () -> String?) {
    private val context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var destroyed = false
    private var session = 0L

    companion object {
        private const val TAG = "VoiceRecognizer"
        // 本地备用 APPID（服务器获取失败时使用）- 个人账号的 APPID
        private const val FALLBACK_APPID = ""

        // 是否使用 Mock 模式（讯飞 SDK 无法访问时启用）
        // false = 使用讯飞真实识别 | true = 使用 Mock 测试
        const val USE_MOCK_MODE = false
    }


    // 语音听写对象（讯飞）
    private var mIat: SpeechRecognizer? = null
    private var isListening = false
    private var currentListener: RecognitionListener? = null

    // 听写结果缓存
    private val resultBuffer = StringBuffer()

    // 当前使用的 APPID
    private var currentAppid: String = FALLBACK_APPID

    init {
        if (!USE_MOCK_MODE) scope.launch {
            try {
                currentAppid = loadConfig()?.trim()?.takeIf { it.isNotEmpty() } ?: FALLBACK_APPID
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "语音配置加载失败，使用本地配置")
            }
            if (!destroyed) initSpeechRecognizer()
        }
    }

    /**
     * 初始化语音听写（讯飞）
     */
    private fun initSpeechRecognizer() {
        try {

            // 使用当前 APPID 初始化讯飞 SDK
            val initParams = SpeechConstant.APPID + "=$currentAppid"  //使用本地的最新appid，线上获取的忽略

            SpeechUtility.createUtility(context, initParams)
            mIat = SpeechRecognizer.createRecognizer(context, mInitListener)
        } catch (e: Exception) {
            Log.e(TAG, "[初始化] 异常：${e.message}", e)
        }
    }

    /**
     * SDK 初始化监听器（讯飞）
     */
    private val mInitListener = InitListener { code ->
        if (destroyed) return@InitListener
        if (code != ErrorCode.SUCCESS) {
            Log.e(TAG, "讯飞 SDK 初始化失败！")
            Log.e(TAG, "错误码：$code")

            Log.e(TAG, "错误含义：${getErrorCodeDescription(code)}")


            // 如果使用的是服务器返回的 APPID 失败，尝试降级到备用 APPID
            if (currentAppid != FALLBACK_APPID) {

                currentAppid = FALLBACK_APPID
                mIat?.destroy()
                mIat = null
                initSpeechRecognizer()
            }
        }
    }

    /**
     * 获取错误码描述
     */
    private fun getErrorCodeDescription(code: Int): String {
        return when (code) {
            10407 -> "用户校验失败（APPID 无效/未授权/与签名不匹配）"
            10001 -> "离线引擎下载失败"
            10002 -> "离线引擎初始化失败"
            10003 -> "在线引擎初始化失败"
            else -> "未知错误 ($code)"
        }
    }

    /**
     * 开始识别（点击模式）
     * @param stepIndex 步骤索引，-1 表示任务名称输入
     * @param listener 识别结果监听器
     */
    fun startListening(stepIndex: Int = -1, listener: RecognitionListener) {
        if (destroyed) return
        if (isListening) {
            listener.onError("正在识别中")
            return
        }

        isListening = true
        currentListener = listener
        resultBuffer.setLength(0)

        if (USE_MOCK_MODE) {
            // Mock 模式
            startMockListening(stepIndex, listener)
        } else {
            // 讯飞模式
            startXunfeiListening(listener)
        }

    }

    /**
     * 讯飞语音听写
     */
    private fun startXunfeiListening(listener: RecognitionListener) {

        if (mIat == null) {
            listener.onError("讯飞 SDK 未初始化")
            Log.e(TAG, "讯飞 SDK 未初始化")
            isListening = false
            currentListener = null
            return
        }

        try {
            // 设置参数
            setParams()

            // 开始听写
            val ret = mIat?.startListening(listenerFor(++session))

            if (ret != ErrorCode.SUCCESS) {
                Log.e(TAG, "开始听写失败，错误码：$ret")
                if (ret != null) {
                    Log.e(TAG, "错误描述：${getErrorCodeDescription(ret)}")
                }
                isListening = false
                currentListener = null
                listener.onError("开始听写失败：$ret")
            }
        } catch (e: Exception) {
            Log.e(TAG, "讯飞识别异常：${e.message}", e)
            isListening = false
            currentListener = null
            listener.onError("识别失败：${e.message}")
        }
    }

    /**
     * Mock 模式识别
     */
    private fun startMockListening(stepIndex: Int, listener: RecognitionListener) {
        scope.launch {
            delay(500 + (Math.random() * 500).toLong())

            // 根据 stepIndex 返回不同的内容
            val result = if (stepIndex == -1) {
                // 任务名称输入，返回更通用的文本
                listOf("发动机拆卸", "变速箱维修", "刹车型统检查", "空调系统维护").random()
            } else {
                // 步骤输入，返回具体操作步骤
                MOCK_RESULTS.random()
            }

            listener.onResult(result)
            isListening = false
        }
    }

    /**
     * 开始录音（按下语音按钮时调用）
     */
    fun startRecording() {
        if (destroyed) return
        currentListener = null
        if (isListening) {
            // 如果正在录音，先停止（处理快速连续按下）
            mIat?.stopListening()
            isListening = false
        }

        resultBuffer.setLength(0)

        if (USE_MOCK_MODE) {
            isListening = true
        } else {
            if (mIat == null) {
                Log.e(TAG, "讯飞 SDK 未初始化")
                return
            }

            try {
                setParams()
                val ret = mIat?.startListening(listenerFor(++session))
                if (ret != ErrorCode.SUCCESS) {
                    Log.e(TAG, "开始录音失败，错误码：$ret")
                    return
                }
                isListening = true
            } catch (e: Exception) {
                Log.e(TAG, "讯飞录音异常：${e.message}", e)
            }
        }
    }

    /**
     * 停止录音并识别（释放语音按钮时调用）
     */
    fun stopRecording(listener: RecognitionListener) {
        if (!isListening) {
            listener.onError("未开始录音")
            return
        }

        currentListener = listener

        if (USE_MOCK_MODE) {
            // Mock 模式
            scope.launch {
                delay(500 + (Math.random() * 500).toLong())
                val result = MOCK_RESULTS.random()
                listener.onResult(result)
                isListening = false
            }
        } else {
            // 讯飞模式
            if (mIat == null) {
                currentListener = null
                isListening = false
                listener.onError("讯飞 SDK 未初始化")
                return
            }

            try {
                mIat?.stopListening()
                // 立即重置状态，允许下一次录音（讯飞 stopListening 是异步的）
                isListening = false
            } catch (e: Exception) {
                Log.e(TAG, "讯飞停止录音异常：${e.message}", e)
                isListening = false
                currentListener = null
                listener.onError("停止录音失败：${e.message}")
            }
        }
    }

    /**
     * 设置听写参数（讯飞）
     */
    private fun setParams() {
        if (mIat == null) return

        // 清空参数
        mIat?.setParameter(SpeechConstant.PARAMS, null)

        // 设置听写引擎类型为云端
        mIat?.setParameter(SpeechConstant.ENGINE_TYPE, SpeechConstant.TYPE_CLOUD)

        // 设置返回结果格式
        mIat?.setParameter(SpeechConstant.RESULT_TYPE, "plain")

        // 设置语言为中文
        mIat?.setParameter(SpeechConstant.LANGUAGE, "zh_cn")

        // 设置语言区域（普通话）
        mIat?.setParameter(SpeechConstant.ACCENT, "mandarin")

        // 设置语音前端点：静音超时时间，即用户多长时间不说话则当做超时处理
        mIat?.setParameter(SpeechConstant.VAD_BOS, "5000")

        // 设置语音后端点：后端点静音检测时间，即用户停止说话多长时间内即认为不再输入，自动停止录音
        mIat?.setParameter(SpeechConstant.VAD_EOS, "1000")

        // 设置标点符号，设置为"0"返回结果无标点，设置为"1"返回结果有标点
        mIat?.setParameter(SpeechConstant.ASR_PTT, "1")

        // 设置录音采样率
        mIat?.setParameter(SpeechConstant.SAMPLE_RATE, "16000")

    }

    /**
     * 听写监听器（讯飞）
     */
    private fun listenerFor(id: Long) = object : RecognizerListener {
        // 开始录音
        override fun onBeginOfSpeech() {
        }

        // 音量变化
        override fun onVolumeChanged(volume: Int, data: ByteArray) {
        }

        // 录音结束
        override fun onEndOfSpeech() {
        }

        // 识别结果（流式返回）
        override fun onResult(results: RecognizerResult, isLast: Boolean) {
            if (destroyed || id != session) return
            val text = results.getResultString()
            resultBuffer.append(text)

            if (isLast) {
                // 识别完成
                val finalResult = resultBuffer.toString()

                val listener = currentListener
                currentListener = null
                isListening = false
                listener?.onResult(finalResult)
            }
        }

        // 识别错误
        override fun onError(error: SpeechError) {
            if (destroyed || id != session) return
            val errorCode = error.errorCode
            val errorMsg = error.getPlainDescription(true)
            Log.e(TAG, "讯飞：识别错误 - $errorCode, $errorMsg")

            val listener = currentListener
            currentListener = null
            isListening = false
            listener?.onError(errorMsg)
        }

        // 识别完成（无论成功失败）
        override fun onEvent(eventType: Int, arg1: Int, arg2: Int, obj: Bundle?) {
        }
    }

    /**
     * 停止识别
     */
    fun stopListening() {
        if (!USE_MOCK_MODE) {
            mIat?.stopListening()
        }
        isListening = false
    }

    /**
     * 取消识别
     */
    fun cancel() {
        session++
        currentListener = null
        if (!USE_MOCK_MODE) {
            mIat?.cancel()
        }
        isListening = false
    }

    /**
     * 销毁
     */
    fun destroy() {
        if (destroyed) return
        destroyed = true
        scope.cancel()
        if (!USE_MOCK_MODE) {
            mIat?.cancel()
            mIat?.destroy()
            mIat = null
        }
        isListening = false
        currentListener = null
    }

    // Mock 识别结果（模拟拆卸步骤）
    private val MOCK_RESULTS = listOf(
        "拆下发动机护板",
        "断开蓄电池负极",
        "拆卸进气管道",
        "松开固定螺栓",
        "取下空气滤清器",
        "拔出点火线圈",
        "拆下火花塞",
        "检查活塞顶部",
        "安装新火花塞",
        "拧紧力矩 25Nm",
        "拆卸冷却液管路",
        "取出节温器",
        "检查密封圈",
        "安装新节温器",
        "加注冷却液"
    )

    interface RecognitionListener {
        fun onResult(text: String)
        fun onError(error: String)
    }
}
