package com.dhst.autostep.model

import com.google.gson.annotations.SerializedName

/**
 * 车型分组列表响应
 * 接口：GET /adminapi/ccms/getVsSubGroupList
 * 参数：vs_id
 * 返回格式：
 * {
 *   "code": 1,
 *   "show": 0,
 *   "msg": "success",
 *   "data": [
 *     {
 *       "id": "1",
 *       "name": "维修材料",
 *       "level": 1,
 *       "children": [
 *         {
 *           "id": "1071",
 *           "name": "专用工具 (1071)",
 *           "level": 2
 *         }
 *       ]
 *     }
 *   ]
 * }
 */
data class VsGroupResponse(
    @SerializedName("code")
    val code: Int = 0,
    
    @SerializedName("show")
    val show: Int = 0,
    
    @SerializedName("msg")
    val msg: String = "",
    
    @SerializedName("data")
    val data: List<VsGroupItem>? = null
) {
    fun isSuccess(): Boolean = code == 1
    
    fun getGroupList(): List<VsGroupItem>? = data
}

/**
 * 车型分组项
 */
data class VsGroupItem(
    @SerializedName("id")
    val id: String,
    
    @SerializedName("name")
    val name: String,
    
    @SerializedName("level")
    val level: Int = 1,
    
    @SerializedName("children")
    val children: List<VsGroupItem>? = null
) {
    override fun toString(): String = name
}

/**
 * 维修项列表响应
 * 接口：GET /adminapi/ccms/addContent
 * 参数：vs_id, group_sn
 * 返回格式：
 * {
 *   "code": 1,
 *   "show": 0,
 *   "msg": "success",
 *   "data": [
 *     {
 *       "id": 686,
 *       "group_sn": "4311",
 *       "item_name": "前弹簧"
 *     }
 *   ]
 * }
 */
data class MaintainItemResponse(
    @SerializedName("code")
    val code: Int = 0,
    
    @SerializedName("show")
    val show: Int = 0,
    
    @SerializedName("msg")
    val msg: String = "",
    
    @SerializedName("data")
    val data: List<MaintainItem>? = null
) {
    fun isSuccess(): Boolean = code == 1
    
    fun getItemList(): List<MaintainItem>? = data
}

/**
 * 维修项
 */
data class MaintainItem(
    @SerializedName("id")
    val id: Int,
    
    @SerializedName("group_sn")
    val groupSn: String,
    
    @SerializedName("item_name")
    val itemName: String
) {
    override fun toString(): String = itemName
}
