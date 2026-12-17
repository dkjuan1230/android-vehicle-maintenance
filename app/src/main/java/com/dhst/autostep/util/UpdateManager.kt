package com.dhst.autostep.util

import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.core.app.NotificationCompat
import com.dhst.autostep.MainActivity
import com.dhst.autostep.api.ApiClient
import com.dhst.autostep.model.VersionInfo
import com.dhst.autostep.model.VersionResponse
import kotlinx.coroutines.Dispatchers
import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 版本更新管理
 */
class UpdateManager(owner: ComponentActivity) : DefaultLifecycleObserver {
    private val context = owner.applicationContext
    private val pageScope = owner.lifecycleScope
    private var monitor: Job? = null

    init { owner.lifecycle.addObserver(this) }

    // 下载可继续在后台完成，但不要再持有已销毁页面的回调。
    override fun onDestroy(owner: LifecycleOwner) {
        onProgressUpdate = null
        onDownloadComplete = null
    }

    companion object {
        private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private const val TAG = "UpdateManager"
        private const val PREF_NAME = "update_prefs"
        private const val KEY_LAST_CHECK_DATE = "last_check_date"
        private const val KEY_LAST_VERSION_ID = "last_version_id"

        // 下载通知 ID
        private const val NOTIFICATION_DOWNLOAD_ID = 1001
        private const val NOTIFICATION_INSTALL_ID = 1002
        private const val CHANNEL_ID = "update_channel"

        // 下载完成广播 Action
        const val ACTION_DOWNLOAD_COMPLETE = "com.dhst.autostep.DOWNLOAD_COMPLETE"
    }

    private val prefs: SharedPreferences = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    private var downloadManager: DownloadManager? = null
    private var downloadId: Long = -1

    // 是否强制更新模式
    private var isForceUpdateMode: Boolean = false

    // 下载进度回调
    var onProgressUpdate: ((Int) -> Unit)? = null

    // 下载完成回调
    var onDownloadComplete: ((String) -> Unit)? = null

    init {
        downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        createNotificationChannel()
    }

