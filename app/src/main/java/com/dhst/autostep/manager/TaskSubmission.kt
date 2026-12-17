package com.dhst.autostep.manager

import android.content.Context
import android.util.Log
import com.dhst.autostep.api.ApiClient
import com.dhst.autostep.model.SubmitStepRequest
import com.dhst.autostep.model.TaskModel
import com.dhst.autostep.util.DataManager
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 每次提交独立持有图片映射，不引用页面的编辑列表。 */
internal class TaskSubmission(
    private val task: TaskModel,
    private val images: StepImages
) {
    private val urls = mutableMapOf<String, String>()

    class UploadFailure(message: String) : Exception(message)

    fun saveProgress(step: Int = 0, image: Int = 0) {
        DataManager.saveUploadProgress(task.id, urls, step, image)
    }

    // 录制页保留断点续传、逐张压缩和首个上传错误即中断的规则。
    suspend fun uploadRecording(
        rate: () -> Double,
        onRestored: (Int) -> Unit,
        onProgress: (Int) -> Unit
    ) {
        val previous = DataManager.getUploadProgress(task.id)?.uploadedImages.orEmpty()
        urls.putAll(withContext(Dispatchers.IO) { previous.filterKeys { File(it).exists() } })
        if (urls.size != previous.size) saveProgress()
        if (urls.isNotEmpty()) onRestored(urls.size)

        var completed = 0
        for ((i, step) in task.steps.withIndex()) {
            for ((j, path) in step.photos.withIndex()) {
                if (path !in urls) {
                    val file = File(path)
                    if (file.exists()) {
                        val result = images.upload(file, rate())
                        val url = result.getImageUrl()
                        if (result.code != 1 || url == null) {
                            saveProgress(i, j)
                            throw UploadFailure("第${i + 1}步，第${j + 1}张图片上传失败：${result.msg}")
                        }
                        urls[path] = url
                        saveProgress(i, j)
                    } else {
                        Log.w("TaskSubmission", "图片文件不存在：$path")
                    }
                }
                onProgress(++completed)
            }
        }
    }

    // 详情页沿用原有规则：复用远程链接，上传本地原图，单图失败时继续。
    suspend fun uploadDetail() {
        for (step in task.steps) {
            for (path in step.photos) {
                if (path.startsWith("http://") || path.startsWith("https://")) {
                    urls[path] = path
                    continue
                }
                val file = File(path)
                if (!file.exists()) {
                    Log.w("TaskSubmission", "图片文件不存在：$path")
                    continue
                }
                val result = images.upload(file, 0.0)
                val url = result.getImageUrl()
                if (result.code == 1 && url != null) urls[path] = url
                else Log.w("TaskSubmission", "图片上传失败：${result.msg}")
            }
        }
    }

    suspend fun submit(context: Context, vsId: String, groupSn: String, draftId: String) =
        withContext(Dispatchers.IO) {
            val request = SubmitStepRequest(
                vsId = vsId,
                moduleType = "maintain",
                itemName = task.taskName,
                stepJson = Gson().toJson(task.submissionSteps(urls)),
                groupSn = groupSn.ifEmpty { null },
                draftId = draftId.ifEmpty { "0" }
            )
            val version = try {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            } catch (_: Exception) {
                null
            }
            ApiClient.submitStepData(request, version)
        }
}
