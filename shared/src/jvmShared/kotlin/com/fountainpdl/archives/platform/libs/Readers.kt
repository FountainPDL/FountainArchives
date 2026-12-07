package com.fountainpdl.archives.platform.libs

import com.fountainpdl.archives.core.archive.ArchiveAbort
import com.fountainpdl.archives.core.archive.ArchiveEntry
import com.fountainpdl.archives.core.archive.ArchiveFormat
import com.fountainpdl.archives.core.archive.ArchiveHandle
import com.fountainpdl.archives.core.archive.ArchiveOpen
import com.fountainpdl.archives.core.archive.ArchiveVisitor
import com.fountainpdl.archives.core.archive.ByteSink
import com.github.junrar.Archive
import com.github.junrar.rarfile.FileHeader as RarHeader
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.FileHeader as ZipHeader
import org.apache.commons.compress.PasswordRequiredException
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream

/** Readers for each format. They are plain blocking code; callers run them off the interface thread. */
internal object Readers {
    private const val XZ_MEMORY_LIMIT_KIB = 256 * 1024

    fun normalize(raw: String): String = raw.replace('\\', '/').trimEnd('/')

    fun open(file: File, format: ArchiveFormat, name: String, password: CharArray?): ArchiveOpen = try {
        when (format) {
            ArchiveFormat.ZIP -> openZip(file, password)
            ArchiveFormat.SEVEN_Z -> openSevenZ(file, password)
            ArchiveFormat.RAR -> openRar(file, password)
            ArchiveFormat.TAR, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_BZ2, ArchiveFormat.TAR_XZ -> openTar(file, format)
            ArchiveFormat.GZIP, ArchiveFormat.BZIP2, ArchiveFormat.XZ -> openSingle(file, format, name)
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: OutOfMemoryError) {
        ArchiveOpen.Failed("Not enough memory to open this archive")
    } catch (error: Exception) {
        ArchiveOpen.Corrupt(error.message ?: error.javaClass.simpleName)
    }

    /** Looks at the first bytes, so a mislabelled file is still read as what it is. */
    fun sniff(file: File): ArchiveFormat? = try {
        FileInputStream(file).use { input ->
            val head = ByteArray(8)
            val n = input.read(head)
            fun at(vararg bytes: Int) = n >= bytes.size && bytes.indices.all { (head[it].toInt() and 0xFF) == bytes[it] }
            when {
                at(0x50, 0x4B, 0x03, 0x04) || at(0x50, 0x4B, 0x05, 0x06) -> ArchiveFormat.ZIP
                at(0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C) -> ArchiveFormat.SEVEN_Z
                at(0x52, 0x61, 0x72, 0x21) -> ArchiveFormat.RAR
                at(0x1F, 0x8B) -> ArchiveFormat.GZIP
                at(0x42, 0x5A, 0x68) -> ArchiveFormat.BZIP2
                at(0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00) -> ArchiveFormat.XZ
                else -> null
            }
        }
    } catch (_: IOException) {
        null
    }

    // --- ZIP (zip4j: ZipCrypto and AES) -----------------------------------------------------

    private fun openZip(file: File, password: CharArray?): ArchiveOpen {
        val zip = if (password != null) ZipFile(file, password) else ZipFile(file)
        if (!zip.isValidZipFile) {
            zip.close()
            return ArchiveOpen.Corrupt("This is not a valid ZIP file")
        }
        val headers: List<ZipHeader> = zip.fileHeaders
        val entries = headers.map { h ->
            ArchiveEntry(
                path = normalize(h.fileName),
                isDirectory = h.isDirectory,
                size = h.uncompressedSize.takeIf { it >= 0 },
                compressedSize = h.compressedSize.takeIf { it >= 0 },
                modifiedMillis = h.lastModifiedTimeEpoch.takeIf { it > 0 },
                encrypted = h.isEncrypted,
                isLink = isZipLink(h),
            )
        }
        val firstEncrypted = headers.firstOrNull { it.isEncrypted && !it.isDirectory && it.uncompressedSize > 0 }
        if (firstEncrypted != null) {
            if (password == null) {
                zip.close()
                return ArchiveOpen.NeedsPassword
            }
            try {
                zip.getInputStream(firstEncrypted).use { it.read() }
            } catch (error: ZipException) {
                zip.close()
                if (error.type == ZipException.Type.WRONG_PASSWORD) return ArchiveOpen.WrongPassword
                return ArchiveOpen.Corrupt(error.message ?: "Could not read the first file")
            }
        }
        return ArchiveOpen.Opened(ZipHandle(zip, headers, entries, password))
    }

    private fun isZipLink(header: ZipHeader): Boolean {
        val attrs = header.externalFileAttributes ?: return false
        return attrs.size >= 4 && (attrs[3].toInt() and 0xF0) == 0xA0 // Unix mode S_IFLNK in the high bits
    }

    private class ZipHandle(
        val zip: ZipFile,
        val headers: List<ZipHeader>,
        override val entries: List<ArchiveEntry>,
        val password: CharArray?,
    ) : ArchiveHandle {
        override val format = ArchiveFormat.ZIP
        override val hasEncryptedEntries = entries.any { it.encrypted }

        override fun process(wanted: Set<String>?, visitor: ArchiveVisitor) {
            for ((index, header) in headers.withIndex()) {
                val entry = entries[index]
                if (entry.isDirectory || entry.isLink) continue
                if (wanted != null && entry.path !in wanted) continue
                deliver(entry, visitor) { sink ->
                    zip.getInputStream(header).use { pump(it, sink) }
                }
            }
        }

        override fun close() {
            zip.close()
            password?.fill('\u0000') // zip4j keeps using the array until the archive is closed
        }
    }

    // --- 7z (Commons Compress with the pure-Java XZ library) ---------------------------------

    private fun openSevenZ(file: File, password: CharArray?): ArchiveOpen {
        val sevenZ = try {
            sevenZFile(file, password)
        } catch (error: PasswordRequiredException) {
            return ArchiveOpen.NeedsPassword
        } catch (error: IOException) {
            // With a password, a failure to read the header most likely means the password is wrong.
            if (password != null && error.message?.contains("password", ignoreCase = true) != false) return ArchiveOpen.WrongPassword
            throw error
        }
        sevenZ.use { archive ->
            val entries = archive.entries.map { e ->
                val mode = if (e.hasWindowsAttributes && (e.windowsAttributes and 0x8000) != 0) e.windowsAttributes ushr 16 else 0
                ArchiveEntry(
                    path = normalize(e.name),
                    isDirectory = e.isDirectory,
                    size = if (e.isDirectory) 0 else e.size,
                    compressedSize = null,
                    modifiedMillis = if (e.hasLastModifiedDate) e.lastModifiedDate.time else null,
                    encrypted = e.contentMethods?.any { it.method == SevenZMethod.AES256SHA256 } == true,
                    isLink = e.isAntiItem || (mode and 0xF000) == 0xA000,
                )
            }
            // Contents can be encrypted while the list of names is not, and the library only learns
            // that when it starts decoding. Try the first file so the password is asked for up front.
            if (password == null) {
                try {
                    var next = archive.nextEntry
                    while (next != null) {
                        if (!next.isDirectory && next.size > 0) {
                            archive.read()
                            break
                        }
                        next = archive.nextEntry
                    }
                } catch (error: PasswordRequiredException) {
                    return ArchiveOpen.NeedsPassword
                } catch (_: IOException) {
                    // Any other problem is reported when the files are actually read.
                }
            }
            return ArchiveOpen.Opened(SevenZHandle(file, password, entries))
        }
    }

    private fun sevenZFile(file: File, password: CharArray?): SevenZFile {
        val builder = SevenZFile.builder().setFile(file)
        if (password != null) builder.setPassword(password)
        return builder.get()
    }

    private class SevenZHandle(val file: File, val password: CharArray?, override val entries: List<ArchiveEntry>) : ArchiveHandle {
        override val format = ArchiveFormat.SEVEN_Z
        override val hasEncryptedEntries = entries.any { it.encrypted }

        override fun process(wanted: Set<String>?, visitor: ArchiveVisitor) {
            val seen = HashSet<String>()
            sevenZFile(file, password).use { archive ->
                while (true) {
                    val raw = archive.getNextEntry() ?: break
                    if (raw.isDirectory || raw.isAntiItem) continue
                    val path = normalize(raw.name)
                    val entry = entries.firstOrNull { it.path == path && !it.isDirectory } ?: continue
                    if (entry.isLink) continue
                    if (wanted != null && path !in wanted) continue
                    if (!seen.add(path)) continue
                    deliver(entry, visitor) { sink ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val n = archive.read(buffer, 0, buffer.size)
                            if (n < 0) break
                            if (n > 0) sink.write(buffer, 0, n)
                        }
                    }
                }
            }
        }

        override fun close() {
            password?.fill('\u0000')
        }
    }

