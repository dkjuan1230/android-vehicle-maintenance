package com.dhst.autostep

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.dhst.autostep.util.DataManager
import com.dhst.autostep.util.UpdateManager
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.card.MaterialCardView

class SettingsActivity : AppCompatActivity() {
    
    private lateinit var toolbar: MaterialToolbar
    private lateinit var cardLogout: MaterialCardView
    private lateinit var btnLogout: Button
    private lateinit var tvLoginUser: TextView
    private lateinit var cardClearData: MaterialCardView
    private lateinit var btnClearData: Button
    private lateinit var btnCheckUpdate: Button
    private lateinit var tvVersion: TextView
    
    private lateinit var updateManager: UpdateManager
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        
        updateManager = UpdateManager(this)
        initViews()
    }
    
    private fun initViews() {
        toolbar = findViewById(R.id.toolbar)
        cardLogout = findViewById(R.id.cardLogout)
        btnLogout = findViewById(R.id.btnLogout)
        tvLoginUser = findViewById(R.id.tvLoginUser)
        cardClearData = findViewById(R.id.cardClearData)
        btnClearData = findViewById(R.id.btnClearData)
        btnCheckUpdate = findViewById(R.id.btnCheckUpdate)
        tvVersion = findViewById(R.id.tvVersion)
        
        // 显示登录用户
        val username = DataManager.getUsername()
        tvLoginUser.text = "登录用户：${username ?: "--"}"
        
        // 显示当前版本号
        val versionName = getVersionName()
        tvVersion.text = "v$versionName"
        
        // 返回按钮
        toolbar.setNavigationOnClickListener {
            finish()
        }
        
        // 退出登录
        btnLogout.setOnClickListener {
            confirmLogout()
        }
        
        // 清除数据
        btnClearData.setOnClickListener {
            confirmClearData()
        }
        
        // 检查更新
        btnCheckUpdate.setOnClickListener {
            checkUpdate()
        }
    }
    
    /**
     * 获取当前 versionName
     */
    private fun getVersionName(): String {
        return try {
            val packageInfo = packageManager.getPackageInfo(packageName, 0)
            packageInfo.versionName ?: "1.0"
        } catch (e: Exception) {
            "1.0"
        }
    }
    
    // 下载进度遮罩相关 View
    private var downloadOverlay: android.view.View? = null
    private var progressBarOverlay: android.widget.ProgressBar? = null
    private var tvProgressOverlay: android.widget.TextView? = null
    // 强制更新时禁用返回键
    private var isForceUpdating: Boolean = false
    
    /**
     * 检查更新（强制检查，不受一天一次限制）
     */
    private fun checkUpdate() {
        Toast.makeText(this, "正在检查更新...", Toast.LENGTH_SHORT).show()
        
        updateManager.checkUpdate(forceCheck = true) { hasUpdate, versionInfo, isForceUpdate ->
            runOnUiThread {
                if (hasUpdate && versionInfo != null) {
                    // 显示更新对话框
                    var updateDialog: com.dhst.autostep.dialog.UpdateDialog? = null
                    updateDialog = com.dhst.autostep.dialog.UpdateDialog(
                        context = this,
                        versionInfo = versionInfo,
                        onConfirm = { forceUpdate ->
                            // 关闭对话框
                            updateDialog?.dismiss()
                            
                            if (forceUpdate) {
                                // 强制更新：显示进度遮罩
                                showDownloadOverlay(versionInfo)
                            } else {
                                // 非强制更新：后台下载
                                updateManager.downloadApk(versionInfo, forceUpdate = false)
                                Toast.makeText(this, "开始下载新版本，请在通知栏查看进度", Toast.LENGTH_LONG).show()
                            }
                        },
                        onCancel = { forceUpdate ->
                            if (forceUpdate) {
                                // 强制更新：退出 App
                                Toast.makeText(this, "强制更新，请先下载安装新版本", Toast.LENGTH_LONG).show()
                                android.os.Handler(mainLooper).postDelayed({
                                    finishAffinity()
                                    android.os.Process.killProcess(android.os.Process.myPid())
                                }, 1500)
                            } else {
                                // 非强制更新：标记今天已检查
                                updateManager.markCheckedToday()
                                Toast.makeText(this, "已跳过本次更新", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    updateDialog.show()
                } else {
                    Toast.makeText(this, "已是最新版本", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    
    /**
     * 显示下载进度遮罩（强制更新）
     */
    private fun showDownloadOverlay(versionInfo: com.dhst.autostep.model.VersionInfo) {
        // 初始化遮罩 View
        downloadOverlay = findViewById(R.id.downloadOverlay)
        progressBarOverlay = findViewById(R.id.progressBar)
        tvProgressOverlay = findViewById(R.id.tvProgress)
        
        // 显示遮罩
        downloadOverlay?.visibility = android.view.View.VISIBLE
        
        // 标记正在强制更新（禁用返回键）
        isForceUpdating = true
        
        // 设置进度回调
        updateManager.onProgressUpdate = { progress ->
            runOnUiThread {
                progressBarOverlay?.progress = progress
                tvProgressOverlay?.text = "正在下载... $progress%"
            }
        }
        
        // 设置下载完成回调
        updateManager.onDownloadComplete = { apkPath ->
            runOnUiThread {
                tvProgressOverlay?.text = "下载完成，正在安装..."
                progressBarOverlay?.progress = 100
                
                // 隐藏遮罩（让安装界面显示出来）
                downloadOverlay?.visibility = android.view.View.GONE
                
                // 下载完成，恢复返回键
                isForceUpdating = false
            }
        }
        
        // 开始下载
        updateManager.downloadApk(versionInfo, forceUpdate = true)
    }
    
    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setTitle("退出登录")
            .setMessage("确定要退出登录吗？")
            .setPositiveButton("退出") { _, _ ->
                logout()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
    
    private fun logout() {
        // 清除登录信息
        DataManager.clearLoginInfo()
        
        // 跳转到登录页
        val intent = android.content.Intent(this, LoginActivity::class.java)
        intent.flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }
    
    private fun confirmClearData() {
        AlertDialog.Builder(this)
            .setTitle("确认清除")
            .setMessage("确定要清除所有本地数据吗？此操作不可恢复！")
            .setPositiveButton("清除") { _, _ ->
                DataManager.clearTasks()
                Toast.makeText(this, "数据已清除", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
    
    /**
     * 返回键处理
     */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // 强制更新下载中，禁用返回键
        if (isForceUpdating) {
            return
        }
        super.onBackPressed()
    }
}
