package com.dhst.autostep.data

import com.dhst.autostep.api.ApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object CarRepository {
    suspend fun brands() = withContext(Dispatchers.IO) { ApiClient.getBrandVSList() }
    suspend fun groups(vsId: String) = withContext(Dispatchers.IO) { ApiClient.getVsSubGroupList(vsId) }
    suspend fun items(vsId: String, group: String) = withContext(Dispatchers.IO) {
        ApiClient.getMaintainItemList(vsId, group)
    }
}
