package com.dhst.autostep.manager

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhst.autostep.api.ApiClient
import com.dhst.autostep.model.BrandVS
import com.dhst.autostep.data.CarRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async

/** 配置随页面模型保留。SDK 仍使用本地 AppID，压缩质量来自服务器。 */
internal class EditorViewModel : ViewModel() {
    val cars = CarRepository
    private val config = viewModelScope.async(Dispatchers.IO) {
        val response = ApiClient.getVoiceConfig()
        if (response.isSuccess()) response.data?.data else null
    }

    var compressRate = 0.0
        private set

    suspend fun loadConfig(): String? {
        val value = config.await()
        compressRate = value?.compressRate ?: 0.0
        return value?.appid
    }
}

// 草稿自带 ID 时不依赖网络。旧草稿仅在车型相符时才使用上次选择。
internal fun resolveBrand(
    model: String, savedId: String?, lastModel: String?, lastId: String?, brands: List<BrandVS>
): BrandVS? {
    if (model.isBlank() || model == "请选择车型") return null
    val id = savedId?.toIntOrNull()?.takeIf { it > 0 }
        ?: lastId?.toIntOrNull()?.takeIf { it > 0 && lastModel == model }
    return if (id != null) BrandVS(id, model)
    else brands.singleOrNull { it.vsCode == model && it.id > 0 }
}
