package com.dhst.autostep.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.core.widget.doAfterTextChanged
import com.bumptech.glide.Glide
import com.dhst.autostep.R
import com.dhst.autostep.model.StepModel
import java.io.File
import android.os.Handler
import android.os.Looper
import android.widget.NumberPicker

class StepAdapter(
    private val steps: MutableList<StepModel>,
    private val onItemClick: (Int) -> Unit,
    private val onCameraClick: (Int) -> Unit = {},
    private val onUploadClick: (Int) -> Unit = {},
    private val onVoiceClick: (Int) -> Unit = {},
    private val onVoiceTouch: (Int, Boolean) -> Unit = { _, _ -> },
    private val onDeleteImageClick: (Int, Int) -> Unit = { _, _ -> },
    private val onStartTimer: (Int) -> Unit = {},
    private val onTextEdited: () -> Unit = {},
    private val onStepEdited: () -> Unit = {},
    private val onStepRemoved: (Int) -> Unit = {}
) : RecyclerView.Adapter<StepAdapter.StepViewHolder>() {

    private val handler = Handler(Looper.getMainLooper())

    // 当前正在录音的步骤索引（用于高亮边框）
    private var recordingStepIndex: Int = -1
    private var timingStepIndex: Int = -1

    /**
     * 设置正在录音的步骤（显示边框）
     */
    fun setRecordingStep(stepIndex: Int) {
        val oldIndex = recordingStepIndex
        recordingStepIndex = stepIndex
        if (oldIndex >= 0) notifyItemChanged(oldIndex, "BORDER")
        if (stepIndex >= 0) notifyItemChanged(stepIndex, "BORDER")
    }

    /**
     * 设置正在计时的步骤（显示边框）
     */
    fun setTimingStep(stepIndex: Int) {
        val oldIndex = timingStepIndex
        timingStepIndex = stepIndex
        if (oldIndex >= 0) notifyItemChanged(oldIndex, "BORDER")
        if (stepIndex >= 0) notifyItemChanged(stepIndex, "BORDER")
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StepViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_step, parent, false)
        return StepViewHolder(view)
    }

    override fun onBindViewHolder(holder: StepViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isEmpty()) {
            holder.bind(steps[position], position)
        } else {
            holder.bind(steps[position], position, payloads)
        }
    }

    override fun onBindViewHolder(holder: StepViewHolder, position: Int) {
        // 为了兼容旧的调用方式，仍然保留此方法
        holder.bind(steps[position], position)
    }

    override fun getItemId(position: Int): Long {
        return position.toLong()
    }

    override fun getItemCount(): Int = steps.size

    // 只读模式
    private var isReadOnlyMode = false

    fun setReadOnlyMode(readOnly: Boolean) {
        isReadOnlyMode = readOnly
        notifyDataSetChanged()
    }
    override fun onViewRecycled(holder: StepViewHolder) {
        holder.release()
        super.onViewRecycled(holder)
    }

    inner class StepViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val cardRoot: com.google.android.material.card.MaterialCardView = itemView.findViewById(R.id.cardRoot)
        private val tvStepNo: TextView = itemView.findViewById(R.id.tvStepNo)
        private val btnCamera: ImageButton = itemView.findViewById(R.id.btnCamera)
        private val btnUpload: ImageButton = itemView.findViewById(R.id.btnUpload)
        private val btnVoice: ImageButton = itemView.findViewById(R.id.btnVoice)
        private val etText: EditText = itemView.findViewById(R.id.etText)
        private val tvTimer: TextView = itemView.findViewById(R.id.tvTimer)
        private val layoutImages: LinearLayout = itemView.findViewById(R.id.layoutImages)

        // 追踪触摸状态（避免 onTouch 和 onClick 冲突）
        private var isTouching = false

        private var bound: StepModel? = null
        private val thumbnails = mutableListOf<ImageView>()

        init {
            etText.doAfterTextChanged { editable ->
                val step = bound ?: return@doAfterTextChanged
                val text = editable?.toString().orEmpty()
                if (step.text != text) {
                    step.text = text
                    onTextEdited()
                }
            }
            etText.setOnFocusChangeListener { _, focused ->
                val index = bindingAdapterPosition
                if (focused && index >= 0 && steps.getOrNull(index) === bound) onItemClick(index)
            }
        }

        private fun bindText(step: StepModel) {
            bound = null
            if (etText.text.toString() != step.text) etText.setText(step.text)
            bound = step
        }

        fun release() {
            bound = null
            isTouching = false
            thumbnails.forEach {
                Glide.with(it.context.applicationContext).clear(it)
                it.setTag(R.id.layoutImages, null)
            }
        }

        fun bind(step: StepModel, position: Int, payloads: MutableList<Any>) {
            if (payloads.isEmpty() || bound !== step) {
                // 完整绑定
                bindFull(step, position)
            } else {
                // 部分更新
                for (payload in payloads) {
                    if (payload == "TEXT") {
                        bindText(step)
                    } else if (payload == "IMAGES") {
                        bindImages(step)
                    } else if (payload == "UPDATE_TIMER") {
                        tvTimer.text = formatDuration(step.duration)
                    } else if (payload == "BORDER") {
                        // 只更新边框
                        updateBorder(position)
                    } else if (payload == "START_TIMER") {
                        tvTimer.text = formatDuration(step.duration)
                        btnVoice.setImageResource(if (step.isTiming) R.drawable.ic_mic else R.drawable.ic_mic_off)
                        updateBorder(position)
                    }
                }
            }
        }

        /**
         * 更新边框显示
         */
        private fun updateBorder(position: Int) {
            val isRecording = (position == recordingStepIndex)
            val isTiming = (position == timingStepIndex)
            cardRoot.strokeWidth = if (isRecording || isTiming) {
                itemView.context.resources.getDimensionPixelSize(R.dimen.recording_border_width)
            } else {
                0
            }
        }

        fun bind(step: StepModel, position: Int) {
            bindFull(step, position)
        }

        private fun bindFull(step: StepModel, position: Int) {
            // 更新序号显示（带 U 标识）
            updateStepNumberDisplay(step, position)

            // 长按序号切换大步骤
            tvStepNo.setOnLongClickListener {
                step.isBigStep = !step.isBigStep
                onStepEdited()
                updateStepNumberDisplay(step, position)
                true
            }

            // 新增长按步骤卡片删除逻辑
            itemView.setOnLongClickListener { view ->
                if (!isReadOnlyMode) {
                    androidx.appcompat.app.AlertDialog.Builder(view.context)
                        .setTitle("删除步骤")
                        .setMessage("确定要删除第 ${position + 1} 步吗？")
                        .setPositiveButton("确定") { _, _ ->
                            handler.post {
                                // 确保 position 仍然有效
                                if (steps.getOrNull(position) === step) {
                                    steps.removeAt(position)
                                    onStepRemoved(position)
                                    notifyItemRemoved(position)
                                    // 通知后续项更新绑定，以修正序号显示
                                    notifyItemRangeChanged(position, steps.size - position)
                                }
                            }
                        }
                        .setNegativeButton("取消", null)
                        .show()
                }
                true
            }

            bindText(step)
            tvTimer.text = formatDuration(step.duration)

            // 初始化边框状态
            updateBorder(position)

            bindImages(step)

            // 语音按钮状态（根据是否计时显示不同图标）
            btnVoice.setImageResource(if (step.isTiming) R.drawable.ic_mic else R.drawable.ic_mic_off)

            // 只读模式隐藏编辑按钮
            val visibility = if (isReadOnlyMode) View.GONE else View.VISIBLE
            btnCamera.visibility = visibility
            btnUpload.visibility = visibility
            btnVoice.visibility = visibility

            // 点击事件
            btnCamera.setOnClickListener {
                if (!isReadOnlyMode) onCameraClick(position)
            }

            // 上传按钮点击事件
            btnUpload.setOnClickListener {
                if (!isReadOnlyMode) onUploadClick(position)
            }

            // 语音按钮：支持触摸（按下/释放）和点击两种模式
            btnVoice.setOnTouchListener { v, event ->
                when (event.action) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        isTouching = true
                        onVoiceTouch(position, true)
                        true
                    }
                    android.view.MotionEvent.ACTION_UP -> {
                        isTouching = false
                        onVoiceTouch(position, false)
                        true
                    }
                    android.view.MotionEvent.ACTION_CANCEL -> {
                        isTouching = false
                        // 取消时也要停止录音（避免滑动切换 item 时录音状态未清理）
                        onVoiceTouch(position, false)
                        true
                    }
                    else -> false
                }
            }

            // 兼容点击模式（短按）- 点击后立即启动计时
            btnVoice.setOnClickListener {
                // 如果是触摸事件（长按），跳过 onClick 避免冲突
                if (isTouching) {
                    return@setOnClickListener
                }
                // 立即启动当前步骤计时（不依赖语音识别）
                if (!step.isTiming && !isReadOnlyMode) {
                    tvTimer.text = formatDuration(0)
                    // 通知 MainActivity 更新计时状态
                    onStartTimer(position)
                }
                // 然后启动语音输入
                onVoiceClick(position)
            }

            // 计时器点击编辑
            tvTimer.setOnClickListener {
                if (!isReadOnlyMode) {
                    showTimerEditDialog(step, position)
                }
            }

            // 只读模式下禁用文本框编辑
            etText.isEnabled = !isReadOnlyMode
            etText.setFocusableInTouchMode(!isReadOnlyMode)
            etText.setFocusable(!isReadOnlyMode)
            etText.setClickable(!isReadOnlyMode)

        }

        private fun bindImages(step: StepModel) {
            while (thumbnails.size > step.images.size) {
                val last = thumbnails.lastIndex
                val image = thumbnails.removeAt(last)
                Glide.with(image.context.applicationContext).clear(image)
                layoutImages.removeViewAt(last)
            }
            step.images.forEachIndexed { index, path ->
                val image = thumbnails.getOrNull(index) ?: createThumbnail(index)
                if (image.getTag(R.id.layoutImages) == path) return@forEachIndexed
                image.setTag(R.id.layoutImages, path)
                val glide = Glide.with(image)
                val size = itemView.resources.getDimensionPixelSize(R.dimen.image_thumbnail_size)
                val remote = path.startsWith("https://") || path.startsWith("http://")
                val request = if (remote) {
                    glide.load(path)
                        .placeholder(android.R.drawable.ic_menu_gallery)
                        .error(android.R.drawable.ic_menu_report_image)
                } else {
                    glide.load(File(path))
                }
                request.override(size, size).centerCrop().into(image)
            }
        }

        private fun createThumbnail(index: Int): ImageView {
            val context = itemView.context
            val size = itemView.resources.getDimensionPixelSize(R.dimen.image_thumbnail_size)
            val frame = FrameLayout(context)
            frame.layoutParams = LinearLayout.LayoutParams(size, size).apply { setMargins(4, 0, 4, 0) }
            val image = ImageView(context)
            image.setOnClickListener {
                val position = bindingAdapterPosition
                val path = bound?.images?.getOrNull(index)
                if (position >= 0 && path != null && steps.getOrNull(position) === bound) {
                    showImageDialog(context, path, position, index)
                }
            }
            val delete = ImageView(context)
            val deleteSize = itemView.resources.getDimensionPixelSize(R.dimen.delete_button_size)
            delete.layoutParams = FrameLayout.LayoutParams(deleteSize, deleteSize).apply {
                gravity = android.view.Gravity.TOP or android.view.Gravity.END
            }
            delete.setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            delete.setBackgroundColor(android.graphics.Color.parseColor("#80FFFFFF"))
            delete.contentDescription = "删除图片"
            delete.setOnClickListener {
                val position = bindingAdapterPosition
                if (position >= 0 && steps.getOrNull(position) === bound &&
                    bound?.images?.getOrNull(index) != null) onDeleteImageClick(position, index)
            }
            frame.addView(image, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            frame.addView(delete)
            layoutImages.addView(frame)
            thumbnails.add(image)
            return image
        }

        private fun formatDuration(ms: Long): String {
            val seconds = ms / 1000
            val minutes = seconds / 60
            val secs = seconds % 60
            return String.format("%02d:%02d", minutes, secs)
        }

        /**
         * 更新序号显示（大步骤显示 U 标识 + 红色背景）
         */
        private fun updateStepNumberDisplay(step: StepModel, position: Int) {
            val stepNumber = position + 1
            if (step.isBigStep) {
                // 大步骤：显示 "1U" 格式，红色背景
                tvStepNo.text = "${stepNumber}U"
                tvStepNo.setBackgroundResource(R.drawable.bg_step_number_big)
            } else {
                // 普通步骤：显示数字，蓝色背景
                tvStepNo.text = stepNumber.toString()
                tvStepNo.setBackgroundResource(R.drawable.bg_step_number)
            }
        }

        /**
         * 显示计时器编辑对话框（滚轮选择）
         */
        private fun showTimerEditDialog(step: StepModel, position: Int) {
            val context = itemView.context
            val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_time_picker, null)

            val numberPickerMinutes: NumberPicker = dialogView.findViewById(R.id.numberPickerMinutes)
            val numberPickerSeconds: NumberPicker = dialogView.findViewById(R.id.numberPickerSeconds)
            val btnQuick1m: com.google.android.material.button.MaterialButton = dialogView.findViewById(R.id.btnQuick1m)
            val btnQuick3m: com.google.android.material.button.MaterialButton = dialogView.findViewById(R.id.btnQuick3m)
            val btnQuick5m: com.google.android.material.button.MaterialButton = dialogView.findViewById(R.id.btnQuick5m)
            val btnQuick10m: com.google.android.material.button.MaterialButton = dialogView.findViewById(R.id.btnQuick10m)

            // 初始化分钟选择器（0-59 分钟）
            numberPickerMinutes.minValue = 0
            numberPickerMinutes.maxValue = 59
            numberPickerMinutes.wrapSelectorWheel = true

            // 初始化秒钟选择器（0-59 秒）
            numberPickerSeconds.minValue = 0
            numberPickerSeconds.maxValue = 59
            numberPickerSeconds.wrapSelectorWheel = true

            // 设置当前值
            val currentMinutes = (step.duration / 60000).toInt()
            val currentSeconds = ((step.duration % 60000) / 1000).toInt()
            numberPickerMinutes.value = currentMinutes
            numberPickerSeconds.value = currentSeconds

            // 快速设置按钮
            btnQuick1m.setOnClickListener {
                numberPickerMinutes.value = 1
                numberPickerSeconds.value = 0
            }

            btnQuick3m.setOnClickListener {
                numberPickerMinutes.value = 3
                numberPickerSeconds.value = 0
            }

            btnQuick5m.setOnClickListener {
                numberPickerMinutes.value = 5
                numberPickerSeconds.value = 0
            }

            btnQuick10m.setOnClickListener {
                numberPickerMinutes.value = 10
                numberPickerSeconds.value = 0
            }

            val builder = androidx.appcompat.app.AlertDialog.Builder(context)
            builder.setView(dialogView)

            builder.setPositiveButton("确定") { _, _ ->
                val selectedMinutes = numberPickerMinutes.value
                val selectedSeconds = numberPickerSeconds.value
                step.duration = ((selectedMinutes * 60 + selectedSeconds) * 1000).toLong()
                onStepEdited()
                tvTimer.text = formatDuration(step.duration)
                notifyItemChanged(position)
            }

            builder.setNegativeButton("取消", null)

            val dialog = builder.create()
            dialog.window?.setLayout(
                (context.resources.displayMetrics.widthPixels * 0.85).toInt(),
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            dialog.show()
        }

        /**
         * 显示图片放大对话框
         */
        private fun showImageDialog(context: android.content.Context, imagePath: String, stepPosition: Int, imageIndex: Int) {
            // 创建一个全屏的对话框来显示放大的图片
            val dialog = androidx.appcompat.app.AlertDialog.Builder(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
                .create()

            // 创建一个包含图片和删除按钮的布局
            val container = android.widget.RelativeLayout(context)
            container.setBackgroundColor(android.graphics.Color.BLACK)

            // 创建放大的图片视图
            val imageView = ImageView(context)
            val imageParams = android.widget.RelativeLayout.LayoutParams(
                android.widget.RelativeLayout.LayoutParams.MATCH_PARENT,
                android.widget.RelativeLayout.LayoutParams.MATCH_PARENT
            )
            imageView.layoutParams = imageParams
            imageView.scaleType = ImageView.ScaleType.FIT_CENTER

            // 判断是本地文件还是网络 URL
            val file = File(imagePath)
            if (file.exists()) {
                // 本地文件
                Glide.with(context)
                    .load(file)
                    .into(imageView)
            } else if (imagePath.startsWith("http://") || imagePath.startsWith("https://")) {
                // 网络 URL
                Glide.with(context)
                    .load(imagePath)
                    .into(imageView)
            }

            // 添加删除按钮
            val deleteButton = android.widget.ImageButton(context)
            deleteButton.setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            deleteButton.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            deleteButton.setColorFilter(android.graphics.Color.WHITE)

            val buttonParams = android.widget.RelativeLayout.LayoutParams(
                android.widget.RelativeLayout.LayoutParams.WRAP_CONTENT,
                android.widget.RelativeLayout.LayoutParams.WRAP_CONTENT
            )
            buttonParams.addRule(android.widget.RelativeLayout.ALIGN_PARENT_TOP)
            buttonParams.addRule(android.widget.RelativeLayout.ALIGN_PARENT_END)
            buttonParams.setMargins(50, 50, 50, 0)
            deleteButton.layoutParams = buttonParams

            deleteButton.setOnClickListener {
                // 删除图片
                onDeleteImageClick(stepPosition, imageIndex)
                dialog.dismiss()
            }

            container.addView(imageView)
            container.addView(deleteButton)
            dialog.setOnDismissListener { Glide.with(imageView.context.applicationContext).clear(imageView) }
            // 点击图片区域关闭对话框
            imageView.setOnClickListener {
                dialog.dismiss()
            }

            dialog.setView(container)
            dialog.show()
        }
    }
}
