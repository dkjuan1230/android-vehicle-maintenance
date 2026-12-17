package com.dhst.autostep

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.dhst.autostep.manager.StepImages
import com.dhst.autostep.manager.StepTimer
import com.dhst.autostep.manager.TaskSubmission
import com.dhst.autostep.manager.snapshotSteps
import com.dhst.autostep.manager.synced
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.lifecycleScope
import androidx.activity.viewModels
import com.dhst.autostep.manager.EditorViewModel
import com.dhst.autostep.manager.toEditor
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dhst.autostep.adapter.StepAdapter
import com.dhst.autostep.api.ApiClient
import com.dhst.autostep.dialog.GroupPickerDialog
import com.dhst.autostep.model.BrandVS
import com.dhst.autostep.model.StepModel
import com.dhst.autostep.model.TaskModel
import com.dhst.autostep.util.DataManager
import com.dhst.autostep.util.PermissionHelper
import com.dhst.autostep.util.VoiceRecognizer
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.card.MaterialCardView
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class TaskDetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_TASK_ID = "task_id"
        const val RESULT_SUBMITTED = RESULT_FIRST_USER
    }

    private lateinit var toolbar: MaterialToolbar
    private lateinit var recyclerView: RecyclerView
    private lateinit var carModelCard: MaterialCardView
    private lateinit var groupCard: MaterialCardView
    private lateinit var maintainItemCard: MaterialCardView
    private lateinit var layoutMaintainItem: LinearLayout  // 维修项整个布局
    private lateinit var etTaskName: TextInputEditText
    private lateinit var btnTaskVoice: ImageButton
    private lateinit var tvCarModel: TextView
    private lateinit var tvGroup: TextView
    private lateinit var tvMaintainItem: TextView
    private lateinit var tvSyncStatus: TextView
    private lateinit var tvSubmitTime: TextView
    private lateinit var llBottom: LinearLayout
    private lateinit var btnSubmit: Button

    private var taskId: String? = null
    private var task: TaskModel? = null
    private var stepAdapter: StepAdapter? = null
    private val displaySteps = mutableListOf<StepModel>()

    // 车型选择相关
    private val editor by viewModels<EditorViewModel>()
    private val brandList = mutableListOf<BrandVS>()
    private var selectedBrand: BrandVS? = null
    private var selectedBrandId: String? = null

    // 分组和维修项相关
    private var groupSn: String = ""
    private var groupName: String = ""
    private var maintainItemId: String = ""

    // 语音识别
    private lateinit var voiceRecognizer: VoiceRecognizer
    private var isRecording = false
    private var recordingStepIndex = -1
    private var timingStepIndex = -1
    private val stepTimer = StepTimer()
    private val stepImages by lazy { StepImages(applicationContext) }

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    // 图片选择器启动器（从相册选择）
    private var photoTargetStepIndex = -1  // 拍照/上传目标步骤索引
    private var photoFile: File? = null  // 拍照临时文件
    // 与页面加载完成时的内容比较，服务器回填本身不算用户修改。
    private var displayed: TaskModel? = null
    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { selectedUri ->
            // 将选择的图片复制到应用缓存目录
            val imageFile = stepImages.importPhoto(selectedUri)
            if (imageFile != null) {
                // 如果设置了目标步骤索引，使用目标索引；否则使用当前索引
                if (photoTargetStepIndex >= 0 && photoTargetStepIndex < displaySteps.size) {
                    addPhotoToStep(photoTargetStepIndex, imageFile.absolutePath)
                    photoTargetStepIndex = -1  // 重置
                }
            } else {
                Toast.makeText(this, "图片加载失败", Toast.LENGTH_SHORT).show()
                photoTargetStepIndex = -1  // 重置
            }
        }
    }

    // 相机启动器
    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            photoFile?.let { file ->
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (photoTargetStepIndex >= 0 && photoTargetStepIndex < displaySteps.size) {
                        addPhotoToStep(photoTargetStepIndex, file.absolutePath)
                        photoTargetStepIndex = -1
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
                        takePhoto(if (photoTargetStepIndex >= 0) photoTargetStepIndex else null)
                    } else {
                        Toast.makeText(this, "需要相机权限", Toast.LENGTH_SHORT).show()
                        photoTargetStepIndex = -1
                    }
                }
                Manifest.permission.RECORD_AUDIO -> {
                    if (!it.value) {
                        Toast.makeText(this, "需要录音权限", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_task_detail)

        taskId = intent.getStringExtra(EXTRA_TASK_ID)

        initViews()
        loadTask()
    }

    private fun initViews() {
        toolbar = findViewById(R.id.toolbar)
        recyclerView = findViewById(R.id.recyclerView)
        carModelCard = findViewById(R.id.carModelCard)
        groupCard = findViewById(R.id.groupCard)
        maintainItemCard = findViewById(R.id.maintainItemCard)
        layoutMaintainItem = findViewById(R.id.layoutMaintainItem)  // 维修项整个布局
        etTaskName = findViewById(R.id.etTaskName)
        btnTaskVoice = findViewById(R.id.btnTaskVoice)
        tvCarModel = findViewById(R.id.tvCarModel)
        tvGroup = findViewById(R.id.tvGroup)
        tvMaintainItem = findViewById(R.id.tvMaintainItem)
        tvSyncStatus = findViewById(R.id.tvSyncStatus)
        tvSubmitTime = findViewById(R.id.tvSubmitTime)
        llBottom = findViewById(R.id.ll_bottom)
        btnSubmit = findViewById(R.id.btnSubmit)

        // 初始化语音识别
        voiceRecognizer = VoiceRecognizer(this, editor::loadConfig)

        toolbar.setNavigationOnClickListener { leaveDetail() }
        onBackPressedDispatcher.addCallback(this) { leaveDetail() }

        // 提交按钮
        btnSubmit.setOnClickListener {
            submitTask()
        }
        btnSubmit.text = "提交"  // 确保按钮文本始终为"提交"

        // 车型选择
        carModelCard.setOnClickListener {
            showCarModelPicker()
        }

        // 分组选择
        groupCard.setOnClickListener {
            showGroupPicker()
        }

        // 维修项选择
        maintainItemCard.setOnClickListener {
            showMaintainItemPicker()
        }

        // 语音按钮（按下录音，释放显示文字）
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

        // 步骤列表适配器（先初始化，后面根据同步状态设置只读模式）
        stepAdapter = StepAdapter(
            steps = displaySteps,
            onItemClick = { stepIndex ->
                // 切换到该步骤
            },
            onCameraClick = { stepIndex ->
                // 拍照 - 使用 targetStepIndex 确保照片添加到正确的步骤
                takePhoto(stepIndex)
            },
            onUploadClick = { stepIndex ->
                // 从相册选择图片
                photoTargetStepIndex = stepIndex
                pickImageLauncher.launch("image/*")
            },
            onVoiceClick = { stepIndex ->
                // 语音输入（点击事件）
                startVoiceRecognitionOnly(stepIndex)
            },
            onVoiceTouch = { stepIndex, isDown ->
                // 语音按钮触摸事件（按下/释放）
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
            }
        )
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = stepAdapter
    }

    private fun loadTask() {
        taskId?.let { id ->
            task = DataManager.getTask(id)
            task?.let { t ->
                displayTaskData(t)
            } ?: run {
                Toast.makeText(this, "任务不存在", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    /**
     * 加载服务器草稿数据（已同步任务调用）
     */
    private fun loadServerDraftData(task: TaskModel) {
        val draftId = task.serverDraftId
        if (draftId.isNullOrEmpty()) {
            // 使用本地数据显示
            loadLocalTaskData(task)
            return
        }

        lifecycleScope.launch {
            try {
                // 显示加载提示
                Toast.makeText(this@TaskDetailActivity, "正在加载服务器数据...", Toast.LENGTH_SHORT).show()

                val response = withContext(Dispatchers.IO) {
                    ApiClient.getDraftDetail(draftId)
                }

                if (isFinishing || isDestroyed) return@launch
                val draftData = response.getActualData()
                if (response.isSuccess() && draftData?.steps != null) {

                    // 更新 UI 显示服务器数据
                    withContext(Dispatchers.Main) {
                        // 更新车型（使用 vsCode）
                        if (!draftData.vsCode.isNullOrEmpty()) {
                            tvCarModel.text = draftData.vsCode
                            // 恢复 selectedBrandId
                            selectedBrandId = draftData.vsId
                            // 在 brandList 中查找并设置 selectedBrand
                            if (brandList.isNotEmpty()) {
                                selectedBrand = brandList.find { it.id.toString() == draftData.vsId }
                            }
                        }

                        // 更新分组
                        if (!draftData.groupSn.isNullOrEmpty()) {
                            groupSn = draftData.groupSn
                            groupName = draftData.groupName ?: ""
                            tvGroup.text = groupName
                        }

                        val title = draftData.itemName?.takeIf { it.isNotEmpty() } ?: task.taskName
                        // 加载期间名称可编辑，迟到的响应不能覆盖用户刚输入的内容。
                        if (etTaskName.text.toString() == task.taskName) etTaskName.setText(title)

                        // 恢复 maintainItemId（从本地 task 中获取，因为服务器返回的 itemName 不包含 ID）
                        maintainItemId = task.maintainItemId ?: ""
                        tvMaintainItem.text = if (maintainItemId.isNotEmpty()) task.taskName else "-"

                        // 更新步骤列表
                        displaySteps.clear()
                        draftData.steps?.forEachIndexed { index: Int, step: com.dhst.autostep.model.DraftStepInfo ->
                            displaySteps.add(step.toEditor(index + 1))
                        }

                        // 添加空白步骤（用于新增）
                        displaySteps.add(StepModel(
                            stepNo = displaySteps.size + 1,
                            text = "",
                            images = mutableListOf(),
                            duration = 0,
                            isTiming = false
                        ))

                        stepAdapter?.notifyDataSetChanged()

                        Toast.makeText(this@TaskDetailActivity, "数据加载成功", Toast.LENGTH_SHORT).show()

                        displayed = editorSnapshot(task).copy(taskName = title.trim())
                    }
                } else {
                    // 查询失败，使用本地数据
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@TaskDetailActivity, "加载服务器数据失败，显示本地数据", Toast.LENGTH_SHORT).show()
                        loadLocalTaskData(task)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isFinishing || isDestroyed) return@launch
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@TaskDetailActivity, "网络错误，显示本地数据", Toast.LENGTH_SHORT).show()
                    loadLocalTaskData(task)
                }
            }
        }
    }

    /**
     * 加载本地任务数据
     */
    private fun loadLocalTaskData(task: TaskModel) {
        // 恢复分组和维修项信息
        groupSn = task.groupSn ?: ""
        groupName = task.groupName ?: ""
        maintainItemId = task.maintainItemId ?: ""

        // 更新 UI 显示
        tvGroup.text = if (groupSn.isNotEmpty()) groupName else "-"
        tvMaintainItem.text = if (maintainItemId.isNotEmpty()) task.taskName else "-"

        // 加载步骤数据
        displaySteps.clear()
        task.steps.forEachIndexed { index, stepData ->
            displaySteps.add(stepData.toEditor(index + 1))
        }

        // 添加空白步骤（用于新增）
        displaySteps.add(StepModel(
            stepNo = displaySteps.size + 1,
            text = "",
            images = mutableListOf(),
            duration = 0,
            isTiming = false
        ))

        stepAdapter?.notifyDataSetChanged()

        displayed = editorSnapshot(task).copy(taskName = task.taskName.trim())
    }

    private fun displayTaskData(task: TaskModel) {
        // 基本信息
        tvCarModel.text = task.carModel
        selectedBrandId = task.carModelId

        // 车型分组
        groupSn = task.groupSn ?: ""
        groupName = task.groupName ?: ""
        tvGroup.text = if (groupSn.isNotEmpty()) groupName else "-"

        // 维修项
        maintainItemId = task.maintainItemId ?: ""
        tvMaintainItem.text = if (maintainItemId.isNotEmpty()) task.taskName else "-"

        // 拆卸项名称
        etTaskName.setText(task.taskName)

        // 同步状态
        if (task.isSynced) {
            tvSyncStatus.text = "已同步"
            tvSyncStatus.setTextColor(getColor(R.color.accent))
            llBottom.visibility = View.VISIBLE  // 已同步也显示提交按钮，允许修改后重新提交
            btnSubmit.text = "提交"  // 确保按钮文本为"提交"

            // 已同步任务：车型、分组只读展示，维修项隐藏整行
            carModelCard.isEnabled = false  // 车型不可点击
            carModelCard.alpha = 0.6f
            groupCard.isEnabled = false  // 分组不可点击
            groupCard.alpha = 0.6f
            layoutMaintainItem.visibility = View.GONE  // 隐藏维修项整行（包括标签和下拉框）

            etTaskName.isEnabled = true  // 任务名称可以修改
            etTaskName.alpha = 1.0f
            btnTaskVoice.isEnabled = true  // 语音可以使用
            btnTaskVoice.alpha = 1.0f
            stepAdapter?.setReadOnlyMode(false)  // 步骤可以编辑

            // 加载服务器数据
            loadServerDraftData(task)

            // 预加载品牌列表
            loadBrandList()
        } else {
            // 未同步（可能是提交失败）
            tvSyncStatus.text = "未同步"
            tvSyncStatus.setTextColor(getColor(R.color.warning))
            llBottom.visibility = View.VISIBLE  // 显示提交按钮
            btnSubmit.text = "提交"  // 确保按钮文本为"提交"

            // 未同步任务：车型、分组、维修项都可编辑
            carModelCard.isEnabled = true
            carModelCard.alpha = 1.0f
            groupCard.isEnabled = true
            groupCard.alpha = 1.0f
            layoutMaintainItem.visibility = View.VISIBLE  // 显示维修项整行

            etTaskName.isEnabled = true
            etTaskName.alpha = 1.0f
            btnTaskVoice.isEnabled = true
            btnTaskVoice.alpha = 1.0f
            stepAdapter?.setReadOnlyMode(false)

            // 加载本地数据
            loadLocalTaskData(task)

            // 预加载品牌列表
            loadBrandList()
        }

        // 提交时间
        tvSubmitTime.text = task.submitTime?.let { dateFormat.format(Date(it)) } ?: "-"
    }

    // ==================== 车型选择 ====================

    private fun loadBrandList() {
        if (brandList.isNotEmpty()) return  // 已加载过

        lifecycleScope.launch {
            try {
                val response = editor.cars.brands()

                if (response.isSuccess() && response.getBrandList() != null) {
                    brandList.clear()
                    brandList.addAll(response.getBrandList()!!)

                    // 恢复已选择的车型
                    if (!selectedBrandId.isNullOrEmpty()) {
                        selectedBrand = brandList.find { it.id.toString() == selectedBrandId }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun showCarModelPicker() {
        if (brandList.isEmpty()) {
            Toast.makeText(this, "正在加载车型列表...", Toast.LENGTH_SHORT).show()
            loadBrandList()
            return
        }

        val builder = androidx.appcompat.app.AlertDialog.Builder(this, androidx.appcompat.R.style.Theme_AppCompat_Light_Dialog_Alert)
        builder.setTitle("选择车型")

        val carModelArray = brandList.map { it.vsCode }.toTypedArray()
        builder.setItems(carModelArray) { _, which ->
            val selectedModel = brandList[which].vsCode
            val selectedId = brandList[which].id.toString()
            val oldBrandId = selectedBrand?.id?.toString()

            // 判断是否更换了车型
            val isCarModelChanged = (oldBrandId != selectedId)

            tvCarModel.text = selectedModel
            selectedBrand = brandList[which]
            selectedBrandId = selectedId

            // 如果更换了车型，清空分组和维修项
            if (isCarModelChanged) {
                clearGroupAndMaintainItem()
            }

            // 立即保存
            saveTaskChanges()
        }
        builder.show()
    }

    private fun clearGroupAndMaintainItem() {
        groupSn = ""
        groupName = ""
        tvGroup.text = "-"

        maintainItemId = ""
        tvMaintainItem.text = "-"
    }

    // ==================== 分组选择 ====================

    private fun showGroupPicker() {
        if (selectedBrand == null) {
            Toast.makeText(this, "请先选择车型", Toast.LENGTH_SHORT).show()
            return
        }

        Toast.makeText(this, "正在加载分组列表...", Toast.LENGTH_SHORT).show()
        loadGroupList()
    }

    private fun loadGroupList() {
        if (selectedBrand == null) return

        lifecycleScope.launch {
            try {
                val vsId = selectedBrand!!.id.toString()
                val response = editor.cars.groups(vsId)

                if (response.isSuccess() && response.getGroupList() != null && response.getGroupList()!!.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        showGroupPickerDialog(response.getGroupList()!!)
                    }
                } else {
                    Toast.makeText(this@TaskDetailActivity, "加载分组列表失败", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(this@TaskDetailActivity, "网络错误：${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showGroupPickerDialog(groupList: List<com.dhst.autostep.model.VsGroupItem>) {
        val dialog = GroupPickerDialog(
            context = this,
            groupList = groupList,
            onGroupSelected = { selectedItem ->
                groupSn = selectedItem.id
                groupName = selectedItem.name
                tvGroup.text = groupName

                // 清空维修项（分组改变）
                maintainItemId = ""
                tvMaintainItem.text = "-"

                // 立即保存
                saveTaskChanges()
            }
        )
        dialog.show()
    }

    // ==================== 维修项选择 ====================

    private fun showMaintainItemPicker() {
        if (task?.isSynced == true) {
            // 已同步任务也可以修改
            // Toast.makeText(this, "已同步任务不可修改", Toast.LENGTH_SHORT).show()
            // return
        }

        if (selectedBrand == null) {
            Toast.makeText(this, "请先选择车型", Toast.LENGTH_SHORT).show()
            return
        }

        if (groupSn.isEmpty()) {
            Toast.makeText(this, "请先选择分组", Toast.LENGTH_SHORT).show()
            return
        }

        Toast.makeText(this, "正在加载维修项列表...", Toast.LENGTH_SHORT).show()
        loadMaintainItemList()
    }

    private fun loadMaintainItemList() {
        lifecycleScope.launch {
            try {
                val vsId = selectedBrand!!.id.toString()
                val response = editor.cars.items(vsId, groupSn)

                if (response.isSuccess() && response.getItemList() != null && response.getItemList()!!.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        showMaintainItemPickerDialog(response.getItemList()!!)
                    }
                } else {
                    Toast.makeText(this@TaskDetailActivity, "当前分组下没有维修项", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(this@TaskDetailActivity, "网络错误：${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showMaintainItemPickerDialog(itemList: List<com.dhst.autostep.model.MaintainItem>) {
        val builder = androidx.appcompat.app.AlertDialog.Builder(this, androidx.appcompat.R.style.Theme_AppCompat_Light_Dialog_Alert)
        builder.setTitle("选择维修项")

        val itemArray = itemList.map { it.itemName }.toTypedArray()
        builder.setItems(itemArray) { _, which ->
            val selectedItem = itemList[which]
            maintainItemId = selectedItem.id.toString()
            tvMaintainItem.text = selectedItem.itemName
            etTaskName.setText(selectedItem.itemName)

            // 立即保存
            saveTaskChanges()
        }
        builder.show()
    }

    // ==================== 保存修改 ====================

    private fun editorSnapshot(source: TaskModel) = source.copy(
        carModel = tvCarModel.text.toString(),
        carModelId = selectedBrandId,
        groupSn = groupSn.ifEmpty { source.groupSn },
        groupName = groupName.ifEmpty { source.groupName },
        maintainItemId = maintainItemId.ifEmpty { source.maintainItemId },
        taskName = etTaskName.text.toString().trim(),
        steps = displaySteps.snapshotSteps()
    )

    private fun saveTaskChanges() {
        val local = task ?: return
        val before = displayed
        val updated = if (before == null) {
            // 服务器步骤尚未返回，只有名称可以编辑，绝不写入空的步骤列表。
            val title = etTaskName.text.toString().trim()
            if (title == local.taskName.trim()) return
            local.copy(taskName = title)
        } else {
            val now = editorSnapshot(local)
            if (now == before) return
            displayed = now
            // 分别保存用户改过的字段。只改名称时不把服务器历史步骤带回本地。
            local.copy(
                carModel = if (now.carModel != before.carModel) now.carModel else local.carModel,
                carModelId = if (now.carModelId != before.carModelId) now.carModelId else local.carModelId,
                groupSn = if (now.groupSn != before.groupSn) now.groupSn else local.groupSn,
                groupName = if (now.groupName != before.groupName) now.groupName else local.groupName,
                maintainItemId = if (now.maintainItemId != before.maintainItemId) now.maintainItemId else local.maintainItemId,
                taskName = if (now.taskName != before.taskName) now.taskName else local.taskName,
                steps = if (now.steps != before.steps) now.steps else local.steps
            )
        }
        if (updated == local) return
        DataManager.updateTask(updated)
        task = updated
    }

    // ==================== 步骤语音录音 ====================

    /**
     * 语音识别（仅识别，不控制计时）
     */
    private fun startVoiceRecognitionOnly(stepIndex: Int) {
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
                    // 移除"拍照"两字
                    val cleanText = text.replace("拍照", "")

                    // 更新文本（追加模式）
                    updateStepText(stepIndex, cleanText, append = true)
                    isRecording = false
                    recordingStepIndex = -1

                    val isLastStep = (stepIndex == displaySteps.size - 1)
                    val hasPhotoCommand = text.contains("拍照")

                    // 如果包含拍照指令，先拍照（在新增步骤之前）
                    if (hasPhotoCommand) {
                        android.os.Handler(mainLooper).postDelayed({
                            takePhoto(stepIndex)
                            // 拍照后，如果是最后一步，再新增空白步骤
                            if (isLastStep) {
                                addStepWithoutStoppingCurrent()
                                startStepTimer(stepIndex)
                            } else {
                                Toast.makeText(this@TaskDetailActivity, "📸 照片已添加", Toast.LENGTH_SHORT).show()
                            }
                        }, 300)
                    } else {
                        // 如果当前步骤是最后一条，自动新增步骤
                        if (isLastStep) {
                            addStepWithoutStoppingCurrent()
                        }
                    }
                }
            }

            override fun onError(error: String) {
                runOnUiThread {
                    Toast.makeText(this@TaskDetailActivity, "语音识别失败", Toast.LENGTH_SHORT).show()
                    isRecording = false
                    recordingStepIndex = -1
                }
            }
        })
    }

    /**
     * 开始语音录音（按下语音按钮时调用）
     */
    private fun startVoiceRecording(stepIndex: Int) {
        if (!PermissionHelper.hasMicrophonePermission(this)) {
            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }

        // 如果正在录音，先停止之前的录音
        if (isRecording) {
            isRecording = false
            recordingStepIndex = -1
            stepAdapter?.setRecordingStep(-1)
        }

        // 记录正在录音的步骤
        isRecording = true
        recordingStepIndex = stepIndex

        // 更新边框
        stepAdapter?.setRecordingStep(stepIndex)

        // 开始录音（不立即识别，等待释放）
        voiceRecognizer.startRecording()
    }

    /**
     * 停止语音录音（释放语音按钮时调用）
     */
    private fun stopVoiceRecording(stepIndex: Int) {
        if (!isRecording) return
        if (recordingStepIndex != stepIndex) return

        // 立即重置录音状态
        isRecording = false
        recordingStepIndex = -1

        // 清除录音边框
        stepAdapter?.setRecordingStep(-1)

        // 停止录音并获取识别结果
        voiceRecognizer.stopRecording(object : VoiceRecognizer.RecognitionListener {
            override fun onResult(text: String) {
                runOnUiThread {
                    // 移除"拍照"两字
                    val cleanText = text.replace("拍照", "")

                    // 更新文本（追加模式）
                    updateStepText(stepIndex, cleanText, append = true)

                    // 停止当前步骤的计时（如果正在计时）
                    if (timingStepIndex == stepIndex) {
                        stopStepTimer(stepIndex)
                    }

                    val isLastStep = (stepIndex == displaySteps.size - 1)
                    val hasPhotoCommand = text.contains("拍照")

                    // 如果包含拍照指令，先拍照（在新增步骤之前）
                    if (hasPhotoCommand) {
                        android.os.Handler(mainLooper).postDelayed({
                            takePhoto(stepIndex)
                            // 拍照后，如果是最后一步，再新增空白步骤
                            if (isLastStep) {
                                addStepWithoutStoppingCurrent()
                                startStepTimer(stepIndex)
                            } else {
                                Toast.makeText(this@TaskDetailActivity, "📸 照片已添加", Toast.LENGTH_SHORT).show()
                            }
                        }, 300)
                    } else {
                        // 如果是最后一步，启动计时并新增空白步骤
                        if (isLastStep) {
                            startStepTimer(stepIndex)
                            addStepWithoutStoppingCurrent()
                        }
                    }

                    // 保存修改
                    saveTaskChanges()
                }
            }

            override fun onError(error: String) {
                runOnUiThread {
                    Toast.makeText(this@TaskDetailActivity, "语音识别失败", Toast.LENGTH_SHORT).show()
                }
            }
        })
    }

    /**
     * 更新步骤文本（追加模式）
     */
    private fun updateStepText(stepIndex: Int, text: String, append: Boolean = true) {
        if (stepIndex < displaySteps.size) {
            val currentStep = displaySteps[stepIndex]
            val newText = if (append && currentStep.text.isNotEmpty()) {
                currentStep.text + " " + text
            } else {
                text
            }
            currentStep.text = newText
            stepAdapter?.notifyItemChanged(stepIndex, "TEXT")
        }
    }

    /**
     * 添加新步骤（不手动停止当前步骤计时，用于语音输入后自动新增）
     */
    private fun addStepWithoutStoppingCurrent() {
        val stepNo = displaySteps.size + 1
        val newStep = StepModel(
            stepNo = stepNo,
            text = "",
            images = mutableListOf(),
            duration = 0,
            isTiming = false
        )
        displaySteps.add(newStep)
        stepAdapter?.notifyItemInserted(displaySteps.size - 1)

        // 保存修改
        saveTaskChanges()
    }

    /**
     * 开始步骤计时
     */
    private fun startStepTimer(stepIndex: Int) {
        // 停止之前正在计时的步骤（如果有）
        if (timingStepIndex >= 0 && timingStepIndex < displaySteps.size) {
            stopStepTimer(timingStepIndex)
        }

        // 开始新步骤计时
        stepTimer.start(displaySteps[stepIndex])
        timingStepIndex = stepIndex

        // 更新计时边框
        stepAdapter?.setTimingStep(stepIndex)
        stepAdapter?.notifyItemChanged(stepIndex, "START_TIMER")
    }

    /**
     * 停止步骤计时
     */
    private fun stopStepTimer(stepIndex: Int) {
        if (stepTimer.stop(displaySteps[stepIndex])) {
            if (timingStepIndex == stepIndex) {
                timingStepIndex = -1
            }
            // 清除计时边框
            stepAdapter?.setTimingStep(-1)
            stepAdapter?.notifyItemChanged(stepIndex)
        }
    }

    /**
     * 删除图片
     */
    private fun deleteImage(stepIndex: Int, imageIndex: Int) {
        if (stepIndex < displaySteps.size) {
            displaySteps[stepIndex].images.removeAt(imageIndex)
            stepAdapter?.notifyItemChanged(stepIndex, "IMAGES")
            // 保存修改
            saveTaskChanges()
        }
    }

    /**
     * 添加照片到指定步骤
     */
    private fun addPhotoToStep(stepIndex: Int, imagePath: String) {
        if (stepIndex < displaySteps.size) {
            displaySteps[stepIndex].images.add(imagePath)
            stepAdapter?.notifyItemChanged(stepIndex, "IMAGES")
            Toast.makeText(this, "图片已添加", Toast.LENGTH_SHORT).show()
            // 保存修改
            saveTaskChanges()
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

    // ==================== 语音录音（任务名称） ====================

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
        voiceRecognizer.startRecording()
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
                    val currentText = etTaskName.text?.toString() ?: ""
                    val newText = if (currentText.isNotEmpty()) {
                        currentText + " " + text
                    } else {
                        text
                    }
                    etTaskName.setText(newText)
                    // 将光标设置到文本末尾
                    etTaskName.setSelection(newText.length)
                    isRecording = false
                }
            }

            override fun onError(error: String) {
                runOnUiThread {
                    Toast.makeText(this@TaskDetailActivity, "语音识别失败", Toast.LENGTH_SHORT).show()
                    isRecording = false
                }
            }
        })
    }

    // ==================== 提交任务 ====================

    private fun submitTask() {
        task?.let {
            // 先强制清除焦点，确保 EditText 中的编辑内容回流到 StepModel
            currentFocus?.clearFocus()

            // 先保存最新的修改
            saveTaskChanges()

            // 验证
            val taskName = etTaskName.text.toString().trim()
            if (taskName.isEmpty()) {
                Toast.makeText(this, "拆卸项名称不可为空！", Toast.LENGTH_SHORT).show()
                return
            }

            // 验证步骤
            if (displaySteps.isEmpty()) {
                Toast.makeText(this, "请至少录制一条步骤内容", Toast.LENGTH_SHORT).show()
                return
            }

            // 验证每一步的内容（最后一步空白除外）
            for ((index, step) in displaySteps.withIndex()) {
                if (step.text.isBlank() && index == displaySteps.size - 1) {
                    continue
                }
                if (step.text.isBlank()) {
                    Toast.makeText(this, "第 ${index + 1} 步缺少步骤内容", Toast.LENGTH_SHORT).show()
                    return
                }
            }

            // 确认提交
            AlertDialog.Builder(this)
                .setTitle("确认提交")
                .setMessage("确定要提交这个拆卸项吗？")
                .setPositiveButton("提交") { _, _ ->
                    // 直接调用 API 提交
                    submitToServer(taskName)
                }
                .setNegativeButton("取消", null)
                .show()
        }
    }

    /**
     * 直接调用 API 提交数据到服务器
     */
    private fun submitToServer(taskName: String) {
        val currentTask = task?.let { editorSnapshot(it).copy(taskName = taskName) } ?: return
        val submission = TaskSubmission(currentTask, stepImages)
        val vsId = selectedBrand?.id?.toString().orEmpty()
        val group = groupSn
        val draftId = currentTask.serverDraftId?.takeIf { it.isNotEmpty() } ?: maintainItemId
        lifecycleScope.launch {
            val progressDialog = AlertDialog.Builder(this@TaskDetailActivity)
                .setView(R.layout.dialog_progress)
                .setCancelable(false)
                .create()
            try {
                progressDialog.show()
                submission.uploadDetail()
                val result = submission.submit(applicationContext, vsId, group, draftId)
                progressDialog.dismiss()

                // 检测 token 失效
                if (result.code == -1 || result.msg.contains("token", ignoreCase = true)) {
                    Toast.makeText(this@TaskDetailActivity, "登录已过期，请重新登录", Toast.LENGTH_SHORT).show()
                    DataManager.clearLoginInfo()
                    ApiClient.clearToken()
                    val loginIntent = Intent(this@TaskDetailActivity, LoginActivity::class.java)
                    startActivity(loginIntent)
                    finish()
                    return@launch
                }

                // 判断成功
                if (result.code == 1) {
                    Toast.makeText(this@TaskDetailActivity, "提交成功", Toast.LENGTH_SHORT).show()
                    DataManager.updateTask(currentTask.synced(result.data?.data?.draftId))
                    // 返回列表
                    setResult(RESULT_SUBMITTED)
                    finish()
                } else {
                    throw Exception("提交失败：${result.msg}")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 已在确认前保存实际编辑，失败时不要回写未修改的服务器字段。
                Toast.makeText(this@TaskDetailActivity, "提交失败：${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                if (progressDialog.isShowing) progressDialog.dismiss()
            }
        }
    }

    private fun leaveDetail() {
        if (isFinishing) return
        saveTaskChanges()
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        voiceRecognizer.destroy()
    }
}
