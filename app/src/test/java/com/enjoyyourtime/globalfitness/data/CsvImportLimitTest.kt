package com.enjoyyourtime.globalfitness.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

class CsvImportLimitTest {
    /** A stream of [size] bytes that counts how much was read from it. */
    private class Counting(private val size: Long) : InputStream() {
        var read = 0L

        override fun read(): Int = if (read >= size) -1 else (read++ % 100).toInt()

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (read >= size) return -1
            val n = minOf(len.toLong(), size - read).toInt()
            read += n
            return n
        }
    }

    @Test
    fun aFileUpToTheLimitIsReadWhole() {
        val bytes = ByteArray(1000) { (it % 7).toByte() }
        assertArrayEquals(bytes, CsvCodec.readLimited(ByteArrayInputStream(bytes), limit = 1000))
        assertArrayEquals(ByteArray(0), CsvCodec.readLimited(ByteArrayInputStream(ByteArray(0)), limit = 1000))
    }

    @Test
    fun aFileOverTheLimitIsRefused() {
        assertNull(CsvCodec.readLimited(ByteArrayInputStream(ByteArray(1001)), limit = 1000))
    }

    @Test
    fun aHugeFileIsNeverReadWhole() {
        // A 2 GB pick: refused after reading little more than the limit.
        val huge = Counting(2L * 1024 * 1024 * 1024)
        assertNull(CsvCodec.readLimited(huge))
        assertTrue("read ${huge.read} bytes", huge.read <= CsvCodec.MAX_IMPORT_BYTES + 64 * 1024)
    }
}
