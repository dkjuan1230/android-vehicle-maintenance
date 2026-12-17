package com.dhst.autostep.manager

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.dhst.autostep.api.ApiClient
import com.dhst.autostep.model.UploadImageResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal class StepImages(private val context: Context) {
    fun cameraFile(): File = File.createTempFile("JPEG_", ".jpg", context.cacheDir)

    fun uri(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun importPhoto(uri: Uri): File? {
        var target: File? = null
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val file = File.createTempFile("UPLOAD_", ".jpg", context.cacheDir)
                target = file
                file.outputStream().buffered().use { input.copyTo(it, 64 * 1024) }
                file
            }
        } catch (e: Exception) {
            target?.delete()
            Log.w("StepImages", "图片导入失败", e)
            null
        }
    }

    suspend fun upload(original: File, rate: Double): UploadImageResponse = withContext(Dispatchers.IO) {
        val compressed = compress(original, rate)
        try {
            ApiClient.uploadImage(compressed ?: original)
        } finally {
            compressed?.delete()
        }
    }

    // 保持原始尺寸和 JPEG 质量规则，压缩失败仍上传原文件。
    private fun compress(original: File, rate: Double): File? {
        if (rate <= 0 || rate >= 1) return null
        var target: File? = null
        return try {
            val bitmap = BitmapFactory.decodeFile(original.absolutePath) ?: return null
            try {
                val file = File.createTempFile("comp_", ".jpg", context.cacheDir)
                target = file
                file.outputStream().buffered().use {
                    check(bitmap.compress(Bitmap.CompressFormat.JPEG, (rate * 100).toInt(), it))
                }
                file
            } finally {
                bitmap.recycle()
            }
        } catch (e: Exception) {
            target?.delete()
            Log.w("StepImages", "图片压缩失败，使用原图", e)
            null
        }
    }
}
