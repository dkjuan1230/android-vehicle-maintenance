package com.dhst.autostep.model

import com.google.gson.annotations.SerializedName
import java.util.Date

/**
 * 拆卸项数据结构
 */
data class TaskModel(
    @SerializedName("id")
    val id: String = System.currentTimeMillis().toString(),
    
    @SerializedName("car_model")
    val carModel: String,
    
    @SerializedName("car_model_id")
    val carModelId: String? = null,  // 车型 ID
    
    @SerializedName("group_sn")
    val groupSn: String? = null,  // 分组 ID
    
    @SerializedName("group_name")
    val groupName: String? = null,  // 分组名称
    
    @SerializedName("maintain_item_id")
    val maintainItemId: String? = null,  // 维修项 ID（用作 draft_id）
    
    @SerializedName("server_draft_id")
    var serverDraftId: String? = null,  // 服务器返回的 draft_id（提交成功后保存）
    
    @SerializedName("task_name")
    val taskName: String,
    
    @SerializedName("steps")
    val steps: MutableList<StepData> = mutableListOf(),
    
    @SerializedName("create_time")
    val createTime: Long = System.currentTimeMillis(),
    
    @SerializedName("last_modified")
    var lastModified: Long = System.currentTimeMillis(),
    
    @SerializedName("submit_time")
    var submitTime: Long? = null,
    
    @SerializedName("sync_time")
    var syncTime: Long? = null,
    
    @SerializedName("is_synced")
    var isSynced: Boolean = false,
    
    @SerializedName("is_draft")
    var isDraft: Boolean = true  // 是否为草稿
)

/**
 * 步骤数据（简化版，用于本地存储）
 */
data class StepData(
    @SerializedName("step_no")
    val stepNo: Int,
    
    @SerializedName("description")
    val description: String,
    
    @SerializedName("is_big_step")
    val isBigStep: Boolean = false,
    
    @SerializedName("photos")
    val photos: MutableList<String> = mutableListOf(),  // 兼容旧格式：本地路径列表
    
    @SerializedName("images")
    val images: MutableList<ImageInfo> = mutableListOf(),  // 新格式：包含上传状态
    
    @SerializedName("duration")
    val duration: Long = 0
)
