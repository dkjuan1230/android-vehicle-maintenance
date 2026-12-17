package com.dhst.autostep

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

import com.dhst.autostep.model.TaskModel
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import com.dhst.autostep.manager.HistoryViewModel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import com.google.android.material.appbar.MaterialToolbar
import java.text.SimpleDateFormat
import java.util.*

class HistoryListActivity : AppCompatActivity() {
    
    private lateinit var toolbar: MaterialToolbar
    private lateinit var recyclerView: RecyclerView
    private lateinit var emptyView: TextView
    private lateinit var adapter: HistoryAdapter
    
    private val model by viewModels<HistoryViewModel>()
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history_list)
        
        initViews()
        lifecycleScope.launch {
            model.history.filterNotNull().collect { items ->
                adapter.submitList(items)
                emptyView.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
                recyclerView.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
            }
        }
    }
    
    private fun initViews() {
        toolbar = findViewById(R.id.toolbar)
        recyclerView = findViewById(R.id.recyclerView)
        emptyView = findViewById(R.id.emptyView)
        
        // 返回按钮
        toolbar.setNavigationOnClickListener {
            finish()
        }
        
        // 适配器
        adapter = HistoryAdapter(
            onItemClick = { task ->
                openTask(task)
            },
            onDeleteClick = { task ->
                confirmDelete(task)
            }
        )
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter
    }
    
    
    private val detailLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        // 详情页提交后返回，刷新列表
        if (result.resultCode == TaskDetailActivity.RESULT_SUBMITTED) {
            model.reload()
        }
    }
    
    private fun openTask(task: TaskModel) {
        // 跳转到详情页
        val intent = Intent(this, TaskDetailActivity::class.java).apply {
            putExtra(TaskDetailActivity.EXTRA_TASK_ID, task.id)
        }
        detailLauncher.launch(intent)
    }
    
    private fun confirmDelete(task: TaskModel) {
        AlertDialog.Builder(this)
            .setTitle(R.string.confirm_delete)
            .setMessage(R.string.confirm_delete_msg)
            .setPositiveButton(R.string.delete) { _, _ ->
                model.delete(task.id)
                Toast.makeText(this, R.string.deleted, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
    
    override fun onResume() {
        super.onResume()
        model.reload()
    }
}

/**
 * 历史记录适配器
 */
class HistoryAdapter(
    private val onItemClick: (TaskModel) -> Unit,
    private val onDeleteClick: (TaskModel) -> Unit
) : ListAdapter<TaskModel, HistoryAdapter.ViewHolder>(object : DiffUtil.ItemCallback<TaskModel>() {
    override fun areItemsTheSame(oldItem: TaskModel, newItem: TaskModel) = oldItem.id == newItem.id
    override fun areContentsTheSame(oldItem: TaskModel, newItem: TaskModel) = oldItem == newItem
}) {
    
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    
    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvTaskName: TextView = itemView.findViewById(R.id.tvTaskName)
        private val tvCarModel: TextView = itemView.findViewById(R.id.tvCarModel)
        private val tvStepCount: TextView = itemView.findViewById(R.id.tvStepCount)
        private val tvSubmitTime: TextView = itemView.findViewById(R.id.tvSubmitTime)
        private val tvSyncStatus: TextView = itemView.findViewById(R.id.tvSyncStatus)
        private val btnDelete: ImageView = itemView.findViewById(R.id.btnDelete)
        
        fun bind(task: TaskModel) {
            tvTaskName.text = task.taskName
            tvCarModel.text = task.carModel
            tvStepCount.text = "${task.steps.size}步"
            tvSubmitTime.text = task.submitTime?.let { dateFormat.format(Date(it)) } ?: "-"
            
            // 同步状态
            if (task.isSynced) {
                tvSyncStatus.text = "已同步"
                tvSyncStatus.setTextColor(itemView.context.getColor(R.color.accent))
            } else {
                tvSyncStatus.text = "未同步"
                tvSyncStatus.setTextColor(itemView.context.getColor(R.color.warning))
            }
            
            // 点击事件
            itemView.setOnClickListener { onItemClick(task) }
            btnDelete.setOnClickListener { onDeleteClick(task) }
        }
    }
    
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_history, parent, false)
        return ViewHolder(view)
    }
    
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }
    

}
