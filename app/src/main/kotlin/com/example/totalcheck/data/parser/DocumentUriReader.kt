package com.example.totalcheck.data.parser

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.InputStreamReader

data class LoadedUriDocument(
    val displayName: String?,
    val titleFallback: String?,
    val content: String
)

object DocumentUriReader {

    const val MAX_IMPORT_BYTES: Long = 2L * 1024L * 1024L // 2 MB safety ceiling
    private const val MAX_IMPORT_CHARS: Int = 2 * 1024 * 1024

    fun readUtf8Document(
        context: Context,
        uri: Uri,
        maxBytes: Long = MAX_IMPORT_BYTES
    ): LoadedUriDocument? {
        var displayName: String? = null
        var declaredSize: Long = -1L

        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        declaredSize = cursor.getLong(sizeIdx)
                    }
                }
            }
        }

        if (declaredSize > maxBytes) {
            return null
        }

        val content = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val reader = InputStreamReader(stream, Charsets.UTF_8)
                val sb = StringBuilder()
                val buffer = CharArray(8192)
                var totalChars = 0
                while (true) {
                    val read = reader.read(buffer)
                    if (read < 0) break
                    totalChars += read
                    if (totalChars > MAX_IMPORT_CHARS) {
                        return@use null
                    }
                    sb.append(buffer, 0, read)
                }
                sb.toString()
            }
        }.getOrNull() ?: return null

        val rawName = displayName ?: uri.lastPathSegment?.substringAfterLast('/')
        val baseTitle = rawName
            ?.substringBeforeLast('.')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        return LoadedUriDocument(
            displayName = displayName,
            titleFallback = baseTitle,
            content = content
        )
    }
}
