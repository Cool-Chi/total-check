package com.example.totalcheck.data.io

import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests covering [DocumentUriReader.readUtf8StreamWithLimit] UTF-8 decoding
 * and strict byte-ceiling enforcement (preventing OOM on oversized SAF documents).
 */
class DocumentUriReaderTest {

    @Test
    fun readUtf8StreamWithLimit_readsEmptyAndMixedUtf8WithinLimit() {
        val emptyResult = DocumentUriReader.readUtf8StreamWithLimit(
            input = ByteArrayInputStream(ByteArray(0)),
            maxBytes = 1024,
        )
        assertTrue(emptyResult.isSuccess)
        assertEquals("", emptyResult.getOrNull())

        val text = "隨身清點板 TotalCheck ✅\n- [ ] 鑰匙\n- [x] 護照"
        val bytes = text.toByteArray(Charsets.UTF_8)
        val okResult = DocumentUriReader.readUtf8StreamWithLimit(
            input = ByteArrayInputStream(bytes),
            maxBytes = bytes.size + 16,
        )
        assertTrue(okResult.isSuccess)
        assertEquals(text, okResult.getOrNull())
    }

    @Test
    fun readUtf8StreamWithLimit_succeedsAtExactByteBoundaryAndFailsAtLimitPlusOne() {
        // Traditional Chinese characters are 3 UTF-8 bytes each: 4 chars = 12 UTF-8 bytes
        val exactText = "清點測試"
        val exactBytes = exactText.toByteArray(Charsets.UTF_8)
        assertEquals(12, exactBytes.size)

        val exactResult = DocumentUriReader.readUtf8StreamWithLimit(
            input = ByteArrayInputStream(exactBytes),
            maxBytes = 12,
        )
        assertTrue(exactResult.isSuccess)
        assertEquals(exactText, exactResult.getOrNull())

        // Adding 1 ASCII byte crosses the 12-byte ceiling even though char count (5) < 12
        val overByOne = (exactText + "!").toByteArray(Charsets.UTF_8)
        assertEquals(13, overByOne.size)
        val overResult = DocumentUriReader.readUtf8StreamWithLimit(
            input = ByteArrayInputStream(overByOne),
            maxBytes = 12,
        )
        assertTrue(overResult.isFailure)
        assertTrue(overResult.exceptionOrNull() is DocumentUriReader.MaxBytesExceededException)
    }

    @Test
    fun readUtf8StreamWithLimit_abortsOversizedStreamAcrossMultipleChunksWithoutReadingUnboundedInput() {
        val maxBytes = 20_000
        var totalBytesPulled = 0
        val infiniteAsciiStream = object : InputStream() {
            override fun read(): Int {
                totalBytesPulled += 1
                return 'a'.code
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val chunk = minOf(len, 4096)
                for (i in 0 until chunk) {
                    b[off + i] = 'a'.code.toByte()
                }
                totalBytesPulled += chunk
                return chunk
            }
        }

        val result = DocumentUriReader.readUtf8StreamWithLimit(
            input = infiniteAsciiStream,
            maxBytes = maxBytes,
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is DocumentUriReader.MaxBytesExceededException)
        // Aborted right after crossing the 20_000 byte limit (at most one 8192-byte chunk past ceiling)
        assertTrue("Expected bounded reads, got $totalBytesPulled bytes", totalBytesPulled <= maxBytes + 8192)
    }
}
