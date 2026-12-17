package com.dhst.autostep

import android.util.Log
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.widget.ProgressBar
import android.app.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.dhst.autostep.manager.StepImages
import com.dhst.autostep.manager.StepTimer
import com.dhst.autostep.manager.TaskSubmission
import com.dhst.autostep.manager.snapshotSteps
import com.dhst.autostep.manager.synced
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.lifecycleScope
import androidx.activity.viewModels
import androidx.core.widget.doAfterTextChanged
import com.dhst.autostep.manager.resolveBrand
import com.dhst.autostep.manager.EditorViewModel
import com.dhst.autostep.manager.toEditor
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.content.Intent
import android.view.Menu
import android.view.MenuItem
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import com.dhst.autostep.adapter.StepAdapter
import com.dhst.autostep.api.ApiClient
import com.dhst.autostep.model.BrandVS
import com.dhst.autostep.model.StepModel
import com.dhst.autostep.model.TaskModel
import com.dhst.autostep.util.DataManager
import com.dhst.autostep.util.PermissionHelper
import com.dhst.autostep.util.VoiceRecognizer
import com.dhst.autostep.util.UpdateManager
import com.dhst.autostep.dialog.UpdateDialog
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.*

class MainActivity : AppCompatActivity() {
    companion object {
        private const val TAG = "startimer"
    }

    /**
     * 显示提示消息（使用 Snackbar，锚定在底部按钮栏上方）
     * @param marginBottomDp 距离底部按钮栏的额外边距（dp），默认 50dp
     */
    private fun showToast(message: String, duration: Int = Snackbar.LENGTH_SHORT, marginBottomDp: Int = 50) {
        // 使用根布局作为锚点，确保 Snackbar 始终可用
        val rootView = findViewById<android.view.View>(android.R.id.content)
        val marginBottomPx = (marginBottomDp * resources.displayMetrics.density).toInt()
        val snackbar = Snackbar.make(rootView, message, duration)
        // 锚定在底部按钮栏上方
        snackbar.anchorView = findViewById<android.view.View>(R.id.ll_bottom)
        // 通过翻译 Y 轴来设置额外边距（向上移动）
        snackbar.view.translationY = -marginBottomPx.toFloat()
        snackbar.setBackgroundTint(android.graphics.Color.parseColor("#323232"))
        snackbar.setTextColor(android.graphics.Color.WHITE)
        snackbar.show()
    }

    /**
     * 显示提示消息（资源 ID 版本）
     */
    private fun showToast(messageId: Int, duration: Int = Snackbar.LENGTH_SHORT) {
        showToast(getString(messageId), duration)
    }

    /**
     * 显示验证错误提示（红色背景）
     * @param message 错误消息
     * @param duration 显示时长
     */
    private fun showValidationError(message: String, duration: Int = Snackbar.LENGTH_LONG) {
        val rootView = findViewById<android.view.View>(android.R.id.content)
        val snackbar = Snackbar.make(rootView, message, duration)
        snackbar.anchorView = findViewById<android.view.View>(R.id.ll_bottom)
        snackbar.view.translationY = -(50 * resources.displayMetrics.density).toInt().toFloat()
        // 红色背景
        snackbar.setBackgroundTint(android.graphics.Color.parseColor("#FF5252"))
        snackbar.setTextColor(android.graphics.Color.WHITE)
        snackbar.show()
    }

    /**
     * 显示/隐藏录音状态标签
     */
    private fun showRecordingLabel(show: Boolean) {
        runOnUiThread {
            tvRecordingLabel.visibility = if (show) android.view.View.VISIBLE else android.view.View.GONE
        }
    }

    private lateinit var recyclerView: RecyclerView
    private lateinit var stepAdapter: StepAdapter
    private lateinit var toolbar: MaterialToolbar
    private lateinit var carModelCard: com.google.android.material.card.MaterialCardView
    private lateinit var carModelText: TextView
    private lateinit var groupModelCard: com.google.android.material.card.MaterialCardView
    private lateinit var groupModelText: TextView
    private lateinit var maintainItemCard: com.google.android.material.card.MaterialCardView
    private lateinit var maintainItemText: TextView
    private lateinit var taskNameInput: TextInputEditText
    private lateinit var btnTaskVoice: ImageButton
    private lateinit var btnSubmit: Button
    private lateinit var btnStopTimer: Button
    private lateinit var btnActTimer: Button
    private lateinit var btnRecord: com.google.android.material.floatingactionbutton.FloatingActionButton
    private lateinit var tvRecordingLabel: TextView

    // 进度条对话框
    private var progressDialog: AlertDialog? = null
    private var progressBar: ProgressBar? = null
    private var tvProgressText: TextView? = null
    private var tvProgressDetail: TextView? = null

    private val editor by viewModels<EditorViewModel>()
    private val brandList = mutableListOf<BrandVS>()
    private var selectedBrand: BrandVS? = null

    // 车型分组相关
    private var groupSn: String = ""  // 选中的分组 ID
    private var groupName: String = ""  // 选中的分组名称

    private val steps = mutableListOf<StepModel>()
    private var currentStepIndex = 0
    private var isRecording = false

    private var recordingStepIndex = -1  // 正在录音的步骤索引
    private var timingStepIndex = -1     // 正在计时的步骤索引
    private var pausedStepIndex = -1     // 已被暂停计时的步骤索引（-1 表示没有暂停中的步骤）
    private var photoTargetStepIndex = -1  // 拍照目标步骤索引（用于语音拍照）

    private val carModels = listOf("C37TB", "C46DB", "BJ30", "BJ60")

    // 当前任务相关
    private var currentTaskId: String? = null
    private var draftTaskId: String? = null
    private var currentCarModel: String = ""
    private var currentTaskName: String = ""
    private var isReadOnlyMode = false  // 已同步状态只读

