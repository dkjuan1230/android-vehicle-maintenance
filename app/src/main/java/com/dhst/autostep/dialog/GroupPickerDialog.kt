package com.dhst.autostep.dialog

import android.app.AlertDialog
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import com.dhst.autostep.R
import com.dhst.autostep.model.VsGroupItem

/**
 * 分组选择弹框（带搜索框 + 两级列表）
 * 第一级：显示分组列表（data 内 item 的 name）
 * 第二级：点击后显示选中 item 的 children 列表
 */
class GroupPickerDialog(
    private val context: Context,
    private val groupList: List<VsGroupItem>,
    private val onGroupSelected: (VsGroupItem) -> Unit
) {

    private var dialog: AlertDialog? = null
    private var currentLevel: Int = 1  // 1=一级列表，2=二级列表
    private var selectedParentGroup: VsGroupItem? = null

    // 当前显示的列表数据
    private var displayList: MutableList<String> = mutableListOf()
    private var displayItems: MutableList<VsGroupItem> = mutableListOf()

    fun show() {
        val builder = AlertDialog.Builder(context, androidx.appcompat.R.style.Theme_AppCompat_Light_Dialog_Alert)
        val contentView = LayoutInflater.from(context).inflate(R.layout.dialog_group_picker, null)

        builder.setView(contentView)

        dialog = builder.create()
        dialog?.show()

        // 获取 view 引用
        val btnBack = contentView.findViewById<ImageView>(R.id.btnBack)
        val tvTitle = contentView.findViewById<TextView>(R.id.dialogTitle)
        val etSearch = contentView.findViewById<EditText>(R.id.etSearch)
        val listView = contentView.findViewById<ListView>(R.id.groupList)

        // 初始化显示一级列表
        updateTitle(tvTitle, null)

        // 调试日志

        refreshList(groupList)

        // 返回箭头点击事件
        btnBack.setOnClickListener {
            if (currentLevel == 1) {
                // 第一级：关闭弹框
                dialog?.dismiss()
            } else {
                // 第二级：返回主组列表
                currentLevel = 1
                updateTitle(tvTitle, null)
                etSearch.text?.clear()
                refreshList(groupList)
                selectedParentGroup = null
            }
        }

        // 搜索框监听
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                filterList(s.toString())
            }
        })

        // 列表点击事件
        listView.setOnItemClickListener { _, _, position, _ ->
            val selectedItem = displayItems[position]

            if (currentLevel == 1) {
                // 第一级：点击后显示 children
                if (selectedItem.children != null && selectedItem.children.isNotEmpty()) {
                    selectedParentGroup = selectedItem
                    currentLevel = 2
                    updateTitle(tvTitle, selectedItem.name)
                    etSearch.text?.clear()
                    refreshList(selectedItem.children)
                } else {
                    // 没有 children，直接选中
                    onGroupSelected(selectedItem)
                    dialog?.dismiss()
                }
            } else {
                // 第二级：点击后选中并关闭
                onGroupSelected(selectedItem)
                dialog?.dismiss()
            }
        }
    }

    /**
     * 更新标题
     */
    private fun updateTitle(tvTitle: TextView, parentGroupName: String?) {
        if (currentLevel == 1) {
            tvTitle.text = "选择主组"
        } else {
            tvTitle.text = "主组：${parentGroupName ?: ""}"
        }
    }

    /**
     * 刷新列表数据
     */
    private fun refreshList(items: List<VsGroupItem>) {
        displayItems.clear()
        displayItems.addAll(items)

        displayList.clear()
        displayList.addAll(items.map { it.name })

        // 更新 ListView 适配器
        val adapter = ArrayAdapter(
            context,
            android.R.layout.simple_list_item_1,
            displayList
        )
        val listView = dialog?.findViewById<ListView>(R.id.groupList)
        listView?.adapter = adapter
    }

    /**
     * 过滤列表（搜索功能）
     */
    private fun filterList(query: String) {
        val filteredItems = if (query.isBlank()) {
            if (currentLevel == 1) groupList else selectedParentGroup?.children ?: emptyList()
        } else {
            val currentList = if (currentLevel == 1) groupList else selectedParentGroup?.children ?: emptyList()
            currentList.filter { it.name.contains(query, ignoreCase = true) }
        }

        refreshList(filteredItems)
    }

    fun dismiss() {
        dialog?.dismiss()
    }
}
