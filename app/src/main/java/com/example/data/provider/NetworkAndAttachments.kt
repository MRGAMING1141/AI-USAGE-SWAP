package com.example.data.provider

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.example.domain.model.AttachmentMeta
import com.example.domain.provider.ResolvedAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

interface NetworkMonitor {
    fun isOnline(): Boolean
}

class AndroidNetworkMonitor(context: Context) : NetworkMonitor {
    private val appContext = context.applicationContext

    override fun isOnline(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val activeNetwork = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

class AttachmentResolver(context: Context) {
    private val contentResolver = context.applicationContext.contentResolver

    suspend fun inspectUri(uri: Uri): AttachmentMeta? = withContext(Dispatchers.IO) {
        val mimeType = contentResolver.getType(uri) ?: "image/jpeg"
        if (!mimeType.startsWith("image/")) return@withContext null
        var displayName = "image.jpg"
        var sizeBytes = 0L
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
            }
        }
        AttachmentMeta(
            uri = uri.toString(),
            mimeType = mimeType,
            displayName = displayName,
            sizeBytes = sizeBytes,
        )
    }

    suspend fun resolveForSending(attachments: List<AttachmentMeta>): List<ResolvedAttachment> =
        withContext(Dispatchers.IO) {
            attachments.mapNotNull { meta ->
                runCatching {
                    val uri = Uri.parse(meta.uri)
                    val input = contentResolver.openInputStream(uri) ?: return@runCatching null
                    val rawBytes = input.use { it.readBytes() }
                    val safeBytes = downscaleIfNeeded(rawBytes)
                    val b64 = Base64.encodeToString(safeBytes, Base64.NO_WRAP)
                    val outputMime = if (safeBytes !== rawBytes) "image/jpeg" else meta.mimeType
                    ResolvedAttachment(
                        mimeType = outputMime,
                        base64Data = b64,
                        displayName = meta.displayName,
                    )
                }.getOrNull()
            }
        }

    private fun downscaleIfNeeded(bytes: ByteArray): ByteArray {
        if (bytes.size <= MAX_DIRECT_BYTES) return bytes
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return bytes
        val maxDim = 1280
        val scale = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height, 1f)
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
        if (scaled !== bitmap) scaled.recycle()
        bitmap.recycle()
        return out.toByteArray()
    }

    companion object {
        private const val MAX_DIRECT_BYTES = 1_500_000 // ~1.5MB cap for 4GB RAM efficiency
    }
}