    // Activity 结果处理
    private val historyLauncher = registerForActivityResult(StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            // 从历史记录打开任务
            result.data?.getStringExtra("open_task_id")?.let { taskId ->
                loadTask(taskId)
            }
        }
    }

    // 详情页返回启动器
    private val detailLauncher = registerForActivityResult(StartActivityForResult()) { result ->

        if (result.resultCode == TaskDetailActivity.RESULT_SUBMITTED) {
            result.data?.let { data ->
                // 详情页点击提交后返回，加载任务数据并提交
                data.getStringExtra("open_task_id")?.let { taskId ->
                    // 从详情页传来的数据
                    val carModel = data.getStringExtra("task_car_model") ?: ""
                    val taskName = data.getStringExtra("task_name") ?: ""
                    val carModelId = data.getStringExtra("task_car_model_id")
                    val groupSn = data.getStringExtra("task_group_sn") ?: ""
                    val groupName = data.getStringExtra("task_group_name") ?: ""
                    val maintainItemId = data.getStringExtra("task_maintain_item_id") ?: ""

                    // 加载任务并准备提交
                    loadTaskForSubmit(taskId, carModel, taskName, carModelId, groupSn, groupName, maintainItemId)
                } ?: run {
                }
            } ?: run {
            }
        }
    }

    // 登录启动器
    private val loginLauncher = registerForActivityResult(StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            // 登录成功，重新加载车型列表或刷新 UI
            showToast("登录成功")
        }
    }

    private lateinit var voiceRecognizer: VoiceRecognizer
    private lateinit var updateManager: UpdateManager
    private var photoFile: File? = null

    private val stepTimer = StepTimer()
    private val stepImages by lazy { StepImages(applicationContext) }
    private var timerJob: kotlinx.coroutines.Job? = null

    private fun startTimerUpdates(index: Int) {
        timerJob?.cancel()
        val step = steps[index]
        timerJob = lifecycleScope.launch {
            var ticks = 0
            while (step.isTiming && steps.getOrNull(index) === step) {
                kotlinx.coroutines.delay(1000)
                if (stepTimer.tick(step)) {
                    stepAdapter.notifyItemChanged(index, "UPDATE_TIMER")
                    if (++ticks % 5 == 0) saveDraft()
                }
            }
        }
    }

    private fun resetTimer() {
        timerJob?.cancel()
        timerJob = null
        stepTimer.reset()
    }

    // 相机启动器 (修改后)
    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            photoFile?.let { file ->
                // 使用 Handler 延迟执行，避开生命周期导致的布局冲突
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (photoTargetStepIndex >= 0 && photoTargetStepIndex < steps.size) {
                        addPhotoToStep(photoTargetStepIndex, file.absolutePath)
                        photoTargetStepIndex = -1
                    } else {
                        addPhotoToCurrentStep(file.absolutePath)
                    }
                }
            }
        }
    }

    // 图片选择器启动器（从相册选择）
    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { selectedUri ->
            val imageFile = stepImages.importPhoto(selectedUri)
            if (imageFile != null) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (photoTargetStepIndex >= 0 && photoTargetStepIndex < steps.size) {
                        addPhotoToStep(photoTargetStepIndex, imageFile.absolutePath)
                        photoTargetStepIndex = -1
                    } else {
                        addPhotoToCurrentStep(imageFile.absolutePath)
                    }
                }
            }
        }
    }

    // 权限请求启动器
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        permissions.entries.forEach {
            when (it.key) {
                Manifest.permission.CAMERA -> {
                    if (it.value) {
                        // 使用已保存的 photoTargetStepIndex（如果有）
                        takePhoto(if (photoTargetStepIndex >= 0) photoTargetStepIndex else null)
                    } else {
                        showToast(R.string.camera_permission_required)
                        photoTargetStepIndex = -1  // 重置
                    }
                }
                Manifest.permission.RECORD_AUDIO -> {
                    if (!it.value) {
                        showToast(R.string.microphone_permission_required)
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // 初始化数据管理器
        DataManager.init(this)

        // 提前初始化语音识别（SDK 需要时间异步初始化）
        voiceRecognizer = VoiceRecognizer(this, editor::loadConfig)

        initViews()
        initRecyclerView()
        initListeners()

        updateManager = UpdateManager(this)

        val draft = DataManager.getDraft()
        restoreLastCarModel(draft == null)
        if (draft != null) {
            // 加载草稿
            loadDraft(draft)
        } else {
            // 没有草稿，初始化第一步
            addStep()
        }
        taskNameInput.doAfterTextChanged { scheduleDraft() }

        // 检查版本更新（延迟 1 秒，避免阻塞 UI）
        lifecycleScope.launch {
            kotlinx.coroutines.delay(1000)
            checkVersionUpdate()
        }
    }

    private fun initViews() {
        toolbar = findViewById(R.id.toolbar)
        toolbar.title = "拆装记录"
        // 设置菜单图标为白色
        toolbar.overflowIcon = ContextCompat.getDrawable(this, R.drawable.ic_more_vert)
        toolbar.overflowIcon?.setTint(android.graphics.Color.WHITE)
        // 设置菜单点击
        toolbar.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.action_rerecord -> {
                    confirmRerecord()
                    true
                }
                R.id.action_history -> {
                    openHistoryList()
                    true
                }
                R.id.action_settings -> {
                    openSettings()
                    true
                }
                else -> false
            }
        }

        recyclerView = findViewById(R.id.recyclerView)
        carModelCard = findViewById(R.id.carModelCard)
        carModelText = findViewById(R.id.carModelText)
        groupModelCard = findViewById(R.id.groupModelCard)
        groupModelText = findViewById(R.id.groupModelText)
        maintainItemCard = findViewById(R.id.maintainItemCard)
        maintainItemText = findViewById(R.id.maintainItemText)
        taskNameInput = findViewById(R.id.taskNameInput)
        btnTaskVoice = findViewById(R.id.btnTaskVoice)
        btnSubmit = findViewById(R.id.btnSubmit)
        btnStopTimer = findViewById(R.id.btnStopTimer)
        btnActTimer = findViewById(R.id.btnActTimer)
        btnRecord = findViewById(R.id.btnRecord)
        tvRecordingLabel = findViewById(R.id.tvRecordingLabel)

        // 车型选择器
        carModelCard.setOnClickListener {
            showCarModelPicker()
        }

        // 车型分组选择器
        groupModelCard.setOnClickListener {
            showGroupPicker()
        }

        // 维修项选择器
        maintainItemCard.setOnClickListener {
            showMaintainItemPicker()
        }
    }

    /**
     * 清空分组和维修项数据（当车型改变时调用）
     */
    private fun clearGroupAndMaintainItem() {
        // 清空分组
        groupSn = ""
        groupName = ""
        groupModelText.text = "请选择分组"

        // 清空维修项
        clearMaintainItem()
    }

    /**
     * 清空维修项数据（当分组改变时调用）
     */
    private fun clearMaintainItem() {
        maintainItemId = ""
        maintainItemText.text = "请选择维修项"
    }

    private fun initRecyclerView() {
        stepAdapter = StepAdapter(
            steps = steps,
            onItemClick = { stepIndex ->
                // 步骤点击事件（切换到该步骤）
                currentStepIndex = stepIndex
            },
            onCameraClick = { stepIndex ->
                // 拍照 - 使用 targetStepIndex 确保照片添加到正确的步骤
                takePhoto(stepIndex)
            },
            onUploadClick = { stepIndex ->
                // 从相册选择图片 - 使用 targetStepIndex 确保图片添加到正确的步骤
                photoTargetStepIndex = stepIndex
                pickImageLauncher.launch("image/*")
            },
            onVoiceClick = { stepIndex ->
                // 语音输入（点击事件，兼容旧逻辑）
                currentStepIndex = stepIndex
                // 只启动语音识别，不控制计时（计时由 Adapter 处理）
                startVoiceRecognitionOnly(stepIndex)
            },
            onVoiceTouch = { stepIndex, isDown ->
                // 语音按钮触摸事件（按下/释放）
                currentStepIndex = stepIndex
                if (isDown) {
                    startVoiceRecording(stepIndex)
                } else {
                    stopVoiceRecording(stepIndex)
                }
            },
            onDeleteImageClick = { stepIndex, imageIndex ->
                // 删除图片
                deleteImage(stepIndex, imageIndex)
            },
            onStartTimer = { stepIndex ->
                // 启动步骤计时
                startStepTimer(stepIndex)
            },
            onTextEdited = ::scheduleDraft,
            onStepEdited = ::saveDraft,
            onStepRemoved = ::onStepRemoved
        )
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = stepAdapter
        recyclerView.isNestedScrollingEnabled = false
        // 禁用默认动画，防止 notifyItemChanged 引起的布局测量跳动（配合焦点清除，双重保障）
        recyclerView.itemAnimator = null
    }

    private fun initListeners() {
        // 停止计时
        btnStopTimer.setOnClickListener {
            stopCurrentTimer()
        }

        // 暂停 / 恢复计时（切换按钮）
        btnActTimer.setOnClickListener {
            pauseOrResumeTimer()
        }

        // 提交
        btnSubmit.setOnClickListener {
            submitAll()
        }

        // 任务名称语音输入（按下录音，释放显示文字）
        btnTaskVoice.setOnTouchListener { v, event ->
            when (event.action) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    startTaskNameVoiceRecording()
                    true
                }
                android.view.MotionEvent.ACTION_UP -> {
                    stopTaskNameVoiceRecording()
                    true
                }
                else -> false
            }
        }

        // 悬浮录音按钮（按下录音，释放停止）
        // 始终针对最后一条 item，不受其他 item 语音按钮影响
        btnRecord.setOnTouchListener { v, event ->
            when (event.action) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    // 步骤列表为空时先补一条空白步骤，避免 steps.size - 1 计算出 -1
                    if (steps.isEmpty()) {
                        addStep()
                    }
                    // 始终使用最后一条步骤的索引
                    val lastStepIndex = steps.size - 1
                    startVoiceRecording(lastStepIndex)
                    true
                }
                android.view.MotionEvent.ACTION_UP -> {
                    // 始终使用最后一条步骤的索引
                    val lastStepIndex = steps.size - 1
                    if (lastStepIndex >= 0) {
                        stopVoiceRecording(lastStepIndex)
                    }
                    true
                }
                else -> false
            }
        }

        // 删除：任务名称输入框文本变化监听（不再作为计时触发条件）
    }

    /**
     * 显示维修项选择弹框
     */
    private fun showMaintainItemPicker() {
        // 必须先选择车型
        if (selectedBrand == null) {
            showToast("请先选择车型")
            return
        }

        // 必须先选择车型分组
        if (groupSn.isEmpty()) {
            showToast("请先选择车型分组")
            return
        }

        showToast("正在加载维修项列表...")
        loadMaintainItemList()
    }

    /**
     * 加载维修项列表
     */
    private fun loadMaintainItemList() {
        if (selectedBrand == null) {
            showToast("请先选择车型")
            return
        }

        if (groupSn.isEmpty()) {
            showToast("请先选择分组")
            return
        }

        showToast("正在加载维修项列表...")

        lifecycleScope.launch {
            try {
                val vsId = selectedBrand!!.id.toString()

                val response = editor.cars.items(vsId, groupSn)

                // 检查 token 失效
                if (checkTokenAndRedirect(response.code, response.msg)) {
                    return@launch
                }

                // 使用 API 返回的真实数据
                if (response.isSuccess() && response.getItemList() != null && response.getItemList()!!.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        showMaintainItemPickerDialog(response.getItemList()!!)
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        showToast("当前车型分组下没有维修项数据")
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                showToast("网络错误：${e.message}")
            }
        }
    }

    // 保存选中的维修项 ID（用于 draft_id）
    private var maintainItemId: String = ""

    /**
     * 显示维修项选择对话框
     */
    private fun showMaintainItemPickerDialog(itemList: List<com.dhst.autostep.model.MaintainItem>) {
        val builder = androidx.appcompat.app.AlertDialog.Builder(this, androidx.appcompat.R.style.Theme_AppCompat_Light_Dialog_Alert)
        builder.setTitle("选择维修项")

        val itemArray = itemList.map { it.itemName }.toTypedArray()
        builder.setItems(itemArray) { _, which ->
            val selectedItem = itemList[which]
            // 更新 UI 显示
            maintainItemText.text = selectedItem.itemName
            // 保存选中的维修项 ID（用于 draft_id）
            maintainItemId = selectedItem.id.toString()
            // 自动填充到 taskNameInput
            taskNameInput.setText(selectedItem.itemName)
            saveDraft()
        }
        builder.setNegativeButton("取消", null)
        builder.show()
    }

    private fun showCarModelPicker() {
        // 如果品牌列表为空，先加载
        if (brandList.isEmpty()) {
            showToast("正在加载车型列表...")
            loadBrandListForPicker()
            // loadBrandListForPicker 会在加载完成后自动打开弹框
            return
        }

        // 显示车型选择弹框（使用浅色主题避免真机上黑色背景 + 黑色文字）
        val builder = androidx.appcompat.app.AlertDialog.Builder(this, androidx.appcompat.R.style.Theme_AppCompat_Light_Dialog_Alert)
        builder.setTitle(R.string.select_car_model)

        val carModelArray = brandList.map { it.vsCode }.toTypedArray()
        builder.setItems(carModelArray) { _, which ->
            val selectedModel = brandList[which].vsCode
            val selectedBrandId = brandList[which].id.toString()
            val oldBrandId = selectedBrand?.id?.toString()

            // 判断是否更换了车型
            val isCarModelChanged = (oldBrandId != selectedBrandId)

            carModelText.text = selectedModel
            currentCarModel = selectedModel
            // 保存选中的品牌 ID 用于提交
            selectedBrand = brandList[which]
            // 保存上次选择的车型
            DataManager.saveLastCarModel(selectedModel)
            // 保存上次选择的车型 ID
            DataManager.saveLastCarModelId(selectedBrandId)

            // 如果更换了车型，清空分组和维修项
            if (isCarModelChanged) {
                clearGroupAndMaintainItem()
            }
            saveDraft()
        }
        builder.show()
    }

    /**
     * 检查 token 是否失效，如果失效则跳转登录
     * @return true 表示 token 失效已处理，false 表示 token 有效
     */
    private fun checkTokenAndRedirect(responseCode: Int, responseMsg: String): Boolean {
        val isTokenInvalid = responseCode == -1 || 
                             responseMsg.contains("token", ignoreCase = true) ||
                             responseMsg.contains("令牌", ignoreCase = true) ||
                             responseMsg.contains("无效", ignoreCase = true) ||
                             responseMsg.contains("过期", ignoreCase = true)

        if (isTokenInvalid) {
            showToast("登录已过期，请重新登录")
            DataManager.clearLoginInfo()
            ApiClient.clearToken()
            val loginIntent = Intent(this@MainActivity, LoginActivity::class.java)
            loginLauncher.launch(loginIntent)
            return true
        }
        return false
    }

    /**
     * 显示分组选择弹框（第一级：车型分组列表）
     */
    private fun showGroupPicker() {
        // 必须先选择车型
        if (selectedBrand == null) {
            showToast("请先选择车型")
            return
        }

        showToast("正在加载分组列表...")
        loadGroupList()
    }

    /**
     * 加载分组列表
     */
    private fun loadGroupList() {
        if (selectedBrand == null) return

        lifecycleScope.launch {
            try {
                val vsId = selectedBrand!!.id.toString()

                val response = editor.cars.groups(vsId)

                // 检查 token 失效
                if (checkTokenAndRedirect(response.code, response.msg)) {
                    return@launch
                }

                if (response.isSuccess() && response.getGroupList() != null && response.getGroupList()!!.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        showGroupPickerDialog(response.getGroupList()!!)
                    }
                } else {
                    showToast("加载分组列表失败：${response.msg}")
                }
            } catch (e: Exception) {
                e.printStackTrace()
                showToast("网络错误：${e.message}")
            }
        }
    }

    /**
     * 显示分组选择对话框
     */
    private fun showGroupPickerDialog(groupList: List<com.dhst.autostep.model.VsGroupItem>) {
        val oldGroupSn = groupSn

        val dialog = com.dhst.autostep.dialog.GroupPickerDialog(
            context = this,
            groupList = groupList,
            onGroupSelected = { selectedItem ->
                // 选中第二级的 item，保存 id 到 group_sn
                groupSn = selectedItem.id
                groupName = selectedItem.name
                // 更新 UI 显示
                groupModelText.text = groupName

                // 判断是否更换了分组
                val isGroupChanged = (oldGroupSn != groupSn)

                // 如果更换了分组，清空维修项
                if (isGroupChanged) {
                    clearMaintainItem()
                }
                saveDraft()
            }
        )
        dialog.show()
    }

    /**
     * 恢复上次选择的车型
     */
    private fun restoreLastCarModel(restoreSelection: Boolean) {
        val model = DataManager.getLastCarModel()
        if (restoreSelection && !model.isNullOrBlank()) {
            carModelText.text = model
            currentCarModel = model
            selectedBrand = localBrand(model, null)
        }
        lifecycleScope.launch {
            try {
                val response = editor.cars.brands()
                if (checkTokenAndRedirect(response.code, response.msg)) return@launch
                if (response.isSuccess()) response.getBrandList()?.let { cacheBrands(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "预加载车型失败，保留本地车型", e)
            }
        }
    }

    private fun localBrand(model: String, id: String?) = resolveBrand(
        model, id, DataManager.getLastCarModel(), DataManager.getLastCarModelId(), brandList
    )

    private fun cacheBrands(brands: List<BrandVS>) {
        brandList.clear()
        brandList.addAll(brands)
        // 延迟返回的列表只补全缺失的 ID，不能覆盖草稿或用户刚刚选中的车型。
        if (selectedBrand == null) {
            selectedBrand = localBrand(carModelText.text.toString().trim(), null)
            if (selectedBrand != null && draftTaskId != null) saveDraft()
        }
    }

    /**
     * 加载品牌车型列表（用于车型选择弹框）
     */
    private fun loadBrandListForPicker() {
        lifecycleScope.launch {
            try {
                val response = editor.cars.brands()

                // 检测 token 失效，使用统一处理函数
                if (checkTokenAndRedirect(response.code, response.msg)) {
                    return@launch
                }

                if (response.isSuccess() && response.getBrandList() != null) {
                    cacheBrands(response.getBrandList()!!)

                    // 重新打开弹框
                    showCarModelPicker()

                    showToast("加载成功：${brandList.size} 个车型")
                } else {
                    showToast("加载失败：${response.msg}")
                }
            } catch (e: Exception) {
                showToast("加载失败：${e.message}")
            }
        }
    }

    /**
     * 打开拆卸项列表
     */
    private fun openHistoryList() {
        val intent = Intent(this, HistoryListActivity::class.java)
        historyLauncher.launch(intent)
    }

    /**
     * 打开设置页面
     */
    private fun openSettings() {
        val intent = Intent(this, SettingsActivity::class.java)
        startActivity(intent)
    }

    /**
     * 加载草稿
     */
    private fun loadDraft(draft: TaskModel) {
        currentTaskId = draft.id
        draftTaskId = currentTaskId
        currentCarModel = draft.carModel
        currentTaskName = draft.taskName

        selectedBrand = localBrand(draft.carModel, draft.carModelId)
        carModelText.text = draft.carModel
        taskNameInput.setText(draft.taskName)

        // 恢复分组和维修项
        if (!draft.groupSn.isNullOrEmpty()) {
            groupSn = draft.groupSn
            groupName = draft.groupName ?: ""
            groupModelText.text = groupName
        }

        if (!draft.maintainItemId.isNullOrEmpty()) {
            maintainItemId = draft.maintainItemId
            maintainItemText.text = draft.taskName  // 维修项名称就是 taskName
        }

        // 加载步骤
        steps.clear()
        resetTimer()
        timingStepIndex = -1
        pausedStepIndex = -1
        stepAdapter.setTimingStep(-1)
        updateTimerButton()
        draft.steps.forEach { stepData ->
            steps.add(stepData.toEditor())
        }
        stepAdapter.notifyDataSetChanged()

        showToast("已加载上次未完成的操作记录")
    }

    private var pendingDraft: kotlinx.coroutines.Job? = null
    private var submitting = false

    private fun cancelPendingDraft() {
        pendingDraft?.cancel()
        pendingDraft = null
    }

    private fun scheduleDraft() {
        cancelPendingDraft()
        if (isReadOnlyMode || submitting) return
        pendingDraft = lifecycleScope.launch {
            kotlinx.coroutines.delay(400)
            pendingDraft = null
            saveDraft()
        }
    }

    override fun onPause() {
        if (pendingDraft != null || timingStepIndex >= 0) saveDraft()
        super.onPause()
    }

    private fun saveDraft() {
        cancelPendingDraft()
        if (isReadOnlyMode || submitting) return
        val carModel = carModelText.text.toString().trim()
        val taskName = taskNameInput.text.toString().trim()
        if (carModel.isEmpty() || carModel == "请选择车型") return
        if (currentTaskId == null && taskName.isBlank() &&
            steps.none { it.text.isNotBlank() || it.images.isNotEmpty() || it.duration > 0 || it.isTiming || it.isBigStep }
        ) return
        steps.getOrNull(timingStepIndex)?.let { stepTimer.tick(it) }
        persistEditor(taskSnapshot(carModel, taskName))
    }

    private fun persistEditor(task: TaskModel) {
        // 失败历史记录仍留在历史列表，不把已提交或只读记录改成草稿。
        if (isReadOnlyMode || task.isSynced) return
        if (!task.isDraft) {
            DataManager.updateTask(task)
            return
        }
        DataManager.saveDraft(task)
        currentTaskId = task.id
        draftTaskId = task.id
    }

    private fun onStepRemoved(index: Int) {
        fun shifted(old: Int) = when {
            old == index -> -1
            old > index -> old - 1
            else -> old
        }
        currentStepIndex = (if (currentStepIndex > index) currentStepIndex - 1 else currentStepIndex)
            .coerceIn(0, steps.lastIndex.coerceAtLeast(0))
        pausedStepIndex = shifted(pausedStepIndex)
        photoTargetStepIndex = shifted(photoTargetStepIndex)
        if (timingStepIndex == index) resetTimer()
        val previous = timingStepIndex
        timingStepIndex = shifted(previous)
        if (timingStepIndex >= 0 && previous != timingStepIndex) startTimerUpdates(timingStepIndex)
        stepAdapter.setTimingStep(if (timingStepIndex >= 0) timingStepIndex else pausedStepIndex)
        updateTimerButton()
        saveDraft()
    }

    /**
     * 确认重新录制
     * 逻辑：检查是否有有效内容（步骤有文本/图片 或 任务名称不为空）
     *       没有内容直接重新录制，有内容弹框确认
     */
    private fun confirmRerecord() {
        // 检查是否有有效内容
        val hasValidContent = steps.any { it.text.isNotBlank() || it.images.isNotEmpty() } ||
                              taskNameInput.text.toString().isNotBlank()

        if (!hasValidContent) {
            // 没有有效内容，直接重新录制
            rerecord()
            return
        }

        // 有有效内容，弹框确认
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("确认重新录制")
            .setMessage("检测到已有草稿，你确认要重新录制吗？")
            .setPositiveButton("确定") { _, _ ->
                rerecord()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /**
     * 重新录制（清除所有步骤和数据，重新开始）
     */
    private fun rerecord() {
        // 先清空任务 ID，防止 saveDraft() 使用旧 ID 覆盖数据
        if (draftTaskId != null){
            currentTaskId = draftTaskId
        }

        // 删除草稿（使用保存的旧 ID）
        currentTaskId?.let { id ->
            DataManager.deleteDraft(id)
        }
        currentTaskId = null
        draftTaskId = null

        // 旧草稿已删除，停止调度时不能再次保存它。
        timingStepIndex = -1
        // 重置暂停状态
        pausedStepIndex = -1
        resetTimer()
        stepAdapter.setTimingStep(-1)
        updateTimerButton()

        // 清空步骤列表
        steps.clear()

        // 添加一条空白步骤
        val newStep = StepModel(
            stepNo = 1,
            text = "",
            images = mutableListOf(),
            duration = 0,
            isTiming = false,
            isBigStep = false
        )
        steps.add(newStep)
        currentStepIndex = 0

        // 清空任务名称
        taskNameInput.setText("")

        // 保留车型和分组选择，不清空
        // carModelText.text 保持不变
        // groupModelText.text 保持不变
        // selectedBrand 保持不变
        // groupSn 和 groupName 保持不变
        // selectedBrand 保持不变

        // 重置只读模式
        cancelPendingDraft()
        isReadOnlyMode = false

        // 通知适配器刷新（使用 notifyDataSetChanged 避免崩溃）
        stepAdapter.notifyDataSetChanged()

        // 更新工具栏标题
        updateToolbarTitle()

        showToast("已清空，可以重新开始录制")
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

        // 保存草稿
        saveDraft()
        // 执行返回
        super.onBackPressed()
    }

    /**
     * 拦截全局触摸事件（核心修复点）
     * 当用户点击 EditText 以外的区域（如准备滑动列表）时，清除焦点并隐藏软键盘。
     * 这样不仅符合正常交互逻辑，还能彻底切断定时器刷新导致的列表强制回弹。
     */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.action == android.view.MotionEvent.ACTION_DOWN) {
            val v = currentFocus
            if (v is EditText) {
                val outRect = android.graphics.Rect()
                v.getGlobalVisibleRect(outRect)
                // 如果触摸点不在当前聚焦的文本框内，说明用户在进行其他操作（如滑动）
                if (!outRect.contains(ev.rawX.toInt(), ev.rawY.toInt())) {
                    v.clearFocus() // 清除焦点
                    // 隐藏软键盘
                    val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                    imm.hideSoftInputFromWindow(v.windowToken, 0)
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    /**
     * 加载任务（从历史记录打开）
     */
    private fun loadTask(taskId: String) {
        val task = DataManager.getTask(taskId) ?: return

        currentTaskId = task.id
        currentCarModel = task.carModel
        currentTaskName = task.taskName
        isReadOnlyMode = task.isSynced

        // 设置 UI - 车型
        carModelText.text = task.carModel

        // 恢复车型 ID（如果有）
        selectedBrand = localBrand(task.carModel, task.carModelId)

        // 恢复分组信息（如果有）
        if (!task.groupSn.isNullOrEmpty()) {
            groupSn = task.groupSn
            groupName = task.groupName ?: ""
            groupModelText.text = groupName
        }

        // 恢复维修项信息（如果有）
        if (!task.maintainItemId.isNullOrEmpty()) {
            maintainItemId = task.maintainItemId
            maintainItemText.text = task.taskName  // 维修项名称就是 taskName
            taskNameInput.setText(task.taskName)
        } else {
            taskNameInput.setText(task.taskName)
        }

        // 加载步骤
        steps.clear()
        resetTimer()
        timingStepIndex = -1
        pausedStepIndex = -1
        stepAdapter.setTimingStep(-1)
        updateTimerButton()
        task.steps.forEach { stepData ->
            steps.add(stepData.toEditor())
        }
        stepAdapter.notifyDataSetChanged()

        cancelPendingDraft()
        // 如果是只读模式，隐藏所有编辑按钮
        updateUIForReadOnly(isReadOnlyMode)

        showToast("已加载任务：${task.taskName}")
    }

    /**
     * 加载任务用于提交（从详情页返回）
     */
    private fun loadTaskForSubmit(taskId: String, carModel: String, taskName: String, 
                                   carModelId: String?, groupSn: String, groupName: String, 
                                   maintainItemId: String) {
        val task = DataManager.getTask(taskId) ?: return

        currentTaskId = task.id
        currentCarModel = carModel
        currentTaskName = taskName
        isReadOnlyMode = task.isSynced

        // 设置 UI - 车型
        carModelText.text = carModel

        // 恢复车型 ID
        selectedBrand = localBrand(carModel, carModelId?.takeIf { it.isNotBlank() } ?: task.carModelId)

        // 恢复分组信息
        this.groupSn = groupSn
        this.groupName = groupName
        groupModelText.text = if (groupSn.isNotEmpty()) groupName else "请选择分组"

        // 恢复维修项信息
        this.maintainItemId = maintainItemId
        maintainItemText.text = if (maintainItemId.isNotEmpty()) taskName else "请选择维修项"
        taskNameInput.setText(taskName)

        // 加载步骤
        steps.clear()
        resetTimer()
        timingStepIndex = -1
        pausedStepIndex = -1
        stepAdapter.setTimingStep(-1)
        updateTimerButton()
        task.steps.forEach { stepData ->
            steps.add(stepData.toEditor())
        }
        stepAdapter.notifyDataSetChanged()

        // 自动提交
        submitAll()
    }

    /**
     * 更新 UI 为只读模式（通知适配器更新）
     */
    private fun updateUIForReadOnly(readOnly: Boolean) {
        // 通过 Adapter 更新所有 item 的按钮可见性
        stepAdapter.setReadOnlyMode(readOnly)
        // 隐藏悬浮录音按钮
        btnRecord.visibility = if (readOnly) View.GONE else View.VISIBLE
    }

    /**
     * 添加新步骤（标准模式：停止上一步，新步骤不自动计时）
     * 计时仅在点击录音按钮并释放后才开始
     */
    fun addStep() {
        // 停止上一步计时（如果有）
        if (steps.isNotEmpty() && currentStepIndex < steps.size) {
            if (steps[currentStepIndex].isTiming) {
                stopStepTimer(currentStepIndex)
            }
        }

        val stepNo = steps.size + 1
        val newStep = StepModel(
            stepNo = stepNo,
            text = "",
            images = mutableListOf(),
            duration = 0,
            isTiming = false  // 新步骤不自动计时，等待用户点击录音按钮
        )
        steps.add(newStep)
        stepAdapter.notifyItemInserted(steps.size - 1)

        currentStepIndex = steps.size - 1
        if (steps.size > 1) saveDraft()

        // 更新工具栏标题
        updateToolbarTitle()

        // 自动滚动到最后（使用 NestedScrollView 强制滚动到底部）
        val nestedScrollView = findViewById<androidx.core.widget.NestedScrollView>(R.id.nestedScrollView)
        nestedScrollView.postDelayed({
            recyclerView.postDelayed({
                val lastPosition = steps.size - 1
                val lastViewHolder = recyclerView.findViewHolderForAdapterPosition(lastPosition)
                if (lastViewHolder != null) {
                    val scrollY = lastViewHolder.itemView.bottom
                    nestedScrollView.scrollTo(0, scrollY)
                } else {
                    nestedScrollView.fullScroll(android.view.View.FOCUS_DOWN)
                }
            }, 50)
        }, 100)
    }

    /**
     * 添加新步骤（不手动停止当前步骤计时，用于语音输入后自动新增）
     */
    private fun addStepWithoutStoppingCurrent() {
        // 注意：不停止当前步骤的计时，让它在后台继续计时
        // 只有当用户点击下一步的语音按钮时，才会停止上一步的计时

        val stepNo = steps.size + 1
        val newStep = StepModel(
            stepNo = stepNo,
            text = "",
            images = mutableListOf(),
            duration = 0,
            isTiming = false  // 新步骤先不计时，等待用户操作
        )
        steps.add(newStep)
        stepAdapter.notifyItemInserted(steps.size - 1)

        currentStepIndex = steps.size - 1

        // 更新工具栏标题
        updateToolbarTitle()

        // 自动滚动到最后（使用 NestedScrollView 强制滚动到底部）
        // ✅ 只在新增步骤时滚动，使用 postDelayed 确保布局完成后再滚动
        val nestedScrollView = findViewById<androidx.core.widget.NestedScrollView>(R.id.nestedScrollView)
        nestedScrollView.postDelayed({
            // 先让 RecyclerView 布局完成
            recyclerView.postDelayed({
                // 计算最后一条 item 的底部位置
                val lastPosition = steps.size - 1
                val lastViewHolder = recyclerView.findViewHolderForAdapterPosition(lastPosition)
                if (lastViewHolder != null) {
                    // 滚动到该 item 的底部
                    val scrollY = lastViewHolder.itemView.bottom
                    nestedScrollView.scrollTo(0, scrollY)
                } else {
                    // 如果 ViewHolder 还没创建，使用 fullScroll
                    nestedScrollView.fullScroll(android.view.View.FOCUS_DOWN)
                }
            }, 50)
        }, 100)

        // 保存草稿
        saveDraft()
    }

    /**
     * 更新工具栏标题
     */
    private fun updateToolbarTitle() {
        toolbar.title = "拆装记录 - 第${steps.size}步"
    }

    /**
     * 开始步骤计时
     * 逻辑：如果有任何步骤在计时，先停止它
     * 注意：不再自动滚动，让用户自己控制滚动位置
     */
    private fun startStepTimer(stepIndex: Int) {

        // 暂停中的同一步骤被再次启动：按"恢复计时"处理，保留已累计时长
        if (pausedStepIndex >= 0 && pausedStepIndex == stepIndex) {
            resumeStepTimer(stepIndex)
            return
        }

        // 其他步骤开始计时：先清理暂停状态（已累计时长已在暂停时保存，不会丢失）
        if (pausedStepIndex >= 0) {
            clearPausedState()
        }

        // 停止之前正在计时的步骤（如果有）
        if (timingStepIndex >= 0 && timingStepIndex < steps.size) {
            stopStepTimer(timingStepIndex)
        }

        // 开始新步骤计时
        stepTimer.start(steps[stepIndex])
        startTimerUpdates(stepIndex)
        timingStepIndex = stepIndex

        // 更新计时边框
        stepAdapter.setTimingStep(stepIndex)
        stepAdapter.notifyItemChanged(stepIndex, "START_TIMER")

        // ❌ 移除自动滚动逻辑，让用户自己控制滚动位置
        // 之前的问题：smoothScrollTo 会中断用户的手动滚动，导致无法滚到顶部

    }

    /**
     * 停止步骤计时
     */
    private fun stopStepTimer(stepIndex: Int, persist: Boolean = true) {
        if (stepTimer.stop(steps[stepIndex])) {
            timerJob?.cancel()
            if (timingStepIndex == stepIndex) {
                timingStepIndex = -1
            }
            // 清除计时边框
            stepAdapter.setTimingStep(-1)
            stepAdapter.notifyItemChanged(stepIndex)
            if (persist) saveDraft()
        }
    }

    /**
     * 暂停 / 恢复计时（点击 btnActTimer 时调用）
     * 未暂停时：暂停当前正在计时的步骤，按钮文案变为"恢复计时"
     * 暂停中时：从已累计时长继续计时，按钮文案变回"暂停计时"
     */
    private fun pauseOrResumeTimer() {
        // 已处于暂停状态 → 恢复
        if (pausedStepIndex >= 0) {
            resumeStepTimer(pausedStepIndex)
            showToast("已恢复计时")
            return
        }

        // 正常计时中 → 暂停
        if (timingStepIndex >= 0 && timingStepIndex < steps.size) {
            pauseStepTimer(timingStepIndex)
            showToast("已暂停计时")
        } else {
            showToast("没有正在计时的步骤")
        }
    }

    /**
     * 暂停指定步骤的计时
     * 保留该步骤已累计的时长与计时边框，仅停止时间累加，不结束该步骤
     */
    private fun pauseStepTimer(stepIndex: Int) {
        if (stepIndex < 0 || stepIndex >= steps.size) return

        val step = steps[stepIndex]
        if (!step.isTiming) return

        if (!stepTimer.stop(step, pause = true)) return
        timerJob?.cancel()

        if (timingStepIndex == stepIndex) {
            timingStepIndex = -1
        }
        pausedStepIndex = stepIndex

        // 保留计时边框（adapter 侧 timingStepIndex 不变），提示该步骤处于暂停状态
        stepAdapter.notifyItemChanged(stepIndex)
        updateTimerButton()
        saveDraft()

    }

    /**
     * 恢复指定步骤的计时（从已累计时长继续，不清零）
     */
    private fun resumeStepTimer(stepIndex: Int) {
        if (stepIndex < 0 || stepIndex >= steps.size) {
            clearPausedState()
            return
        }

        val step = steps[stepIndex]
        stepTimer.start(step, resume = true)
        startTimerUpdates(stepIndex)

        timingStepIndex = stepIndex
        pausedStepIndex = -1

        updateTimerButton()
        stepAdapter.setTimingStep(stepIndex)
        stepAdapter.notifyItemChanged(stepIndex, "START_TIMER")

    }

    /**
     * 清除暂停状态（按钮文案恢复为"暂停计时"），已累计时长不受影响
     */
    private fun clearPausedState() {
        val paused = pausedStepIndex
        pausedStepIndex = -1
        updateTimerButton()
        if (paused >= 0 && paused < steps.size) {
            stepAdapter.notifyItemChanged(paused)
        }
    }

    /**
     * 刷新暂停/恢复按钮的文案与颜色
     */
    private fun updateTimerButton() {
        if (!::btnActTimer.isInitialized) return

        if (pausedStepIndex >= 0) {
            btnActTimer.text = getString(R.string.resume_timer)
            btnActTimer.backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.accent)
            )
        } else {
            btnActTimer.text = getString(R.string.pause_timer)
            btnActTimer.backgroundTintList = android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, R.color.warning)
            )
        }
    }

    /**
     * 停止当前步骤计时（点击"停止计时"按钮时调用）
     */
    private fun stopCurrentTimer() {
        // 停止正在计时的步骤（如果有）
        if (timingStepIndex >= 0 && timingStepIndex < steps.size) {
            stopStepTimer(timingStepIndex)
            if (pausedStepIndex >= 0) {
                clearPausedState()
            }
            showToast("已停止计时")
        } else if (pausedStepIndex >= 0 && pausedStepIndex < steps.size) {
            // 暂停中的步骤：时长已在暂停时记录，这里只结束暂停状态
            val paused = pausedStepIndex
            pausedStepIndex = -1
            steps[paused].isTiming = false
            stepAdapter.setTimingStep(-1)
            stepAdapter.notifyItemChanged(paused)
            updateTimerButton()
            showToast("已停止计时")
        } else {
            showToast("没有正在计时的步骤")
        }

        // 检查录音标签是否显示，如果显示则隐藏（清理异常状态）
        if (tvRecordingLabel.visibility == android.view.View.VISIBLE) {
            Log.w(TAG, "stopCurrentTimer - 检测到录音标签异常显示，强制隐藏")
            showRecordingLabel(false)
        }
    }

    /**
     * 语音输入步骤
     */
    fun startVoiceInput() {
        startVoiceRecognitionOnly(currentStepIndex)
    }

    /**
     * 语音识别（仅识别，不控制计时）
     */
    fun startVoiceRecognitionOnly(stepIndex: Int) {
        if (!PermissionHelper.hasMicrophonePermission(this)) {
            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }

        if (isRecording) return

        isRecording = true
        recordingStepIndex = stepIndex

        voiceRecognizer.startListening(stepIndex, object : VoiceRecognizer.RecognitionListener {
            override fun onResult(text: String) {
                runOnUiThread {
                    // 更新文本（追加模式）
                    updateStepText(currentStepIndex, text, append = true)
                    isRecording = false
                    recordingStepIndex = -1

                    // 如果当前步骤是最后一条，自动新增步骤
                    if (currentStepIndex == steps.size - 1) {
                        addStepWithoutStoppingCurrent()
                    }

//                    showToast("语音已添加")
                }
            }

            override fun onError(error: String) {
                runOnUiThread {
                    showToast(R.string.voice_recognition_failed)
                    isRecording = false
                    recordingStepIndex = -1
                }
            }
        })
    }

    /**
     * 开始语音录音（按下语音按钮时调用）
     * 逻辑：
     * 1. 停止所有正在计时的步骤（无论哪一步）
     * 2. 如果当前步骤在计时，保持计时（不暂停）
     * 3. 开始录音
     */
    fun startVoiceRecording(stepIndex: Int) {
        // 越界保护：步骤列表为空时 steps.size - 1 = -1，后续识别回调会 updateStepText(-1) 崩溃
        if (stepIndex < 0) {
            Log.w(TAG, "startVoiceRecording early return - invalid stepIndex=$stepIndex, steps.size=${steps.size}")
            return
        }

        if (!PermissionHelper.hasMicrophonePermission(this)) {
            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }

        // 如果正在录音，先停止之前的录音（解决悬浮按钮和 item 按钮冲突）
        if (isRecording) {
            // 重置状态，允许新的录音
            isRecording = false
            recordingStepIndex = -1
            stepAdapter.setRecordingStep(-1)  // 清除边框
        }

        // 记录正在录音的步骤
        isRecording = true
        recordingStepIndex = stepIndex

        // 更新边框
        stepAdapter.setRecordingStep(stepIndex)

        // 显示录音标签
        showRecordingLabel(true)

        // 开始录音（不立即识别，等待释放）
        voiceRecognizer.startRecording()

//        showToast("录音中...松开结束")
    }

    /**
     * 停止语音录音（释放语音按钮时调用）
     * 逻辑：
     * 1. 停止录音
     * 2. 识别语音内容
     * 3. 更新文本（移除"拍照"两字）
     * 4. 如果包含"拍照"，先拍照（确保照片添加到当前步骤）
     * 5. 拍照完成后，如果是最后一步，再新增空白步骤
     * 6. 启动当前步骤计时
     */
    fun stopVoiceRecording(stepIndex: Int) {

        // 越界保护：stepIndex 为 -1 时识别回调会 updateStepText(-1) 崩溃，直接放弃本次录音
        if (stepIndex < 0) {
            Log.w(TAG, "stopVoiceRecording early return - invalid stepIndex=$stepIndex")
            // 复位录音状态，避免 isRecording 卡在 true 导致后续无法录音
            isRecording = false
            recordingStepIndex = -1
            stepAdapter.setRecordingStep(-1)
            showRecordingLabel(false)
            voiceRecognizer.cancel()
            return
        }

        if (!isRecording) {
            return
        }
        if (recordingStepIndex != stepIndex) {
            return
        }

        // 立即重置录音状态（允许下一次录音）
        isRecording = false
        recordingStepIndex = -1

        // 清除录音边框
        stepAdapter.setRecordingStep(-1)

        // 隐藏录音标签
        showRecordingLabel(false)

        // 停止录音并获取识别结果
        voiceRecognizer.stopRecording(object : VoiceRecognizer.RecognitionListener {
            override fun onResult(text: String) {
                runOnUiThread {
                    // 移除"拍照"两字
                    val cleanText = text.replace("拍照", "")

                    // 更新文本（追加模式）
                    updateStepText(stepIndex, cleanText, append = true)

                    // ✅ 停止当前步骤的计时（如果正在计时）
                    if (timingStepIndex == stepIndex) {
                        stopStepTimer(stepIndex)
                    }

                    val isLastStep = (stepIndex == steps.size - 1)
                    val hasPhotoCommand = text.contains("拍照")

                    // 如果包含拍照指令，先拍照（在新增步骤之前）
                    if (hasPhotoCommand) {
                        // 延迟拍照，确保文本已更新
                        android.os.Handler(mainLooper).postDelayed({
                            // 传入 stepIndex，确保照片添加到正确的步骤
                            takePhoto(stepIndex)

                            // 拍照后，如果是最后一步，再新增空白步骤
                            if (isLastStep) {
                                addStepWithoutStoppingCurrent()
                                startStepTimer(stepIndex)
//                                showToast("✅ 任务已完成，可以进行下一步", Snackbar.LENGTH_LONG)
                            } else {
                                showToast("📸 照片已添加", Snackbar.LENGTH_SHORT)
                            }
                        }, 300)
                        showToast("📸 正在拍照...")
                    } else {
                        // 没有拍照指令
                        if (isLastStep) {
                            // 最后一步：启动计时并新增空白步骤
                            startStepTimer(stepIndex)
                            addStepWithoutStoppingCurrent()

                            // 提示任务完成
//                            showToast("✅ 任务已完成，可以进行下一步", Snackbar.LENGTH_LONG)
                        } else {
                            // 非最后一步：只更新文本（补充历史步骤）
//                            showToast("语音已添加")
                        }
                    }
                }
            }

            override fun onError(error: String) {
                runOnUiThread {
                    showToast(R.string.voice_recognition_failed)
                    // isRecording 已经在函数开始时重置
                }
            }
        })
    }

    /**
     * 开始任务名称语音录音（按下时调用）
     */
    private fun startTaskNameVoiceRecording() {
        if (!PermissionHelper.hasMicrophonePermission(this)) {
            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }

        if (isRecording) return

        isRecording = true

        // 显示录音标签
        showRecordingLabel(true)

        voiceRecognizer.startRecording()
//        showToast("录音中...松开结束")
    }

    /**
     * 停止任务名称语音录音（释放时调用）
     */
    private fun stopTaskNameVoiceRecording() {
        if (!isRecording) return

        voiceRecognizer.stopRecording(object : VoiceRecognizer.RecognitionListener {
            override fun onResult(text: String) {
                runOnUiThread {
                    // 追加到任务名称输入框
                    val currentText = taskNameInput.text?.toString() ?: ""
                    val newText = if (currentText.isNotEmpty()) {
                        currentText + " " + text
                    } else {
                        text
                    }
                    taskNameInput.setText(newText)
                    // 将光标设置到文本末尾
                    taskNameInput.setSelection(newText.length)
                    isRecording = false

                    // 隐藏录音标签
                    showRecordingLabel(false)
//                    showToast("语音已添加")
                }
            }

            override fun onError(error: String) {
                runOnUiThread {
                    showToast(R.string.voice_recognition_failed)
                    isRecording = false

                    // 隐藏录音标签
                    showRecordingLabel(false)
                }
            }
        })
    }

    /**
     * 更新步骤文本（追加模式）
     * 注意：不再根据文本变化控制计时，计时由语音按钮操作控制
     * @param scrollToEnd 是否将光标滚动到文本末尾（默认 true）
     */
    fun updateStepText(stepIndex: Int, text: String, append: Boolean = true, scrollToEnd: Boolean = true) {
        // 越界保护：stepIndex 必须同时满足 >= 0，否则 -1 会穿透 < steps.size 的判断导致 steps[-1] 崩溃
        if (stepIndex >= 0 && stepIndex < steps.size) {
            val currentStep = steps[stepIndex]

            // 追加或覆盖文本
            val newText = if (append && currentStep.text.isNotEmpty()) {
                currentStep.text + " " + text
            } else {
                text
            }

            // 更新文本
            currentStep.text = newText
            stepAdapter.notifyItemChanged(stepIndex, "TEXT")
            scheduleDraft()

            // 将光标设置到文本末尾（如果需要）
            if (scrollToEnd) {
                recyclerView.postDelayed({
                    val viewHolder = recyclerView.findViewHolderForAdapterPosition(stepIndex)
                    viewHolder?.itemView?.findViewById<EditText>(R.id.etText)?.let { etText ->
                        etText.setSelection(etText.text.length)
                    }
                }, 100)
            }
        }
    }

    /**
     * 拍照
     * @param targetStepIndex 目标步骤索引（可选，用于语音拍照时指定添加到哪一步）
     */
    private fun takePhoto(targetStepIndex: Int? = null) {
        if (!PermissionHelper.hasCameraPermission(this)) {
            // 先保存目标步骤索引，等权限授予后使用
            photoTargetStepIndex = targetStepIndex ?: -1
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
            return
        }

        // 保存目标步骤索引（如果有）
        photoTargetStepIndex = targetStepIndex ?: -1

        val file = stepImages.cameraFile()
        photoFile = file
        takePictureLauncher.launch(stepImages.uri(file))
    }

    /**
     * 添加照片到指定步骤
     */
    private fun addPhotoToStep(stepIndex: Int, imagePath: String) {
        if (stepIndex >= 0 && stepIndex < steps.size) {
            steps[stepIndex].images.add(imagePath)
            stepAdapter.notifyItemChanged(stepIndex, "IMAGES")
            showToast("照片已添加")
            saveDraft()
        }
    }

    /**
     * 添加照片到当前步骤
     * 注意：拍照不会自动新增步骤，用户需要手动添加或通过语音输入新增
     */
    private fun addPhotoToCurrentStep(imagePath: String) {
        steps[currentStepIndex].images.add(imagePath)
        stepAdapter.notifyItemChanged(currentStepIndex, "IMAGES")

        // 使用系统 Toast（底部中间）
        showToast("照片已添加")

        // 保存草稿
        saveDraft()
    }

    /**
     * 删除图片
     */
    fun deleteImage(stepIndex: Int, imageIndex: Int) {
        steps[stepIndex].images.removeAt(imageIndex)
        stepAdapter.notifyItemChanged(stepIndex, "IMAGES")
        saveDraft()
    }

    /**
     * 提交所有数据
     */
    private fun submitAll() {
        if (submitting) return
        // 校验 1: 检查是否有步骤
        if (steps.isEmpty()) {
            showToast(R.string.at_least_one_step)
            return
        }

        // 校验 2: 验证车型
        val carModel = carModelText.text.toString().trim()
        if (selectedBrand?.vsCode?.trim() != carModel || carModel.isEmpty() || carModel == "请选择车型") {
            showToast("请先选择车型")
            return
        }

        // 校验 3: 验证拆卸项名称
        val taskName = taskNameInput.text.toString().trim()
        if (taskName.isEmpty()) {
            showToast("拆卸项名称不可为空！")
            return
        }

        // 提交前同步所有 EditText 内容到 step.text
        for (i in 0 until steps.size) {
            val viewHolder = recyclerView.findViewHolderForAdapterPosition(i)
            val etText = viewHolder?.itemView?.findViewById<EditText>(R.id.etText)
            if (etText != null) {
                steps[i].text = etText.text.toString().trim()
            }
        }

        // 校验 4: 验证每一步的文本框不为空（最后一步空白 item 除外，图片可以为空）
        // 有效标准：文本不为空（不考虑时间和图片）
        var hasValidStep = false
        for ((index, step) in steps.withIndex()) {
            // 检查步骤文本框是否为空
            if (step.text.isBlank()) {
                // 如果是最后一步且为空，跳过（空白 item）
                if (index == steps.size - 1) {
                    continue
                }
                // 非最后一步为空，提示错误
                showToast("第 ${index + 1} 步缺少步骤内容，请语音输入或手动填写")
                recyclerView.scrollToPosition(index)
                return
            } else {
                // 有内容的步骤
                hasValidStep = true
            }
        }

        // 校验 4.5: 至少有一个有效步骤
        if (!hasValidStep) {
            showValidationError("请至少录制一条步骤内容")
            return
        }

        // 焦点可能在下一条空白步骤，始终按实际计时步骤结算。
        if (timingStepIndex in steps.indices) stopStepTimer(timingStepIndex, persist = false)

        // 暂停中的步骤：时长已在暂停时记录到 duration，这里只需清理暂停状态
        if (pausedStepIndex >= 0) {
            clearPausedState()
            stepAdapter.setTimingStep(-1)
        }

        cancelPendingDraft()
        val snapshot = taskSnapshot(carModel, taskName)
        // 先保存再发起网络请求，失败、取消和进程退出都使用相同的任务 ID。
        persistEditor(snapshot)
        submitting = true
        val submission = TaskSubmission(snapshot, stepImages)
        val totalImages = snapshot.steps.sumOf { it.photos.size }

        showProgressDialog(totalImages)

        lifecycleScope.launch {
            try {
                submission.uploadRecording(
                    rate = { editor.compressRate },
                    onRestored = { showToast("恢复上传进度，已跳过 ${it} 张图片") },
                    onProgress = { updateProgress(it, totalImages) }
                )
                updateProgressText("正在提交数据...")
                val result = submission.submit(
                    applicationContext, snapshot.carModelId.orEmpty(),
                    snapshot.groupSn.orEmpty(), snapshot.maintainItemId.orEmpty()
                )
                // 检测 token 失效，使用统一处理函数
                if (checkTokenAndRedirect(result.code, result.msg)) {
                    hideProgressDialog()
                    return@launch
                }

                // 判断成功：外层 code=1 即可
                if (result.code == 1) {
                    showToast(R.string.submit_success)

                    saveSubmission(snapshot.synced(result.data?.data?.draftId))
                    DataManager.clearUploadProgress(snapshot.id)
                    resetData()
                } else {
                    throw Exception("提交失败：${result.msg}")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: TaskSubmission.UploadFailure) {
                showToast(e.message.orEmpty())
            } catch (e: Exception) {
                Log.e(TAG, "提交失败", e)
                saveSubmission(snapshot.copy(isDraft = false, isSynced = false))
                submission.saveProgress()
                showToast("提交失败，已保存到本地，可在历史记录中重新提交")
            } finally {
                submitting = false
                hideProgressDialog()
                btnSubmit.isEnabled = true
                btnSubmit.text = getString(R.string.submit_all)
            }
        }
    }

    /**
     * 显示进度条对话框
     */
    private fun showProgressDialog(totalImages: Int) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_progress, null)
        progressBar = view.findViewById(R.id.progressBar)
        tvProgressText = view.findViewById(R.id.tvProgressText)
        tvProgressDetail = view.findViewById(R.id.tvProgressDetail)

        progressBar?.max = totalImages
        progressBar?.progress = 0
        tvProgressText?.text = if (totalImages > 0) "正在上传图片..." else "正在提交数据..."
        tvProgressDetail?.text = if (totalImages > 0) "第 0/$totalImages 张" else ""

        progressDialog = AlertDialog.Builder(this)
            .setView(view)
            .setCancelable(false)
            .create()

        progressDialog?.show()

        // 禁用所有输入控件
        carModelCard.isEnabled = false
        taskNameInput.isEnabled = false
        btnRecord.isEnabled = false
    }

    /**
     * 隐藏进度条对话框
     */
    private fun hideProgressDialog() {
        progressDialog?.dismiss()
        progressDialog = null
        progressBar = null
        tvProgressText = null
        tvProgressDetail = null

        // 恢复所有输入控件
        carModelCard.isEnabled = true
        taskNameInput.isEnabled = true
        btnRecord.isEnabled = true
    }

    /**
     * 更新进度条
     */
    private fun updateProgress(current: Int, total: Int) {
        runOnUiThread {
            progressBar?.progress = current
            tvProgressDetail?.text = "第 $current/$total 张"

            if (current == total && total > 0) {
                tvProgressText?.text = "图片上传完成，正在提交..."
            }
        }
    }

    /**
     * 更新进度提示文字
     */
    private fun updateProgressText(text: String) {
        runOnUiThread {
            tvProgressText?.text = text
        }
    }

    private fun taskSnapshot(carModel: String, taskName: String): TaskModel {
        val previous = currentTaskId?.let { DataManager.getTask(it) }
        val base = previous ?: TaskModel(
            id = currentTaskId ?: System.currentTimeMillis().toString(),
            carModel = carModel,
            taskName = taskName
        )
        return base.copy(
            carModel = carModel,
            carModelId = selectedBrand?.takeIf { it.vsCode.trim() == carModel }?.id?.toString()
                ?: previous?.takeIf { it.carModel == carModel }?.carModelId,
            groupSn = groupSn.ifEmpty { null },
            groupName = groupName.ifEmpty { null },
            maintainItemId = maintainItemId.ifEmpty { null },
            taskName = taskName,
            steps = steps.snapshotSteps()
        )
    }

    private fun saveSubmission(task: TaskModel) {
        if (currentTaskId == null) {
            DataManager.addTask(task.copy(submitTime = task.submitTime ?: System.currentTimeMillis()))
        } else {
            DataManager.updateTask(task)
        }
        currentTaskId = task.id
        draftTaskId = task.id
    }

    /**
     * 清空数据（保留车型和分组选择）
     */
    private fun resetData() {
        // 保存当前车型（提交成功后清空数据时保留）
        val lastCarModel = carModelText.text.toString().trim()
        val lastCarModelId = selectedBrand?.id?.toString()
        if (lastCarModel.isNotEmpty() && lastCarModel != "请选择车型") {
            DataManager.saveLastCarModel(lastCarModel)
            if (!lastCarModelId.isNullOrEmpty()) {
                DataManager.saveLastCarModelId(lastCarModelId)
            }
        }

        steps.clear()
        resetTimer()
        // 重置计时相关状态，避免残留暂停/计时索引指向已清空的步骤
        timingStepIndex = -1
        pausedStepIndex = -1
        stepAdapter.setTimingStep(-1)
        updateTimerButton()
        stepAdapter.notifyDataSetChanged()
        taskNameInput.text?.clear()

        // 清空任务 ID，确保下次保存草稿时创建新记录
        currentTaskId = null
        draftTaskId = null

        // 不清空车型，保持上次选择
        // carModelText.text = "请选择车型"
        addStep()
    }

    /**
     * 检查版本更新
     * @param forceCheck 是否强制检查（设置页面使用）
     */
    fun checkVersionUpdate(forceCheck: Boolean = false) {
        // 检查是否需要检查更新（每天首次，强制检查除外）
        if (!forceCheck && !updateManager.shouldCheckUpdate()) {
            return
        }

        updateManager.checkUpdate(forceCheck) { hasUpdate, versionInfo, isForceUpdate ->
            if (hasUpdate && versionInfo != null) {
                showUpdateDialog(versionInfo, isForceUpdate)
            } else {
                if (forceCheck) {
                    // 设置页面强制检查时，提示用户
                    runOnUiThread {
                        showToast("已是最新版本")
                    }
                }
            }
        }
    }

    // 下载进度遮罩相关 View
    private var downloadOverlay: android.view.View? = null
    private var progressBarOverlay: android.widget.ProgressBar? = null
    private var tvProgressOverlay: android.widget.TextView? = null
    // 强制更新时禁用返回键
    private var isForceUpdating: Boolean = false

    /**
     * 显示更新提示对话框
     * @param isForceUpdate 是否强制更新
     */
    private fun showUpdateDialog(versionInfo: com.dhst.autostep.model.VersionInfo, isForceUpdate: Boolean = false) {
        var dialog: com.dhst.autostep.dialog.UpdateDialog? = null
        dialog = com.dhst.autostep.dialog.UpdateDialog(
            context = this,
            versionInfo = versionInfo,
            onConfirm = { forceUpdate ->
                // 用户点击确定
                dialog?.dismiss()

                if (forceUpdate) {
                    // 强制更新：显示进度遮罩
                    showDownloadOverlay(versionInfo)
                } else {
                    // 非强制更新：后台下载
                    updateManager.downloadApk(versionInfo, forceUpdate = false)
                    showToast("开始下载新版本，请在通知栏查看进度")
                }
            },
            onCancel = { forceUpdate ->
                // 用户点击取消
                updateManager.markVersionDismissed(versionInfo.id)

                if (forceUpdate) {
                    // 强制更新：退出 App
                    showToast("强制更新，请先下载安装新版本")
                    android.os.Handler(mainLooper).postDelayed({
                        finishAffinity()
                        android.os.Process.killProcess(android.os.Process.myPid())
                    }, 1500)
                } else {
                    // 非强制更新：标记今天已检查
                    updateManager.markCheckedToday()
                }
            }
        )

        dialog.show()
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

    override fun onDestroy() {
        super.onDestroy()
        voiceRecognizer.destroy()
        resetTimer()
    }
}
