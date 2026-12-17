package com.dhst.autostep.model

import com.google.gson.annotations.SerializedName

/**
 * API 响应基类（嵌套结构）
 * 实际返回格式：
 * {
 *   "code": 1,
 *   "show": 0,
 *   "msg": "ok",
 *   "data": {
 *     "code": 1,
 *     "msg": "提交成功",
 *     "data": {...}
 *   }
 * }
 */
data class ApiResponse<T>(
    @SerializedName("code")
    val code: Int = 0,
    
    @SerializedName("msg")
    val msg: String = "",
    
    @SerializedName("show")
    val show: Int = 0,
    
    @SerializedName("data")
    val data: ApiResponseData<T>? = null
) {
    // 获取实际的数据
    fun getActualData(): T? {
        return data?.data
    }
    
    // 只判断外层 code=1（服务器内层 code 可能为 0 但也表示成功）
    fun isSuccess(): Boolean = code == 1
}

/**
 * 嵌套的 data 对象（通用）
 */
data class ApiResponseData<T>(
    @SerializedName("code")
    val code: Int = 0,
    
    @SerializedName("msg")
    val msg: String = "",
    
    @SerializedName("data")
    val data: T? = null
)

/**
 * 品牌车型列表数据项
 */
data class BrandVS(
    @SerializedName("id")
    val id: Int,
    
    @SerializedName("vs_code")
    val vsCode: String
) {
    override fun toString(): String = vsCode
}

/**
 * 品牌车型列表响应（嵌套结构）
 * 实际返回格式：
 * 成功：
 * {
 *   "code": 1,
 *   "show": 0,
 *   "msg": "ok",
 *   "data": {
 *     "code": 1,
 *     "msg": "查询成功",
 *     "data": [{"id": 10, "vs_code": "C37TB"}, ...]
 *   }
 * }
 * 失败（token 无效等）：
 * {
 *   "code": 0,
 *   "show": 1,
 *   "msg": "无效的 token",
 *   "data": []
 * }
 */
data class BrandVSResponse(
    @SerializedName("code")
    val code: Int = 0,
    
    @SerializedName("msg")
    val msg: String = "",
    
    @SerializedName("show")
    val show: Int = 0,
    
    @SerializedName("data")
    val data: BrandVSData? = null
) {
    // 获取实际的车型列表
    fun getBrandList(): List<BrandVS>? {
        return data?.data
    }
    
    // 只判断外层 code=1
    fun isSuccess(): Boolean = code == 1
}

/**
 * 品牌车型列表响应（兼容失败时 data 为空数组的情况）
 * 使用 Gson 的 JsonElement 进行灵活解析
 */
fun parseBrandVSResponse(json: String): BrandVSResponse {
    return try {
        val gson = com.google.gson.Gson()
        val jsonElement = com.google.gson.JsonParser.parseString(json)
        val jsonObject = jsonElement.asJsonObject
        
        val code = jsonObject.get("code")?.asInt ?: 0
        val msg = jsonObject.get("msg")?.asString ?: ""
        val show = jsonObject.get("show")?.asInt ?: 0
        
        // 处理 data 字段：可能是对象也可能是数组
        val dataElement = jsonObject.get("data")
        val brandList: List<BrandVS>? = when {
            dataElement == null -> null
            dataElement.isJsonArray -> {
                // 失败情况：data 是空数组 []
                emptyList()
            }
            dataElement.isJsonObject -> {
                // 成功情况：data 是对象 {"code":1, "msg":"...", "data":[...]}
                val dataObject = dataElement.asJsonObject
                val dataList = dataObject.get("data")
                if (dataList != null && dataList.isJsonArray) {
                    gson.fromJson<List<BrandVS>>(dataList, object : com.google.gson.reflect.TypeToken<List<BrandVS>>() {}.type)
                } else {
                    emptyList()
                }
            }
            else -> null
        }
        
        BrandVSResponse(
            code = code,
            msg = msg,
            show = show,
            data = BrandVSData(code = if (code == 1) 1 else 0, msg = msg, data = brandList)
        )
    } catch (e: Exception) {
        e.printStackTrace()
        BrandVSResponse(code = 0, msg = "解析失败：${e.message}")
    }
}

/**
 * 嵌套的 data 对象
 */
data class BrandVSData(
    @SerializedName("code")
    val code: Int = 0,
    
    @SerializedName("msg")
    val msg: String = "",
    
    @SerializedName("data")
    val data: List<BrandVS>? = null
)

/**
 * 上传图片响应
 * 实际返回格式：
 * {
 *   "code": 1,
 *   "show": 0,
 *   "msg": "上传成功",
 *   "data": {
 *     "id": 1362,
 *     "cid": 0,
 *     "type": 10,
 *     "name": "EXAMPLE",
 *     "uri": "https://api.example.invalid/uploads/images/...",
 *     "url": "uploads/images/..."
 *   }
 * }
 */