    /**
     * 创建通知渠道（Android 8.0+）
     */
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "版本更新",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "应用版本更新通知"
                setShowBadge(true)
                enableVibration(true)
            }

            val notificationManager = context.getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }

    /**
     * 检查是否需要检查更新（每天首次）
     * @param forceCheck 是否强制检查（设置页面使用）
     */
    fun shouldCheckUpdate(forceCheck: Boolean = false): Boolean {
        // 强制检查时（设置页面）不限制
        if (forceCheck) {
            return true
        }

        val today = getTodayString()
        val lastCheckDate = prefs.getString(KEY_LAST_CHECK_DATE, null)

        return if (lastCheckDate != today) {
            true
        } else {
            false
        }
    }

    /**
     * 标记今天已检查更新（非强制更新时，用户点击取消后调用）
     */
    fun markCheckedToday() {
        prefs.edit().putString(KEY_LAST_CHECK_DATE, getTodayString()).apply()
    }

    /**
     * 获取今天的日期字符串（yyyy-MM-dd）
     */
    private fun getTodayString(): String {
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
        return sdf.format(java.util.Date())
    }

    /**
     * 检查版本更新
     * @param forceCheck 是否强制检查（设置页面使用）
     * @param callback 回调，参数 1：是否有新版本，参数 2：版本信息，参数 3：是否强制更新
     */
    fun checkUpdate(forceCheck: Boolean = false, callback: (Boolean, VersionInfo?, Boolean) -> Unit) {
        pageScope.launch(Dispatchers.IO) {
            try {
                val response: VersionResponse = ApiClient.getVersion()

                if (response.isSuccess() && response.data?.version != null) {
                    val versionInfo = response.data.version

                    // 检查是否已发布
                    if (versionInfo.isPublish != 1) {
                        callback(false, null, false)
                        return@launch
                    }

                    // 获取本地 versionName 对比
                    val localVersionName = getLocalVersionName()

                    val hasUpdate = versionInfo.version != localVersionName

                    val isForceUpdate = versionInfo.isForceUpdate != 0

                    if (hasUpdate) {
                        // 保存当前版本 ID（避免重复提示）
                        prefs.edit().putInt(KEY_LAST_VERSION_ID, versionInfo.id).apply()

                        withContext(Dispatchers.Main) {
                            callback(true, versionInfo, isForceUpdate)
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            callback(false, null, false)
                        }
                    }
                } else {
                    Log.w(TAG, "获取版本信息失败：${response.msg}")
                    callback(false, null, false)
                }
            } catch (e: Exception) {
                Log.e(TAG, "检查更新异常：${e.message}")
                callback(false, null, false)
            }
        }
    }

    /**
     * 获取本地 versionName
     */
    private fun getLocalVersionName(): String {
        return try {
            val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            packageInfo.versionName ?: "0.0"
        } catch (e: Exception) {
            Log.e(TAG, "获取本地版本失败：${e.message}")
            "0.0"
        }
    }

    /**
     * 记录用户已取消本次版本提示
     */
    fun markVersionDismissed(versionId: Int) {
        // 保存已取消的版本 ID，下次不再提示同一个版本
        prefs.edit().putInt(KEY_LAST_VERSION_ID, versionId).apply()
    }

    /**
     * 开始下载 APK
     * @param versionInfo 版本信息
     * @param forceUpdate 是否强制更新（强制更新时不显示通知栏进度）
     */
    fun downloadApk(versionInfo: VersionInfo, forceUpdate: Boolean = false) {
        isForceUpdateMode = forceUpdate

        val downloadUrl = versionInfo.downloadUrl

        // 创建下载请求
        val request = DownloadManager.Request(Uri.parse(downloadUrl)).apply {
            setTitle("auto_step_app 更新下载")
            setDescription("正在下载新版本：${versionInfo.version}")

            // 强制更新时只显示通知，不显示进度（避免干扰对话框）
            if (forceUpdate) {
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            } else {
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            }

            setAllowedOverMetered(true)
            setAllowedOverRoaming(true)
            setMimeType("application/vnd.android.package-archive")

            // 设置下载位置
            val fileName = "auto_step_app_v${versionInfo.version}.apk"
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
        }

        try {
            // 开始下载
            downloadId = downloadManager?.enqueue(request) ?: -1

            if (downloadId != -1L) {

                // 非强制更新时显示通知栏进度
                if (!forceUpdate) {
                    showDownloadNotification(versionInfo.version)
                }

                // 监听下载进度
                startDownloadMonitor()
            } else {
                Log.e(TAG, "创建下载任务失败")
            }
        } catch (e: Exception) {
            Log.e(TAG, "下载 APK 异常：${e.message}", e)
        }
    }

    /**
     * 显示下载通知
     */
    private fun showDownloadNotification(version: String) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("auto_step_app 更新")
            .setContentText("正在下载新版本：$version")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setProgress(100, 0, true) // 不确定进度
            .build()

        notificationManager.notify(NOTIFICATION_DOWNLOAD_ID, notification)
    }

    /**
     * 更新下载进度通知
     */
    private fun updateDownloadProgress(progress: Int) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("auto_step_app 更新")
            .setContentText("正在下载... $progress%")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setProgress(100, progress, false)
            .build()

        notificationManager.notify(NOTIFICATION_DOWNLOAD_ID, notification)
    }

    /**
     * 下载完成通知
     */
    private fun showDownloadCompleteNotification(apkPath: String) {
        val notificationManager = context.getSystemService(NotificationManager::class.java)

        // 点击通知安装 APK
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            val apkUri = getApkUri(apkPath)
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            installIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("下载完成")
            .setContentText("新版本已下载完成，点击安装")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        notificationManager.notify(NOTIFICATION_INSTALL_ID, notification)
    }

    /**
     * 获取 APK 文件的 URI（适配 Android 7.0+）
     */
    private fun getApkUri(apkPath: String): Uri {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            // Android 7.0+ 使用 FileProvider
            androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                File(apkPath)
            )
        } else {
            Uri.fromFile(File(apkPath))
        }
    }

    /**
     * 从 DownloadManager URI 获取实际文件路径
     */
    private fun getApkFilePath(apkUriString: String?): String {
        if (apkUriString.isNullOrBlank()) {
            Log.e(TAG, "APK URI 为空")
            return ""
        }

        val apkUri = Uri.parse(apkUriString)

        // 如果是 file:// 开头，直接返回路径
        if (apkUri.scheme == "file") {
            return apkUri.path ?: ""
        }

        // 如果是 content:// 开头，需要从 MediaStore 获取路径
        if (apkUri.scheme == "content") {
            try {
                val cursor = context.contentResolver.query(apkUri, null, null, null, null)
                cursor?.use {
                    if (it.moveToFirst()) {
                        val columnIndex = it.getColumnIndex("_data")
                        if (columnIndex != -1) {
                            return it.getString(columnIndex)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "获取文件路径失败：${e.message}")
            }
        }

        // 如果都失败了，尝试从 URI 提取路径
        return apkUri.path ?: apkUriString
    }

    /**
     * 监听下载进度
     */
    private fun startDownloadMonitor() {
        monitor?.cancel()
        monitor = downloadScope.launch {
            while (true) {
                try {
                    val query = DownloadManager.Query().setFilterById(downloadId)
                    val cursor: Cursor = downloadManager?.query(query) ?: break

                    try {
                        if (cursor.moveToFirst()) {
                            val statusIndex = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                            val progressIndex = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                            val totalIndex = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                            val localUriIndex = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)

                            val status = cursor.getInt(statusIndex)

                            when (status) {
                                DownloadManager.STATUS_RUNNING -> {
                                    val progress = cursor.getInt(progressIndex)
                                    val total = cursor.getInt(totalIndex)
                                    if (total > 0) {
                                        val percent = (progress * 100 / total)

                                        // 回调进度
                                        withContext(Dispatchers.Main) { onProgressUpdate?.invoke(percent) }

                                        // 非强制更新时更新通知栏
                                        if (!isForceUpdateMode) {
                                            updateDownloadProgress(percent)
                                        }
                                    }
                                }
                                DownloadManager.STATUS_SUCCESSFUL -> {

                                    // 获取下载的文件 URI
                                    val apkUriString = cursor.getString(localUriIndex)

                                    // 获取实际文件路径
                                    val apkPath = getApkFilePath(apkUriString)

                                    // 回调下载完成
                                    withContext(Dispatchers.Main) { onDownloadComplete?.invoke(apkPath) }

                                    // 延迟 1 秒后自动安装（确保文件完全写入）
                                    kotlinx.coroutines.delay(1000)

                                    // 直接拉起安装界面
                                    installApk(apkPath)

                                    // 非强制更新时显示安装通知（作为备用）
                                    if (!isForceUpdateMode) {
                                        showDownloadCompleteNotification(apkPath)
                                    }

                                    break
                                }
                                DownloadManager.STATUS_FAILED -> {
                                    val reasonIndex = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
                                    val reason = cursor.getInt(reasonIndex)
                                    Log.e(TAG, "下载失败，错误码：$reason")
                                    break
                                }
                            }
                        }
                    } finally {
                        cursor.close()
                    }

                    // 每 500ms 检查一次
                    kotlinx.coroutines.delay(500)
                } catch (e: Exception) {
                    Log.e(TAG, "监控下载进度异常：${e.message}")
                    break
                }
            }
        }
    }

    /**
     * 安装 APK（从文件路径）
     */
    fun installApk(apkPath: String) {
        try {

            val file = File(apkPath)

            // 检查文件是否存在，最多重试 3 次
            var retryCount = 0
            while (!file.exists() && retryCount < 3) {
                Log.w(TAG, "APK 文件不存在，等待 500ms 后重试... ($retryCount/3)")
                kotlinx.coroutines.runBlocking {
                    kotlinx.coroutines.delay(500)
                }
                retryCount++
            }

            if (!file.exists()) {
                Log.e(TAG, "APK 文件不存在：$apkPath，重试 3 次后放弃")
                return
            }

            val apkUri = getApkUri(apkPath)

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            // 检查是否有可处理的 Activity
            val resolveInfo = context.packageManager.resolveActivity(intent, 0)
            if (resolveInfo == null) {
                Log.e(TAG, "没有找到可处理 APK 安装的 Activity")
                return
            }

            context.startActivity(intent)

        } catch (e: Exception) {
            Log.e(TAG, "安装 APK 异常：${e.message}", e)
        }
    }

}