    // --- TAR, with gzip, bzip2 and xz wrappers ------------------------------------------------

    private fun wrap(raw: InputStream, format: ArchiveFormat): InputStream = when (format) {
        ArchiveFormat.TAR_GZ, ArchiveFormat.GZIP -> GzipCompressorInputStream(raw, true)
        ArchiveFormat.TAR_BZ2, ArchiveFormat.BZIP2 -> BZip2CompressorInputStream(raw, true)
        ArchiveFormat.TAR_XZ, ArchiveFormat.XZ -> XZCompressorInputStream(raw, true, XZ_MEMORY_LIMIT_KIB)
        else -> raw
    }

    private fun tarStream(file: File, format: ArchiveFormat): TarArchiveInputStream =
        TarArchiveInputStream(wrap(BufferedInputStream(FileInputStream(file), 128 * 1024), format))

    private fun tarEntry(raw: TarArchiveEntry) = ArchiveEntry(
        path = normalize(raw.name),
        isDirectory = raw.isDirectory,
        size = if (raw.isDirectory) 0 else raw.size,
        modifiedMillis = raw.modTime?.time,
        isLink = raw.isSymbolicLink || raw.isLink || raw.isCharacterDevice || raw.isBlockDevice || raw.isFIFO,
    )

    private fun openTar(file: File, format: ArchiveFormat): ArchiveOpen {
        val entries = ArrayList<ArchiveEntry>()
        tarStream(file, format).use { tar ->
            while (true) {
                val raw = tar.nextTarEntry ?: break
                entries.add(tarEntry(raw))
            }
        }
        return ArchiveOpen.Opened(TarHandle(file, format, entries))
    }

