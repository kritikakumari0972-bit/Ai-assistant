package com.vovatrix.ai.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException

data class LocalAttachment(
    val displayName: String,
    val mimeType: String,
    val path: String,
    val sizeBytes: Long
)

/** Copies user-selected files to app-private storage. No broad storage permission is required. */
class AttachmentStore(private val context: Context) {
    fun import(uri: Uri): LocalAttachment {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri)?.lowercase() ?: "application/octet-stream"
        val supported = mime.startsWith("image/") ||
            mime == "application/pdf" ||
            mime == "text/plain" ||
            mime == "text/markdown" ||
            mime == "text/csv" ||
            mime == "application/json"
        require(supported) { "Choose an image, PDF, TXT, Markdown, CSV or JSON file." }

        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }?.take(120) ?: "attachment"
        val directory = File(context.filesDir, "attachments").apply { mkdirs() }
        val safeName = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val target = File(directory, System.currentTimeMillis().toString() + "-" + safeName)
        val input = resolver.openInputStream(uri) ?: throw IOException("Could not open the selected file.")
        var total = 0L
        input.use { source ->
            target.outputStream().use { sink ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_BYTES) { "File is larger than 8 MiB. Choose a smaller file." }
                    sink.write(buffer, 0, count)
                }
            }
        }
        require(total > 0L) { "The selected file is empty." }
        return LocalAttachment(name, mime, target.absolutePath, total)
    }

    companion object {
        const val MAX_BYTES = 8L * 1024L * 1024L
    }
}
