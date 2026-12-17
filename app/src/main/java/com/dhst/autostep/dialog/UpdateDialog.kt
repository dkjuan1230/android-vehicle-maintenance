package com.dhst.autostep.dialog

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.view.Window
import android.view.WindowManager
import com.dhst.autostep.R
import com.dhst.autostep.databinding.DialogUpdateBinding
import com.dhst.autostep.model.VersionInfo

/**
 * 版本更新提示对话框
 */
class UpdateDialog(
    context: Context,
    private val versionInfo: VersionInfo,
    private val onConfirm: (Boolean) -> Unit,  // 参数：是否强制更新
    private val onCancel: (Boolean) -> Unit    // 参数：是否强制更新
) : Dialog(context, R.style.DialogUpdate) {

    private lateinit var binding: DialogUpdateBinding
    private val isForceUpdate: Boolean = versionInfo.isForceUpdate != 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        
        binding = DialogUpdateBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        // 设置对话框宽度
        val window = window
        window?.setLayout(
            (context.resources.displayMetrics.widthPixels * 0.85).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT
        )
        window?.setBackgroundDrawableResource(android.R.color.transparent)
        
        // 强制更新时不可点击外部取消
        setCanceledOnTouchOutside(!isForceUpdate)
        
        // 强制更新时禁止返回键关闭
        setCancelable(!isForceUpdate)
        
        // 强制更新时隐藏取消按钮
        binding.btnCancel.visibility = if (isForceUpdate) android.view.View.GONE else android.view.View.VISIBLE
        
        initViews()
    }

    private fun initViews() {
        // 设置版本号
        binding.tvVersion.text = versionInfo.version
        
        // 设置更新内容
        binding.tvUpdateContent.text = versionInfo.content.ifEmpty { "暂无更新内容" }
        
        // 取消按钮
        binding.btnCancel.setOnClickListener {
            onCancel(isForceUpdate)
            dismiss()
        }
        
        // 确定按钮
        binding.btnConfirm.setOnClickListener {
            onConfirm(isForceUpdate)
        }
    }
}
