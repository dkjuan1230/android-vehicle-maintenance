package com.dhst.autostep.util

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.dhst.autostep.data.TaskRepository
import com.dhst.autostep.model.TaskModel

/**
 * 本地数据存储管理
 */
object DataManager {
    private const val PREF_NAME = "auto_step_prefs"
    private const val KEY_CAR_MODEL = "last_car_model"
    private const val KEY_CAR_MODEL_ID = "last_car_model_id"  // 新增：保存车型 ID
    
    // 登录相关 key
    private const val KEY_TOKEN = "login_token"
    private const val KEY_USERNAME = "login_username"
    private const val KEY_AVATAR = "login_avatar"
    private const val KEY_IS_LOGGED_IN = "is_logged_in"
    private const val KEY_REMEMBER_ACCOUNT = "remember_account"
    private const val KEY_LAST_ACCOUNT = "last_account"
    private const val KEY_LAST_PASSWORD = "last_password"  // 保存密码
    
    // 上传进度相关 key
    private const val KEY_UPLOAD_PROGRESS_PREFIX = "upload_progress_"
    
    private lateinit var prefs: SharedPreferences
    private val gson = Gson()
    
    private lateinit var tasks: TaskRepository

    @Synchronized fun init(context: Context) {
        if (::tasks.isInitialized) return
        prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        tasks = TaskRepository.open(context.applicationContext, prefs)
    }
    
    /**
     * 保存上次选择的车型
     */
    fun saveLastCarModel(carModel: String) {
        prefs.edit().putString(KEY_CAR_MODEL, carModel).apply()
    }
    
    /**
     * 获取上次选择的车型
     */
    fun getLastCarModel(): String? {
        return prefs.getString(KEY_CAR_MODEL, null)
    }
    
    /**
     * 保存上次选择的车型 ID
     */
    fun saveLastCarModelId(carModelId: String) {
        prefs.edit().putString(KEY_CAR_MODEL_ID, carModelId).apply()
    }
    
    /**
     * 获取上次选择的车型 ID
     */
    fun getLastCarModelId(): String? {
        return prefs.getString(KEY_CAR_MODEL_ID, null)
    }
    
    suspend fun awaitTasks() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        tasks.awaitReady()
    }

    fun clearTasks() = tasks.clear()
    fun getTaskList() = tasks.all()
    fun getTask(taskId: String) = tasks.get(taskId)
    fun getDraft() = tasks.draft()
    fun addTask(task: TaskModel) = tasks.save(task)
    fun updateTask(task: TaskModel) = tasks.save(task, updateOnly = true)
    fun deleteTask(taskId: String) = tasks.delete(taskId)

    fun saveDraft(task: TaskModel) {
        tasks.save(task.copy(isDraft = true, lastModified = System.currentTimeMillis()))
    }

    /**
     * 删除草稿
     */
    fun deleteDraft(taskId: String) {
        val task = getTask(taskId)
        if (task?.isDraft == true) {
            deleteTask(taskId)
            // 清理上传进度
            clearUploadProgress(taskId)
        }
    }
    
    // ==================== 登录管理 ====================
    
    /**
     * 保存登录信息
     */
    fun saveLoginInfo(token: String, username: String, avatar: String) {
        prefs.edit().apply {
            putString(KEY_TOKEN, token)
            putString(KEY_USERNAME, username)
            putString(KEY_AVATAR, avatar)
            putBoolean(KEY_IS_LOGGED_IN, true)
            apply()
        }
    }
    
    /**
     * 获取 Token
     */
    fun getToken(): String? {
        return prefs.getString(KEY_TOKEN, null)
    }
    
    /**
     * 获取用户名
     */
    fun getUsername(): String? {
        return prefs.getString(KEY_USERNAME, null)
    }
    
    /**
     * 检查是否已登录
     */
    fun isLoggedIn(): Boolean {
        return prefs.getBoolean(KEY_IS_LOGGED_IN, false) && !getToken().isNullOrEmpty()
    }
    
    /**
     * 清除登录信息（登出）
     */
    fun clearLoginInfo() {
        prefs.edit().apply {
            remove(KEY_TOKEN)
            remove(KEY_USERNAME)
            remove(KEY_AVATAR)
            putBoolean(KEY_IS_LOGGED_IN, false)
            apply()
        }
    }
    
    /**
     * 保存记住账号设置
     */
    fun saveRememberAccount(remember: Boolean, account: String = "", password: String = "") {
        prefs.edit().apply {
            putBoolean(KEY_REMEMBER_ACCOUNT, remember)
            if (remember) {
                putString(KEY_LAST_ACCOUNT, account)
                if (password.isNotEmpty()) {
                    putString(KEY_LAST_PASSWORD, password)
                }
            } else {
                remove(KEY_LAST_ACCOUNT)
                remove(KEY_LAST_PASSWORD)
            }
            apply()
        }
    }
    
    /**
     * 是否记住账号
     */
    fun isRememberAccount(): Boolean {
        return prefs.getBoolean(KEY_REMEMBER_ACCOUNT, false)
    }
    
    /**
     * 获取上次登录的账号
     */
    fun getLastAccount(): String? {
        return prefs.getString(KEY_LAST_ACCOUNT, null)
    }
    
    /**
     * 获取上次登录的密码
     */
    fun getLastPassword(): String? {
        return prefs.getString(KEY_LAST_PASSWORD, null)
    }
    
    // ==================== 上传进度管理 ====================
    
    /**
     * 保存上传进度（每上传成功一张图片调用一次）
     * @param taskId 任务 ID
     * @param imageMap 已上传成功的图片映射（本地路径 -> 服务器 URL）
     * @param stepIndex 当前步骤索引
     * @param imageIndex 当前图片索引
     */
    fun saveUploadProgress(taskId: String, imageMap: Map<String, String>, 
                           stepIndex: Int, imageIndex: Int) {
        val progress = com.dhst.autostep.model.UploadProgress(
            taskId = taskId,
            uploadedImages = imageMap,
            lastStepIndex = stepIndex,
            lastImageIndex = imageIndex,
            timestamp = System.currentTimeMillis()
        )
        val json = gson.toJson(progress)
        prefs.edit().putString(KEY_UPLOAD_PROGRESS_PREFIX + taskId, json).apply()
    }
    
    /**
     * 获取上传进度
     * @param taskId 任务 ID
     * @return 上传进度对象，如果不存在返回 null
     */
    fun getUploadProgress(taskId: String): com.dhst.autostep.model.UploadProgress? {
        val json = prefs.getString(KEY_UPLOAD_PROGRESS_PREFIX + taskId, null) ?: return null
        return try {
            gson.fromJson(json, com.dhst.autostep.model.UploadProgress::class.java)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
    
    /**
     * 清理上传进度（提交成功后调用）
     * @param taskId 任务 ID
     */
    fun clearUploadProgress(taskId: String) {
        prefs.edit().remove(KEY_UPLOAD_PROGRESS_PREFIX + taskId).apply()
    }
    
    /**
     * 清理所有上传进度（可选，用于清理过期数据）
     */
    fun clearAllUploadProgress() {
        val editor = prefs.edit()
        prefs.all.keys.forEach { key ->
            if (key.startsWith(KEY_UPLOAD_PROGRESS_PREFIX)) {
                editor.remove(key)
            }
        }
        editor.apply()
    }
}
