package com.fountainpdl.archives.core.viewer

/** Line endings a file can use. The editor always works with "\n" and restores this on save. */
enum class LineEnding(val text: String, val label: String) {
    LF("\n", "LF"),
    CRLF("\r\n", "CRLF"),
    CR("\r", "CR"),
}

class DecodedText(val text: String, val hasBom: Boolean, val lineEnding: LineEnding)

/** UTF-8 text handling. Files that are not valid UTF-8 are treated as binary and shown as hex. */
object TextCodec {
    private val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    /** True when the start of a file looks like text: no zero bytes and valid UTF-8. */
    fun looksLikeText(head: ByteArray, length: Int = head.size): Boolean {
        if (length == 0) return true
        for (i in 0 until length) if (head[i] == 0.toByte()) return false
        // The sample may end in the middle of a character; ignore up to three trailing bytes for that.
        for (cut in 0..3) {
            if (length - cut <= 0) return true
            if (isValidUtf8(head, length - cut)) return true
        }
        return false
    }

    private fun isValidUtf8(bytes: ByteArray, length: Int): Boolean = try {
        bytes.decodeToString(0, length, throwOnInvalidSequence = true)
        true
    } catch (_: CharacterCodingException) {
        false
    }

    /** Returns null when the bytes are not valid UTF-8 text. */
    fun decode(bytes: ByteArray, length: Int = bytes.size): DecodedText? {
        var start = 0
        var hasBom = false
        if (length >= 3 && bytes[0] == bom[0] && bytes[1] == bom[1] && bytes[2] == bom[2]) {
            start = 3
            hasBom = true
        }
        val raw = try {
            bytes.decodeToString(start, length, throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            return null
        }
        if (raw.indexOf('\u0000') >= 0) return null
        val ending = lineEndingOf(raw)
        val text = if (ending == LineEnding.LF) raw else raw.replace("\r\n", "\n").replace('\r', '\n')
        return DecodedText(text, hasBom, ending)
    }

    fun encode(text: String, hasBom: Boolean, ending: LineEnding): ByteArray {
        val body = if (ending == LineEnding.LF) text else text.replace("\n", ending.text)
        val bytes = body.encodeToByteArray()
        return if (hasBom) bom + bytes else bytes
    }

    /** The ending used most among the first lines; LF when there are none. */
    fun lineEndingOf(text: String): LineEnding {
        var crlf = 0
        var lf = 0
        var cr = 0
        var i = 0
        val limit = minOf(text.length, 64 * 1024)
        while (i < limit) {
            val c = text[i]
            if (c == '\r') {
                if (i + 1 < text.length && text[i + 1] == '\n') {
                    crlf++
                    i++
                } else {
                    cr++
                }
            } else if (c == '\n') {
                lf++
            }
            i++
        }
        return when {
            crlf > lf && crlf >= cr -> LineEnding.CRLF
            cr > lf && cr > crlf -> LineEnding.CR
            else -> LineEnding.LF
        }
    }
}
