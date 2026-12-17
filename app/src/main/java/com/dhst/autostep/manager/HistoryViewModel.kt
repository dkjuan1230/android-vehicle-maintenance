package com.dhst.autostep.manager

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhst.autostep.model.TaskModel
import com.dhst.autostep.util.DataManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class HistoryViewModel : ViewModel() {
    private val items = MutableStateFlow<List<TaskModel>?>(null)
    val history = items.asStateFlow()
    private var refresh: Job? = null

    fun reload() {
        refresh?.cancel()
        refresh = viewModelScope.launch {
            items.value = withContext(Dispatchers.IO) {
                DataManager.getTaskList().filter { !it.isDraft && it.taskName.isNotBlank() }
            }
        }
    }

    fun delete(id: String) {
        DataManager.deleteTask(id)
        reload()
    }
}
