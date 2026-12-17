package com.dhst.autostep.api

import com.dhst.autostep.model.ApiResponse
import com.dhst.autostep.model.ApiResponseData
import com.dhst.autostep.model.BrandVSResponse
import com.dhst.autostep.model.parseBrandVSResponse
import com.dhst.autostep.model.LoginResponse
import com.dhst.autostep.model.parseLoginResponse
import com.dhst.autostep.model.LogoutResponse
import com.dhst.autostep.model.SubmitStepRequest
import com.dhst.autostep.model.SubmitStepDataInfo
import com.dhst.autostep.model.DraftDetailInfo
import com.dhst.autostep.model.UploadImageResponse
import com.dhst.autostep.model.VersionResponse
import com.dhst.autostep.model.VoiceConfigResponse
import com.dhst.autostep.model.VsGroupResponse
import com.dhst.autostep.model.MaintainItemResponse
import com.dhst.autostep.util.DataManager
import com.google.gson.Gson
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * API 客户端
 * 服务器地址：https://api.example.invalid
 */
object ApiClient {

    private val gson = Gson()
    private data class HttpResult(val code: Int, val isSuccessful: Boolean, val body: String)

    private fun execute(request: Request, http: OkHttpClient = client): HttpResult =
        http.newCall(request).execute().use {
            HttpResult(it.code, it.isSuccessful, it.body?.string().orEmpty())
        }

    // 两个接口都将平铺的 data 包装为 ApiResponseData；错误响应可能返回数组。
    internal fun <T> parseObject(body: String, type: Class<T>): ApiResponse<T> {
        val root = com.google.gson.JsonParser.parseString(body).asJsonObject
        val code = root.get("code")?.asInt ?: 0
        val msg = root.get("msg")?.asString.orEmpty()
        val data = root.get("data")
        if (code == 0 || data?.isJsonArray == true) return ApiResponse(code = code, msg = msg)
        val value = data?.takeIf { it.isJsonObject }?.let { gson.fromJson(it, type) }
        return ApiResponse(code, msg, root.get("show")?.asInt ?: 0, ApiResponseData(data = value))
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)  // 上传图片需要更长时间
        .build()

    // 上传后服务端处理图片可能较慢，只延长图片接口的读取等待。
    private val uploadClient = client.newBuilder()
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private const val BASE_URL = "https://api.example.invalid"
    private const val APP_KEY = ""

    private var cachedToken: String? = null

