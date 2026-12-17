package com.dhst.autostep.model

import com.google.gson.annotations.SerializedName

/**
 * 图片上传进度记录
 * 用于断点续传，避免重复上传已成功的图片
 */
data class UploadProgress(
    @SerializedName("task_id")
    val taskId: String,
    
    @SerializedName("uploaded_images")
    val uploadedImages: Map<String, String>, // 本地路径 -> 服务器 URL
    
    @SerializedName("last_step_index")
    val lastStepIndex: Int,
    
    @SerializedName("last_image_index")
    val lastImageIndex: Int,
    
    @SerializedName("timestamp")
    val timestamp: Long
)