    private class TarHandle(val file: File, override val format: ArchiveFormat, override val entries: List<ArchiveEntry>) : ArchiveHandle {
        override val hasEncryptedEntries = false

        override fun process(wanted: Set<String>?, visitor: ArchiveVisitor) {
            val seen = HashSet<String>()
            tarStream(file, format).use { tar ->
                while (true) {
                    val raw = tar.nextTarEntry ?: break
                    val entry = tarEntry(raw)
                    if (entry.isDirectory || entry.isLink) continue
                    if (wanted != null && entry.path !in wanted) continue
                    if (!seen.add(entry.path)) continue
                    deliver(entry, visitor) { sink -> pump(tar, sink) }
                }
            }
        }

        override fun close() = Unit
    }

    // --- single compressed files (.gz, .bz2, .xz) ---------------------------------------------

    private fun openSingle(file: File, format: ArchiveFormat, name: String): ArchiveOpen {
        // Reading the first byte checks the header without decompressing everything.
        wrap(BufferedInputStream(FileInputStream(file)), format).use { it.read() }
        val inner = format.stem(name)
        return ArchiveOpen.Opened(
            SingleHandle(file, format, listOf(ArchiveEntry(inner, false, null, file.length(), file.lastModified().takeIf { it > 0 }))),
        )
    }

