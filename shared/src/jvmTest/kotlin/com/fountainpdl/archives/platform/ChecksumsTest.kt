package com.fountainpdl.archives.platform

import com.fountainpdl.archives.core.operations.FileReader
import com.fountainpdl.archives.core.operations.HashAlgorithm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChecksumsTest {
    private fun reader(bytes: ByteArray, chunk: Int = 1000) = object : FileReader {
        var at = 0
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (at >= bytes.size) return -1
            val n = minOf(length, chunk, bytes.size - at)
            bytes.copyInto(buffer, offset, at, at + n)
            at += n
            return n
        }

        override fun close() {}
    }

    private fun hash(text: String, vararg algorithms: HashAlgorithm) =
        JvmChecksums.compute(reader(text.encodeToByteArray()), algorithms.toList(), { false }, {})!!

    @Test
    fun knownValuesOfAbc() {
        val h = hash("abc", HashAlgorithm.MD5, HashAlgorithm.SHA1, HashAlgorithm.SHA256, HashAlgorithm.SHA512, HashAlgorithm.CRC32)
        assertEquals("900150983cd24fb0d6963f7d28e17f72", h[HashAlgorithm.MD5])
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", h[HashAlgorithm.SHA1])
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", h[HashAlgorithm.SHA256])
        assertEquals("ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f", h[HashAlgorithm.SHA512])
        assertEquals("352441c2", h[HashAlgorithm.CRC32])
    }

    @Test
    fun emptyFile() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", hash("", HashAlgorithm.MD5)[HashAlgorithm.MD5])
        assertEquals("00000000", hash("", HashAlgorithm.CRC32)[HashAlgorithm.CRC32])
    }

    @Test
    fun readingInSmallPiecesGivesTheSameAnswer() {
        val data = ByteArray(300_000) { (it * 31).toByte() }
        val whole = JvmChecksums.compute(reader(data, 256 * 1024), listOf(HashAlgorithm.SHA256), { false }, {})
        val pieces = JvmChecksums.compute(reader(data, 7), listOf(HashAlgorithm.SHA256), { false }, {})
        assertEquals(whole, pieces)
    }

    @Test
    fun progressCountsBytesAndCancelStops() {
        var last = 0L
        JvmChecksums.compute(reader(ByteArray(5000), 1000), listOf(HashAlgorithm.CRC32), { false }, { last = it })
        assertEquals(5000L, last)
        var calls = 0
        assertNull(JvmChecksums.compute(reader(ByteArray(5000), 1000), listOf(HashAlgorithm.CRC32), { ++calls > 2 }, {}))
    }
}
