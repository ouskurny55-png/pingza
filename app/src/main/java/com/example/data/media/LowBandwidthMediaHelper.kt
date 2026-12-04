package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.example.data.local.AttachmentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class PreparedAttachment(
    val localUri: String,
    val fileName: String,
    val mimeType: String,
    val type: AttachmentType,
    val sizeBytes: Long
)

class LowBandwidthMediaHelper(private val context: Context) {

    private val attachmentsDir: File by lazy {
        File(context.filesDir, "attachments").apply { if (!exists()) mkdirs() }
    }

    suspend fun prepareImage(sourceUri: Uri, lowBandwidthMode: Boolean): Result<PreparedAttachment> =
        withContext(Dispatchers.IO) {
            runCatching {
                val maxDimension = if (lowBandwidthMode) 900 else 1440
                val jpegQuality = if (lowBandwidthMode) 62 else 82

                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, boundsOpts)
                }

                var sampleSize = 1
                val width = boundsOpts.outWidth
                val height = boundsOpts.outHeight
                if (width > maxDimension || height > maxDimension) {
                    val halfW = width / 2
                    val halfH = height / 2
                    while ((halfW / sampleSize) >= maxDimension || (halfH / sampleSize) >= maxDimension) {
                        sampleSize *= 2
                    }
                }

                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val decoded = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, decodeOpts)
                } ?: error("Unable to read selected image")

                val scaled = scaleBitmapIfNeeded(decoded, maxDimension)
                if (scaled !== decoded) decoded.recycle()

                val fileName = "img_${UUID.randomUUID().toString().take(8)}.jpg"
                val destFile = File(attachmentsDir, fileName)
                FileOutputStream(destFile).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
                }
                scaled.recycle()

                PreparedAttachment(
                    localUri = Uri.fromFile(destFile).toString(),
                    fileName = fileName,
                    mimeType = "image/jpeg",
                    type = AttachmentType.IMAGE,
                    sizeBytes = destFile.length()
                )
            }
        }

    suspend fun prepareDocument(sourceUri: Uri, maxSizeBytes: Long = 2L * 1024L * 1024L): Result<PreparedAttachment> =
        withContext(Dispatchers.IO) {
            runCatching {
                val displayName = resolveDisplayName(sourceUri) ?: "file_${System.currentTimeMillis()}"
                val mimeType = context.contentResolver.getType(sourceUri) ?: "application/octet-stream"
                val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                val destFile = File(attachmentsDir, "${UUID.randomUUID().toString().take(6)}_$safeName")

                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buffer = ByteArray(8 * 1024)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > maxSizeBytes) {
                                destFile.delete()
                                error("File exceeds 2 MB limit")
                            }
                            output.write(buffer, 0, read)
                        }
                    }
                } ?: error("Unable to open selected file")

                val isImage = mimeType.startsWith("image/") || safeName.lowercase().let {
                    it.endsWith(".jpg") || it.endsWith(".jpeg") || it.endsWith(".png") || it.endsWith(".webp")
                }

                PreparedAttachment(
                    localUri = Uri.fromFile(destFile).toString(),
                    fileName = displayName,
                    mimeType = mimeType,
                    type = if (isImage) AttachmentType.IMAGE else AttachmentType.FILE,
                    sizeBytes = destFile.length()
                )
            }
        }

    fun toDataUrl(localUri: String?, mimeType: String, maxBytes: Int = 450 * 1024): String? {
        if (localUri.isNullOrBlank()) return null
        if (localUri.startsWith("data:") || localUri.startsWith("http")) return localUri
        return runCatching {
            val file = Uri.parse(localUri).path?.let { File(it) } ?: return null
            if (!file.exists() || file.length() > maxBytes) return null
            val bytes = file.readBytes()
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            "data:$mimeType;base64,$encoded"
        }.getOrNull()
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
    }

    private fun scaleBitmapIfNeeded(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDimension && h <= maxDimension) return bitmap
        val ratio = minOf(maxDimension.toFloat() / w, maxDimension.toFloat() / h)
        val newW = (w * ratio).toInt().coerceAtLeast(1)
        val newH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }
}
