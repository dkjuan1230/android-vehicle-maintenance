package com.dhst.autostep.model

import com.google.gson.annotations.SerializedName

/**
 * 步骤数据模型
 */
data class StepModel(
    @SerializedName("step_no")
    val stepNo: Int,
    
    @SerializedName("text")
    var text: String = "",
    
    @SerializedName("images")
    var images: MutableList<String> = mutableListOf(),
    
    @SerializedName("duration")
    var duration: Long = 0,  // 毫秒
    
    @SerializedName("start_time")
    var startTime: Long? = null,
    
    @SerializedName("end_time")
    var endTime: Long? = null,
    
    @SerializedName("is_timing")
    var isTiming: Boolean = false,
    
    @SerializedName("is_big_step")
    var isBigStep: Boolean = false
)

/**
 * 图片信息（包含上传状态）
 */
data class ImageInfo(
    @SerializedName("local_path")
    val localPath: String,      // 本地路径
    
    @SerializedName("uploaded_url")
    val uploadedUrl: String?,   // 上传成功后的 URL
    
    @SerializedName("is_uploaded")
    val isUploaded: Boolean,    // 是否已上传
    
    @SerializedName("upload_time")
    val uploadTime: Long?       // 上传时间
) {
    // 从本地路径创建（未上传）
    companion object {
        fun fromLocalPath(path: String): ImageInfo {
            return ImageInfo(
                localPath = path,
                uploadedUrl = null,
                isUploaded = false,
                uploadTime = null
            )
        }
        
        // 从上传结果创建（已上传）
        fun fromUploadResult(path: String, url: String): ImageInfo {
            return ImageInfo(
                localPath = path,
                uploadedUrl = url,
                isUploaded = true,
                uploadTime = System.currentTimeMillis()
            )
        }
    }
}