    /**
     * 生成 Token: md5(app_key + date('Y-m-d'))
     * 仅用于图片上传接口
     */
    private fun generateToken(): String {
        try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            val dateStr = sdf.format(Date())
            val raw = APP_KEY + dateStr

            val md = MessageDigest.getInstance("MD5")
            val digest = md.digest(raw.toByteArray())
            val sb = StringBuilder()
            for (b in digest) {
                sb.append(String.format("%02x", b))
            }
            cachedToken = sb.toString()
            return cachedToken!!
        } catch (e: Exception) {
            return ""
        }
    }

    /**
     * 获取 Token（登录 token 优先，其次缓存）
     * 注意：不再使用 MD5 生成的 token，未登录时返回空字符串
     */
    fun getToken(): String {
        // 优先使用登录后的 token
        DataManager.getToken()?.let { token ->
            if (token.isNotEmpty()) {
                return token
            }
        }
        // 其次使用缓存
        cachedToken?.let { return it }
        // 未登录时返回空字符串（不再使用 MD5 token）
        return ""
    }

    /**
     * 清除缓存的 Token（用于 token 失效时）
     */
    fun clearToken() {
        cachedToken = null
    }

    /**
     * 登录
     * @param account 账号
     * @param password 密码
     * @param terminal 登录终端：1=pc 管理后台，2=手机管理后台
     */
    fun login(account: String, password: String, terminal: Int = 2): LoginResponse {
        val url = "$BASE_URL/adminapi/login/account"

        try {
            // 使用 form-urlencoded 格式
            val requestBody = "account=$account&password=$password&terminal=$terminal".toRequestBody("application/x-www-form-urlencoded".toMediaType())

            // 可选：带上 token（如果有）
            val token = getToken()
            val request = Request.Builder()
                .url(url)
                .post(requestBody)
                .apply {
                    if (token.isNotEmpty()) {
                        addHeader("token", token)
                    }
                }
                .build()

            val responseBody = execute(request).body

            if (responseBody.isNotEmpty()) {
                // 使用灵活的解析函数处理 data 可能是数组或对象的情况
                return parseLoginResponse(responseBody)
            } else {
                return LoginResponse(code = 0, msg = "服务器返回空响应", show = 1)
            }
        } catch (e: Exception) {
            return LoginResponse(code = 0, msg = "网络错误：${e.message}", show = 1)
        }
    }

    /**
     * 登出
     */
    fun logout(): LogoutResponse {
        val url = "$BASE_URL/adminapi/login/logout"

        val request = Request.Builder()
            .url(url)
            .post("".toRequestBody("application/json".toMediaType()))
            .build()

        return gson.fromJson(execute(request).body, LogoutResponse::class.java)
    }

    /**
     * 获取品牌车型列表
     * GET /api/ccms/getBrandVSList
     * @return BrandVSResponse，如果返回"无效的 token"，code=-1 表示需要重新登录
     */
    suspend fun getBrandVSList(): BrandVSResponse {
        return try {
            val token = getToken()

            val request = Request.Builder()
                .url("$BASE_URL/adminapi/ccms/getBrandVSList")
                .addHeader("token", token)
                .get()
                .build()

            val response = execute(request)
            val responseBody = response.body

            if (response.isSuccessful && responseBody.isNotEmpty()) {
                // 使用灵活的解析函数处理 data 可能是数组或对象的情况
                val result = parseBrandVSResponse(responseBody)

                // 检测 token 无效的情况
                if (result.msg.contains("无效的 token", ignoreCase = true)) {
                    return BrandVSResponse(code = -1, msg = "无效的 token，请重新登录", show = 1)
                }

                result
            } else {
                BrandVSResponse(code = 0, msg = "请求失败：${response.code}")
            }
        } catch (e: Exception) {
            BrandVSResponse(code = 0, msg = "网络错误：${e.message}")
        }
    }

    /**
     * 上传单张图片
     * POST /api/upload/step_image
     * 注意：此接口使用 MD5 生成的 token，不使用登录 token
     */
    suspend fun uploadImage(imageFile: File): UploadImageResponse {
        val started = System.nanoTime()
        try {
            val token = generateToken()  // 使用 MD5 生成的 token

            val fileBody = imageFile.asRequestBody("image/*".toMediaType())
            val requestBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", imageFile.name, fileBody)
                .build()

            val request = Request.Builder()
                .url("$BASE_URL/api/upload/step_image")
                .addHeader("token", token)
                .post(requestBody)
                .build()

            val response = execute(request, uploadClient)
            val responseBody = response.body

            if (response.isSuccessful && responseBody.isNotEmpty()) {
                // 先检查是否是错误响应（data 是数组）
                val jsonElement = com.google.gson.JsonParser.parseString(responseBody)
                val jsonObject = jsonElement.asJsonObject
                val code = jsonObject.get("code")?.asInt ?: 0
                val msg = jsonObject.get("msg")?.asString ?: ""
                val dataElement = jsonObject.get("data")

                // 如果 code=0 或 data 是数组，说明是错误响应
                if (code == 0 || (dataElement != null && dataElement.isJsonArray)) {
                    return UploadImageResponse(code = code, msg = msg)
                }

                val uploadResponse = gson.fromJson(responseBody, UploadImageResponse::class.java)
                return uploadResponse
            } else {
                return UploadImageResponse(code = 0, msg = "上传失败：${response.code}")
            }
        } catch (e: Exception) {
            if (e is java.net.SocketTimeoutException) {
                val elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
                android.util.Log.w("ImageUpload", "上传超时 bytes=${imageFile.length()} elapsedMs=$elapsed", e)
            }
            return UploadImageResponse(code = 0, msg = "网络错误：${e.message}")
        }
    }

    /**
     * 提交步骤数据
     * POST /api/ccms/addContent
     * @param appVersion 应用版本号（可选，从 BuildConfig 或 PackageManager 获取）
     */
    suspend fun submitStepData(request: SubmitStepRequest, appVersion: String? = null): ApiResponse<SubmitStepDataInfo> {
        try {
            val token = getToken()
            val json = gson.toJson(request)
            val mediaType = "application/json; charset=utf-8".toMediaType()
            val body = json.toRequestBody(mediaType)

            // URL 编码 item_name，防止中文乱码
            val encodedItemName = java.net.URLEncoder.encode(request.itemName, "UTF-8")

            var url = "$BASE_URL/adminapi/ccms/addContent?vs_id=${request.vsId}" +
                      "&module_type=${request.moduleType}" +
                      "&item_name=${encodedItemName}"

            // 添加 group_sn 参数（如果存在）
            if (!request.groupSn.isNullOrBlank()) {
                url += "&group_sn=${request.groupSn}"
            }

            // 添加 draft_id 参数（如果存在）
            if (!request.draftId.isNullOrBlank()) {
                url += "&draft_id=${request.draftId}"
            }

            // 添加 app_version 参数
            if (!appVersion.isNullOrBlank()) {
                url += "&app_version=${appVersion}"
            }

            val httpRequest = Request.Builder()
                .url(url)
                .addHeader("token", token)
                .post(body)
                .build()

            val response = execute(httpRequest)
            val responseBody = response.body

            if (response.isSuccessful && responseBody.isNotEmpty()) {
                return parseObject(responseBody, SubmitStepDataInfo::class.java)
            } else {
                return ApiResponse(code = 0, msg = "提交失败：${response.code}")
            }
        } catch (e: Exception) {
            return ApiResponse(code = 0, msg = "网络错误：${e.message}")
        }
    }

    /**
     * 查询草稿详情
     * GET /adminapi/ccms/getDraftDetail
     * @param draftId 服务器返回的 draft_id
     */
    suspend fun getDraftDetail(draftId: String): ApiResponse<DraftDetailInfo> {
        try {
            val token = getToken()

            val url = "$BASE_URL/adminapi/ccms/getDraftDetail?draft_id=${draftId}"

            val request = Request.Builder()
                .url(url)
                .addHeader("token", token)
                .get()
                .build()

            val response = execute(request)
            val responseBody = response.body

            if (response.isSuccessful && responseBody.isNotEmpty()) {
                return parseObject(responseBody, DraftDetailInfo::class.java)
            } else {
                return ApiResponse(code = 0, msg = "查询失败：${response.code}")
            }
        } catch (e: Exception) {
            return ApiResponse(code = 0, msg = "网络错误：${e.message}")
        }
    }

    /**
     * 获取语音配置
     * GET /api/ccms/getVoiceConfig
     */
    suspend fun getVoiceConfig(): VoiceConfigResponse {
        return try {
            val token = getToken()

            val request = Request.Builder()
                .url("$BASE_URL/adminapi/ccms/getVoiceConfig")
                .addHeader("token", token)
                .get()
                .build()

            val response = execute(request)
            val responseBody = response.body

            if (response.isSuccessful && responseBody.isNotEmpty()) {
                gson.fromJson(responseBody, VoiceConfigResponse::class.java)
            } else {
                VoiceConfigResponse(code = 0, msg = "请求失败：${response.code}")
            }
        } catch (e: Exception) {
            VoiceConfigResponse(code = 0, msg = "网络异常：${e.message}")
        }
    }

    /**
     * 获取版本信息
     * GET /adminapi/version.version/getVersion
     * @param appId 应用 ID，固定为 2
     */
    suspend fun getVersion(appId: String = "2"): VersionResponse {
        return try {
            // 尝试获取 token（已登录用户使用登录 token，未登录使用空）
            val token = getToken()
            val url = "$BASE_URL/adminapi/version.version/getVersion?app_id=$appId"

            val request = Request.Builder()
                .url(url)
                .apply {
                    if (token.isNotEmpty()) {
                        addHeader("token", token)
                    }
                }
                .get()
                .build()

            val response = execute(request)
            val responseBody = response.body

            if (response.isSuccessful && responseBody.isNotEmpty()) {
                gson.fromJson(responseBody, VersionResponse::class.java)
            } else {
                VersionResponse(code = 0, msg = "请求失败：${response.code}")
            }
        } catch (e: Exception) {
            VersionResponse(code = 0, msg = "网络错误：${e.message}")
        }
    }

    /**
     * 获取车型分组列表
     * GET /adminapi/ccms/getVsSubGroupList
     * @param vsId 车型 ID
     */
    suspend fun getVsSubGroupList(vsId: String): VsGroupResponse {
        return try {
            val token = getToken()

            val request = Request.Builder()
                .url("$BASE_URL/adminapi/ccms/getVsSubGroupList?vs_id=$vsId")
                .addHeader("token", token)
                .get()
                .build()

            val response = execute(request)
            val responseBody = response.body

            if (response.isSuccessful && responseBody.isNotEmpty()) {
                gson.fromJson(responseBody, VsGroupResponse::class.java)
            } else {
                VsGroupResponse(code = 0, msg = "请求失败：${response.code}")
            }
        } catch (e: Exception) {
            VsGroupResponse(code = 0, msg = "网络错误：${e.message}")
        }
    }

    /**
     * 获取维修项列表
     * GET /adminapi/ccms/getVsMaintainItemList
     * @param vsId 车型 ID
     * @param groupSn 分组 ID（来自上一个接口选中的 item id）
     */
    suspend fun getMaintainItemList(vsId: String, groupSn: String): MaintainItemResponse {
        return try {
            val token = getToken()

            val request = Request.Builder()
                .url("$BASE_URL/adminapi/ccms/getVsMaintainItemList?vs_id=$vsId&group_sn=$groupSn")
                .addHeader("token", token)
                .get()
                .build()

            val response = execute(request)
            val responseBody = response.body

            if (response.isSuccessful && responseBody.isNotEmpty()) {
                gson.fromJson(responseBody, MaintainItemResponse::class.java)
            } else {
                MaintainItemResponse(code = 0, msg = "请求失败：${response.code}")
            }
        } catch (e: Exception) {
            MaintainItemResponse(code = 0, msg = "网络错误：${e.message}")
        }
    }
}
