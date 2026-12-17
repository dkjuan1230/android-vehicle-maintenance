package com.dhst.autostep.dialog

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.view.Window
import android.view.WindowManager
import android.widget.ProgressBar
import android.widget.TextView
import com.dhst.autostep.R
import com.dhst.autostep.databinding.DialogForceUpdateBinding

/**
 * 强制更新下载进度对话框（不可取消）
 */
class ForceUpdateDialog(
    context: Context,
    private val version: String
) : Dialog(context, R.style.DialogUpdate) {

    private lateinit var binding: DialogForceUpdateBinding
    private var progressBar: ProgressBar? = null
    private var tvProgress: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        
        binding = DialogForceUpdateBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        // 设置对话框宽度
        val window = window
        window?.setLayout(
            (context.resources.displayMetrics.widthPixels * 0.90).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT
        )
        window?.setBackgroundDrawableResource(android.R.color.transparent)
        
        // 不可点击外部取消
        setCanceledOnTouchOutside(false)
        
        // 禁止返回键关闭
        setCancelable(false)
        
        initViews()
    }

    private fun initViews() {
        binding.tvForceVersion.text = version
        progressBar = binding.progressBarForce
        tvProgress = binding.tvForceProgress
    }

    /**
     * 更新下载进度
     * @param progress 进度百分比 (0-100)
     */
    fun updateProgress(progress: Int) {
        progressBar?.progress = progress
        tvProgress?.text = "正在下载... $progress%"
    }

    /**
     * 设置下载完成状态
     */
    fun setDownloadComplete() {
        progressBar?.progress = 100
        tvProgress?.text = "下载完成，正在安装..."
        binding.tvForceHint.text = "请稍候..."
    }
}