data class UploadImageResponse(
    @SerializedName("code")
    val code: Int = 0,
    
    @SerializedName("msg")
    val msg: String = "",
    
    @SerializedName("show")
    val show: Int = 0,
    
    @SerializedName("data")
    val data: UploadImageDetail? = null
) {
    // 获取实际的图片 URL（使用 uri 字段，完整 URL）
    fun getImageUrl(): String? {
        return data?.uri
    }
    
    // 只判断外层 code=1
    fun isSuccess(): Boolean = code == 1
}

/**
 * 图片上传详细信息
 */
data class UploadImageDetail(
    @SerializedName("id")
    val id: Int = 0,
    
    @SerializedName("cid")
    val cid: Int = 0,
    
    @SerializedName("type")
    val type: Int = 0,
    
    @SerializedName("name")
    val name: String = "",
    
    @SerializedName("uri")
    val uri: String? = null,  // 完整 URL
    
    @SerializedName("url")
    val url: String? = null   // 相对路径
)

/**
 * 步骤数据（提交用）
 */
data class SubmitStepData(
    @SerializedName("seq")
    val seq: Int,
    
    @SerializedName("step_name")
    val stepName: String,
    
    @SerializedName("is_union")
    val isUnion: Int,  // 0=小步骤，1=大步骤
    
    @SerializedName("step_time")
    val stepTime: Int = 1000,
    
    @SerializedName("images")
    val images: List<String> = emptyList()
)

/**
 * 提交步骤数据请求体
 */
data class SubmitStepRequest(
    @SerializedName("vs_id")
    val vsId: String,
    
    @SerializedName("module_type")
    val moduleType: String = "maintain",
    
    @SerializedName("item_name")
    val itemName: String,
    
    @SerializedName("step_json")
    val stepJson: String,
    
    @SerializedName("group_sn")
    val groupSn: String? = null,
    
    @SerializedName("draft_id")
    val draftId: String? = null
)

/**
 * 提交步骤数据响应（data 字段的内容）
 * 返回格式：
 * {
 *   "code": 1,
 *   "msg": "操作成功",
 *   "data": {
 *     "draft_id": "1149",
 *     "step_count": 1
 *   }
 * }
 */
data class SubmitStepResponse(
    @SerializedName("code")
    val code: Int = 0,
    
    @SerializedName("msg")
    val msg: String = "",
    
    @SerializedName("data")
    val data: SubmitStepDataInfo? = null
)

/**
 * 提交步骤数据详细信息
 */
data class SubmitStepDataInfo(
    @SerializedName("draft_id")
    val draftId: String? = null,  // 服务器返回的 draft_id
    
    @SerializedName("step_count")
    val stepCount: Int = 0  // 步骤数量
)

/**
 * 查询草稿详情响应（data 字段的内容）
 * 返回格式：
 * {
 *   "code": 1,
 *   "msg": "查询成功",
 *   "data": {
 *     "draft_id": "661",
 *     "vs_id": "10",
 *     "vs_code": "C37TB",
 *     "group_sn": "group_001",
 *     "group_name": "前桥总成",
 *     "item_name": "拆卸前桥",
 *     "steps": [
 *       {
 *         "seq": 1,
 *         "step_name": "第一步操作",
 *         "is_union": 0,
 *         "step_time": 1000,
 *         "images": ["url1", "url2"]
 *       }
 *     ]
 *   }
 * }
 */
data class DraftDetailResponse(
    @SerializedName("code")
    val code: Int = 0,
    
    @SerializedName("msg")
    val msg: String = "",
    
    @SerializedName("data")
    val data: DraftDetailInfo? = null
)

/**
 * 草稿详细信息
 * 服务器返回格式：
 * {
 *   "id": 3027,
 *   "admin_id": 80,
 *   "vs_id": 10,
 *   "group_sn": "D08",
 *   "module_type": "maintain",
 *   "item_name": "拆卸前桥",
 *   "step_json": [
 *     {
 *       "seq": 1,
 *       "step_name": "第一步操作",
 *       "is_union": 0,
 *       "step_time": 1,
 *       "images": []
 *     }
 *   ]
 * }
 */
data class DraftDetailInfo(
    @SerializedName("id")
    val id: Int? = null,
    
    @SerializedName("vs_id")
    val vsId: String? = null,
    
    @SerializedName("vs_code")
    val vsCode: String? = null,
    
    @SerializedName("group_sn")
    val groupSn: String? = null,
    
    @SerializedName("group_name")
    val groupName: String? = null,
    
    @SerializedName("item_name")
    val itemName: String? = null,
    
    @SerializedName("step_json")
    val stepJson: List<DraftStepInfo>? = null
) {
    // draftId 是 id 的字符串形式，用于提交时作为 draft_id 参数
    val draftId: String? get() = id?.toString()
    
    // 兼容属性：steps 访问 stepJson
    val steps: List<DraftStepInfo>? get() = stepJson
}