    private class SingleHandle(val file: File, override val format: ArchiveFormat, override val entries: List<ArchiveEntry>) : ArchiveHandle {
        override val hasEncryptedEntries = false

        override fun process(wanted: Set<String>?, visitor: ArchiveVisitor) {
            val entry = entries.first()
            if (wanted != null && entry.path !in wanted) return
            deliver(entry, visitor) { sink ->
                wrap(BufferedInputStream(FileInputStream(file), 128 * 1024), format).use { pump(it, sink) }
            }
        }

        override fun close() = Unit
    }

    // --- RAR (junrar: extraction only, RAR 4 and older) ---------------------------------------

    private fun openRar(file: File, password: CharArray?): ArchiveOpen {
        val archive = try {
            if (password != null) Archive(file, String(password)) else Archive(file)
        } catch (error: Exception) {
            val text = (error.javaClass.simpleName + " " + error.message).lowercase()
            return when {
                "v5" in text -> ArchiveOpen.Unsupported("This is a RAR 5 archive. Only older RAR files (RAR 4 and earlier) can be opened for now.")
                "password" in text || "encrypt" in text -> if (password == null) ArchiveOpen.NeedsPassword else ArchiveOpen.WrongPassword
                else -> ArchiveOpen.Corrupt(error.message ?: "Not a readable RAR file")
            }
        }
        val headers: List<RarHeader> = archive.fileHeaders
        if (headers.any { it.isEncrypted } && password == null) {
            archive.close()
            return ArchiveOpen.NeedsPassword
        }
        val entries = headers.map { h ->
            ArchiveEntry(
                path = normalize(h.fileName),
                isDirectory = h.isDirectory,
                size = h.fullUnpackSize,
                compressedSize = h.fullPackSize,
                modifiedMillis = h.mTime?.time,
                encrypted = h.isEncrypted,
            )
        }
        return ArchiveOpen.Opened(RarHandle(archive, headers, entries))
    }

    private class RarHandle(val archive: Archive, val headers: List<RarHeader>, override val entries: List<ArchiveEntry>) : ArchiveHandle {
        override val format = ArchiveFormat.RAR
        override val hasEncryptedEntries = entries.any { it.encrypted }

        override fun process(wanted: Set<String>?, visitor: ArchiveVisitor) {
            for ((index, header) in headers.withIndex()) {
                val entry = entries[index]
                if (entry.isDirectory) continue
                if (wanted != null && entry.path !in wanted) continue
                deliver(entry, visitor) { sink ->
                    archive.extractFile(header, object : java.io.OutputStream() {
                        override fun write(b: Int) = sink.write(byteArrayOf(b.toByte()), 0, 1)

                        override fun write(b: ByteArray, off: Int, len: Int) = sink.write(b, off, len)
                    })
                }
            }
        }

        override fun close() = archive.close()
    }

    // --- shared -------------------------------------------------------------------------------

    private fun pump(input: InputStream, sink: ByteSink) {
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (n > 0) sink.write(buffer, 0, n)
        }
    }

    /** Runs one entry through [visitor], turning failures into a message instead of ending the whole archive. */
    private fun deliver(entry: ArchiveEntry, visitor: ArchiveVisitor, read: (ByteSink) -> Unit) {
        try {
            val sink = visitor.begin(entry) ?: return
            read(sink)
            visitor.end(entry, null)
        } catch (error: ArchiveAbort) {
            runCatching { visitor.end(entry, "Stopped") }
            throw error
        } catch (error: CancellationException) {
            runCatching { visitor.end(entry, "Cancelled") }
            throw error
        } catch (error: Exception) {
            visitor.end(entry, describe(error))
        }
    }

    private fun describe(error: Exception): String = when {
        error is ZipException && error.type == ZipException.Type.WRONG_PASSWORD -> "Wrong password"
        error is PasswordRequiredException -> "A password is needed"
        else -> error.message ?: error.javaClass.simpleName
    }
}
