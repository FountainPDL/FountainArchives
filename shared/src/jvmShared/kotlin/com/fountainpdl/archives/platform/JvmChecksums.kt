package com.fountainpdl.archives.platform

import com.fountainpdl.archives.core.operations.Checksums
import com.fountainpdl.archives.core.operations.FileReader
import com.fountainpdl.archives.core.operations.HashAlgorithm
import java.security.MessageDigest
import java.util.zip.CRC32

/** Reads the file once and feeds every chosen algorithm from the same bytes. */
object JvmChecksums : Checksums {
    override fun compute(
        reader: FileReader,
        algorithms: List<HashAlgorithm>,
        cancelled: () -> Boolean,
        onProgress: (Long) -> Unit,
    ): Map<HashAlgorithm, String>? {
        val digests = algorithms.filter { it != HashAlgorithm.CRC32 }.associateWith {
            MessageDigest.getInstance(
                when (it) {
                    HashAlgorithm.MD5 -> "MD5"
                    HashAlgorithm.SHA1 -> "SHA-1"
                    HashAlgorithm.SHA256 -> "SHA-256"
                    else -> "SHA-512"
                },
            )
        }
        val crc = if (HashAlgorithm.CRC32 in algorithms) CRC32() else null
        val buffer = ByteArray(256 * 1024)
        var total = 0L
        while (true) {
            if (cancelled()) return null
            val read = reader.read(buffer, 0, buffer.size)
            if (read < 0) break
            for (digest in digests.values) digest.update(buffer, 0, read)
            crc?.update(buffer, 0, read)
            total += read
            onProgress(total)
        }
        return algorithms.associateWith { algorithm ->
            if (algorithm == HashAlgorithm.CRC32) {
                crc!!.value.toString(16).padStart(8, '0')
            } else {
                digests.getValue(algorithm).digest().joinToString("") { "%02x".format(it) }
            }
        }
    }
}