/**
 * 草稿步骤信息
 */
data class DraftStepInfo(
    @SerializedName("seq")
    val seq: Int,
    
    @SerializedName("step_name")
    val stepName: String,
    
    @SerializedName("is_union")
    val isUnion: Int = 0,  // 0=小步骤，1=大步骤
    
    @SerializedName("step_time")
    val stepTime: Int = 1000,
    
    @SerializedName("images")
    val images: List<String>? = null  // 图片 URL 列表
)

/**
 * 语音配置响应
 * 返回格式：
 * {
 *   "code": 1,
 *   "show": 0,
 *   "msg": "ok",
 *   "data": {
 *     "code": 1,
 *     "msg": "查询成功",
 *     "data": {
 *       "appid": "EXAMPLE"
 *     }
 *   }
 * }
 */
data class VoiceConfigResponse(
    @SerializedName("code")
    val code: Int = 0,
    
    @SerializedName("msg")
    val msg: String = "",
    
    @SerializedName("show")
    val show: Int = 0,
    
    @SerializedName("data")
    val data: VoiceConfigData? = null
) {
    // 获取实际的 APPID
    fun getAppid(): String? {
        return data?.data?.appid
    }

    // 只判断外层 code=1
    fun isSuccess(): Boolean = code == 1
}

/**
 * 语音配置数据
 */
data class VoiceConfigData(
    @SerializedName("code")
    val code: Int = 0,
    
    @SerializedName("msg")
    val msg: String = "",
    
    @SerializedName("data")
    val data: VoiceConfigInfo? = null
)

/**
 * 语音配置信息
 */
data class VoiceConfigInfo(
    @SerializedName("appid")
    val appid: String = "",
    
    @SerializedName("api_secret")
    val secret: String = "",
    //2026/6/17 新增字段
    @SerializedName("api_key")
    val api_key: String = "",

    @SerializedName("compress_rate")
    val compressRate: Double = 0.0,

    @SerializedName("voice_type")
    val voice_type: String = ""
)

/**
 * 登录响应
 * 返回格式：
 * 成功：
 * {
 *   "code": 1,
 *   "show": 0,
 *   "msg": "",
 *   "data": {
 *     "name": "EXAMPLE",
 *     "avatar": "EXAMPLE",
 *     "role_name": "",
 *     "token": "EXAMPLE"
 *   }
 * }
 * 失败（密码错误等）：
 * {
 *   "code": 0,
 *   "show": 1,
 *   "msg": "账号或密码错误",
 *   "data": []
 * }
 */
data class LoginResponse(
    @SerializedName("code")
    val code: Int = 0,
    
    @SerializedName("msg")
    val msg: String = "",
    
    @SerializedName("show")
    val show: Int = 0,
    
    @SerializedName("data")
    val data: LoginData? = null
) {
    fun isSuccess(): Boolean = code == 1
}

/**
 * 解析登录响应（兼容 data 为数组的情况）
 */
fun parseLoginResponse(json: String): LoginResponse {
    return try {
        val gson = com.google.gson.Gson()
        val jsonElement = com.google.gson.JsonParser.parseString(json)
        val jsonObject = jsonElement.asJsonObject
        
        val code = jsonObject.get("code")?.asInt ?: 0
        val msg = jsonObject.get("msg")?.asString ?: ""
        val show = jsonObject.get("show")?.asInt ?: 0
        
        // 处理 data 字段：可能是对象也可能是数组
        val dataElement = jsonObject.get("data")
        val loginData: LoginData? = when {
            dataElement == null -> null
            dataElement.isJsonArray -> {
                // 失败情况：data 是空数组 []
                null
            }
            dataElement.isJsonObject -> {
                // 成功情况：data 是对象
                gson.fromJson<LoginData>(dataElement, LoginData::class.java)
            }
            else -> null
        }
        
        LoginResponse(
            code = code,
            msg = msg,
            show = show,
            data = loginData
        )
    } catch (e: Exception) {
        e.printStackTrace()
        LoginResponse(code = 0, msg = "解析失败：${e.message}", show = 1)
    }
}

/**
 * 登录数据
 */
data class LoginData(
    @SerializedName("name")
    val name: String = "",
    
    @SerializedName("avatar")
    val avatar: String? = null,
    
    @SerializedName("role_name")
    val roleName: String = "",
    
    @SerializedName("token")
    val token: String = ""
)

/**
 * 登出响应
 */
data class LogoutResponse(
    @SerializedName("code")
    val code: Int = 0,
    
    @SerializedName("msg")
    val msg: String = "",
    
    @SerializedName("show")
    val show: Int = 0
) {
    fun isSuccess(): Boolean = code == 1
}

