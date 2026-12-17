package com.dhst.autostep.model

import com.google.gson.annotations.SerializedName

/**
 * 版本信息响应
 */
data class VersionResponse(
    @SerializedName("code")
    val code: Int = 0,
    
    @SerializedName("msg")
    val msg: String = "",
    
    @SerializedName("show")
    val show: Int = 0,
    
    @SerializedName("data")
    val data: VersionData? = null
) {
    fun isSuccess(): Boolean = code == 1
}

/**
 * 版本数据
 */
data class VersionData(
    @SerializedName("version")
    val version: VersionInfo? = null
)

/**
 * 版本详细信息
 */
data class VersionInfo(
    @SerializedName("id")
    val id: Int = 0,
    
    @SerializedName("miniapp_id")
    val miniappId: Int = 0,
    
    @SerializedName("type")
    val type: Int = 0,
    
    @SerializedName("version")
    val version: String = "",
    
    @SerializedName("app_version_limit")
    val appVersionLimit: String = "",
    
    @SerializedName("package_size")
    val packageSize: String = "",
    
    @SerializedName("content")
    val content: String = "",
    
    @SerializedName("download_url")
    val downloadUrl: String = "",
    
    @SerializedName("is_publish")
    val isPublish: Int = 0,
    
    @SerializedName("is_force_update")
    val isForceUpdate: Int = 0,
    
    @SerializedName("create_time")
    val createTime: String = ""
)
