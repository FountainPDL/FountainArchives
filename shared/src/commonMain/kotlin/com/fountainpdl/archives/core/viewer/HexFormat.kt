package com.fountainpdl.archives.core.viewer

/** One row of a hex dump: 16 bytes as offset, hex pairs and printable characters. */
object HexFormat {
    const val BYTES_PER_ROW = 16
    private const val DIGITS = "0123456789ABCDEF"

    fun rowCount(length: Int) = (length + BYTES_PER_ROW - 1) / BYTES_PER_ROW

    fun offset(row: Int): String {
        val value = row.toLong() * BYTES_PER_ROW
        val sb = StringBuilder(8)
        for (shift in 28 downTo 0 step 4) sb.append(DIGITS[((value shr shift) and 0xF).toInt()])
        return sb.toString()
    }

    fun hex(bytes: ByteArray, row: Int, length: Int = bytes.size): String {
        val start = row * BYTES_PER_ROW
        val sb = StringBuilder(BYTES_PER_ROW * 3)
        for (i in 0 until BYTES_PER_ROW) {
            val at = start + i
            if (at < length) {
                val b = bytes[at].toInt() and 0xFF
                sb.append(DIGITS[b shr 4]).append(DIGITS[b and 0xF])
            } else {
                sb.append("  ")
            }
            if (i < BYTES_PER_ROW - 1) sb.append(' ')
            if (i == 7) sb.append(' ')
        }
        return sb.toString()
    }

    fun ascii(bytes: ByteArray, row: Int, length: Int = bytes.size): String {
        val start = row * BYTES_PER_ROW
        val end = minOf(start + BYTES_PER_ROW, length)
        val sb = StringBuilder(BYTES_PER_ROW)
        for (at in start until end) {
            val b = bytes[at].toInt() and 0xFF
            sb.append(if (b in 0x20..0x7E) b.toChar() else '.')
        }
        return sb.toString()
    }
}
