package com.example.totalcheck.data.io

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader

data class LoadedUriDocument(
    val displayName: String?,
    val titleFallback: String?,
    val content: String
)

object DocumentUriReader {

    const val MAX_IMPORT_BYTES: Long = 2L * 1024L * 1024L // 2 MB safety ceiling
    private const val MAX_IMPORT_CHARS: Int = 2 * 1024 * 1024

    /**
     * Pure Kotlin stream reader enforcing both UTF-8 byte ceiling and decoded character ceiling
     * so unit tests can directly verify exact boundary behavior without Android ContentResolver.
     */
    internal fun readUtf8StreamWithLimit(
        input: InputStream,
        maxBytes: Int = MAX_IMPORT_BYTES.toInt(),
    ): Result<String> {
        val safeMaxBytes = maxBytes.coerceAtLeast(1).toLong()
        val safeMaxChars = safeMaxBytes.coerceAtMost(MAX_IMPORT_CHARS.toLong()).toInt()
        return runCatching {
            val boundedStream = BoundedCountingInputStream(input, safeMaxBytes)
            val reader = InputStreamReader(boundedStream, Charsets.UTF_8)
            val sb = StringBuilder()
            val buffer = CharArray(8192)
            var totalChars = 0
            while (true) {
                val read = reader.read(buffer)
                if (read < 0) break
                totalChars += read
                if (totalChars > safeMaxChars) {
                    throw MaxBytesExceededException()
                }
                sb.append(buffer, 0, read)
            }
            sb.toString()
        }
    }

    fun readUtf8Document(
        context: Context,
        uri: Uri,
        maxBytes: Long = MAX_IMPORT_BYTES
    ): LoadedUriDocument? {
        val safeMaxBytes = maxBytes.coerceIn(1L, Int.MAX_VALUE.toLong())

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

        if (declaredSize > safeMaxBytes) {
            return null
        }

        val content = runCatching {
            context.contentResolver.openInputStream(uri)?.use { rawStream ->
                readUtf8StreamWithLimit(
                    input = rawStream,
                    maxBytes = safeMaxBytes.toInt(),
                ).getOrNull()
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

    internal class MaxBytesExceededException : IOException("Document exceeds maximum allowed bytes")

    private class BoundedCountingInputStream(
        private val delegate: InputStream,
        private val maxBytes: Long,
    ) : InputStream() {
        private var bytesRead: Long = 0L

        override fun read(): Int {
            val value = delegate.read()
            if (value >= 0) {
                bytesRead += 1L
                if (bytesRead > maxBytes) {
                    throw MaxBytesExceededException()
                }
            }
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val count = delegate.read(b, off, len)
            if (count > 0) {
                bytesRead += count.toLong()
                if (bytesRead > maxBytes) {
                    throw MaxBytesExceededException()
                }
            }
            return count
        }

        override fun close() {
            delegate.close()
        }
    }
}
