package com.fountainpdl.archives.platform.libs

import com.fountainpdl.archives.core.archive.ArchiveBuilder
import com.fountainpdl.archives.core.archive.ArchiveFormat
import com.fountainpdl.archives.core.archive.ByteSink
import com.fountainpdl.archives.core.archive.CompressionLevel
import com.fountainpdl.archives.core.archive.CompressionSpec
import com.fountainpdl.archives.core.operations.FileReader
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.Date
import java.util.zip.GZIPOutputStream
import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZMethodConfiguration
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import net.lingala.zip4j.model.enums.CompressionLevel as ZipLevel

/**
 * Builds archives into a private temporary file, then copies that file to the real
 * destination in [ArchiveBuilder.finish]. Levels are capped so that compressing cannot
 * run a phone out of memory (the 7z and xz encoders need much more than they write).
 */
internal object Writers {
    fun begin(spec: CompressionSpec, workDir: File): ArchiveBuilder {
        workDir.mkdirs()
        val temp = File.createTempFile("build", ".tmp", workDir)
        return try {
            when (spec.format) {
                ArchiveFormat.ZIP -> ZipBuilder(temp, spec)
                ArchiveFormat.SEVEN_Z -> SevenZBuilder(temp, spec)
                ArchiveFormat.TAR -> TarBuilder(temp, workDir) { it }
                ArchiveFormat.TAR_GZ -> TarBuilder(temp, workDir) { gzip(it, spec.level) }
                ArchiveFormat.TAR_BZ2 -> TarBuilder(temp, workDir) { BZip2CompressorOutputStream(it, bzipBlock(spec.level)) }
                ArchiveFormat.TAR_XZ -> TarBuilder(temp, workDir) { XZOutputStream(it, LZMA2Options(xzPreset(spec.level))) }
                ArchiveFormat.GZIP -> StreamBuilder(temp) { gzip(it, spec.level) }
                ArchiveFormat.BZIP2 -> StreamBuilder(temp) { BZip2CompressorOutputStream(it, bzipBlock(spec.level)) }
                ArchiveFormat.XZ -> StreamBuilder(temp) { XZOutputStream(it, LZMA2Options(xzPreset(spec.level))) }
                ArchiveFormat.RAR -> throw IllegalArgumentException("RAR archives cannot be created")
            }
        } catch (error: Throwable) {
            temp.delete()
            throw error
        }
    }

    private fun gzip(out: OutputStream, level: CompressionLevel): OutputStream {
        val deflate = when (level) {
            CompressionLevel.STORE -> 0
            CompressionLevel.FAST -> 1
            CompressionLevel.NORMAL -> 6
            CompressionLevel.MAXIMUM -> 9
        }
        return object : GZIPOutputStream(out, 64 * 1024) {
            init {
                def.setLevel(deflate)
            }
        }
    }

    private fun bzipBlock(level: CompressionLevel) = when (level) {
        CompressionLevel.STORE, CompressionLevel.FAST -> 1
        CompressionLevel.NORMAL -> 6
        CompressionLevel.MAXIMUM -> 9
    }

    internal fun xzPreset(level: CompressionLevel) = when (level) {
        CompressionLevel.STORE, CompressionLevel.FAST -> 1
        CompressionLevel.NORMAL -> 4
        CompressionLevel.MAXIMUM -> 6
    }

    /** Copies exactly [size] bytes (or to the end when [size] is negative). */
    private fun pump(source: FileReader, size: Long, name: String, write: (ByteArray, Int, Int) -> Unit) {
        val buffer = ByteArray(128 * 1024)
        var left = size
        while (left != 0L) {
            val want = if (left < 0) buffer.size else minOf(buffer.size.toLong(), left).toInt()
            val read = source.read(buffer, 0, want)
            if (read < 0) {
                if (left > 0) throw IOException("$name changed while it was being added")
                break
            }
            write(buffer, 0, read)
            if (left > 0) left -= read
        }
    }

    private fun send(temp: File, out: ByteSink) {
        FileInputStream(temp).use { input ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
            }
        }
    }

    private class ZipBuilder(val temp: File, val spec: CompressionSpec) : ArchiveBuilder {
        val password = spec.password?.copy()
        val stream = ZipOutputStream(BufferedOutputStream(FileOutputStream(temp), 128 * 1024), password)

        fun parameters(path: String, modified: Long?, directory: Boolean): ZipParameters = ZipParameters().apply {
            fileNameInZip = if (directory) "$path/" else path
            if (modified != null && modified > 0) lastModifiedFileTime = modified
            if (directory || spec.level == CompressionLevel.STORE) {
                compressionMethod = CompressionMethod.STORE
            } else {
                compressionMethod = CompressionMethod.DEFLATE
                compressionLevel = when (spec.level) {
                    CompressionLevel.FAST -> ZipLevel.FASTEST
                    CompressionLevel.MAXIMUM -> ZipLevel.MAXIMUM
                    else -> ZipLevel.NORMAL
                }
            }
            if (password != null && !directory) {
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
        }

        override fun addDirectory(path: String, modifiedMillis: Long?) {
            stream.putNextEntry(parameters(path, modifiedMillis, true))
            stream.closeEntry()
        }

        override fun addFile(path: String, modifiedMillis: Long?, size: Long, source: FileReader) {
            val params = parameters(path, modifiedMillis, false)
            if (size >= 0) params.entrySize = size
            stream.putNextEntry(params)
            pump(source, size, path) { b, o, l -> stream.write(b, o, l) }
            stream.closeEntry()
        }

        override fun finish(out: ByteSink) {
            try {
                stream.close()
                send(temp, out)
            } finally {
                password?.fill('\u0000')
                temp.delete()
            }
        }

        override fun abort() {
            runCatching { stream.close() }
            password?.fill('\u0000')
            temp.delete()
        }
    }

    private class SevenZBuilder(val temp: File, val spec: CompressionSpec) : ArchiveBuilder {
        val password = spec.password?.copy()
        val file: SevenZOutputFile = if (password != null) SevenZOutputFile(temp, password) else SevenZOutputFile(temp)

        init {
            val method = if (spec.level == CompressionLevel.STORE) {
                SevenZMethodConfiguration(SevenZMethod.COPY)
            } else {
                SevenZMethodConfiguration(SevenZMethod.LZMA2, LZMA2Options(xzPreset(spec.level)))
            }
            file.setContentMethods(listOf(method))
        }

        fun entry(path: String, modified: Long?, directory: Boolean) = SevenZArchiveEntry().apply {
            name = path
            isDirectory = directory
            if (modified != null && modified > 0) {
                hasLastModifiedDate = true
                lastModifiedDate = Date(modified)
            }
        }

        override fun addDirectory(path: String, modifiedMillis: Long?) {
            file.putArchiveEntry(entry(path, modifiedMillis, true))
            file.closeArchiveEntry()
        }

        override fun addFile(path: String, modifiedMillis: Long?, size: Long, source: FileReader) {
            val item = entry(path, modifiedMillis, false)
            if (size >= 0) item.size = size
            file.putArchiveEntry(item)
            pump(source, size, path) { b, o, l -> file.write(b, o, l) }
            file.closeArchiveEntry()
        }

        override fun finish(out: ByteSink) {
            try {
                file.finish()
                file.close()
                send(temp, out)
            } finally {
                password?.fill('\u0000')
                temp.delete()
            }
        }

        override fun abort() {
            runCatching { file.close() }
            password?.fill('\u0000')
            temp.delete()
        }
    }

    private class TarBuilder(val temp: File, val workDir: File, wrap: (OutputStream) -> OutputStream) : ArchiveBuilder {
        val tar = TarArchiveOutputStream(wrap(BufferedOutputStream(FileOutputStream(temp), 128 * 1024))).apply {
            setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
        }

        override fun addDirectory(path: String, modifiedMillis: Long?) {
            val entry = TarArchiveEntry("$path/")
            if (modifiedMillis != null && modifiedMillis > 0) entry.modTime = Date(modifiedMillis)
            tar.putArchiveEntry(entry)
            tar.closeArchiveEntry()
        }

        override fun addFile(path: String, modifiedMillis: Long?, size: Long, source: FileReader) {
            var length = size
            var spool: File? = null
            var reader = source
            try {
                if (length < 0) {
                    // Tar headers need the size first, so an unknown size is measured by copying.
                    spool = File.createTempFile("spool", ".tmp", workDir)
                    FileOutputStream(spool).use { out -> pump(source, -1, path) { b, o, l -> out.write(b, o, l) } }
                    length = spool.length()
                    val input = FileInputStream(spool)
                    reader = object : FileReader {
                        override fun read(buffer: ByteArray, offset: Int, length: Int) = input.read(buffer, offset, length)
                        override fun close() = input.close()
                    }
                }
                val entry = TarArchiveEntry(path)
                entry.size = length
                if (modifiedMillis != null && modifiedMillis > 0) entry.modTime = Date(modifiedMillis)
                tar.putArchiveEntry(entry)
                pump(reader, length, path) { b, o, l -> tar.write(b, o, l) }
                tar.closeArchiveEntry()
            } finally {
                if (reader !== source) runCatching { reader.close() }
                spool?.delete()
            }
        }

        override fun finish(out: ByteSink) {
            try {
                tar.finish()
                tar.close()
                send(temp, out)
            } finally {
                temp.delete()
            }
        }

        override fun abort() {
            runCatching { tar.close() }
            temp.delete()
        }
    }

    /** gz, bz2 and xz: one compressed file, no folders. */
    private class StreamBuilder(val temp: File, wrap: (OutputStream) -> OutputStream) : ArchiveBuilder {
        val stream = wrap(BufferedOutputStream(FileOutputStream(temp), 128 * 1024))
        var added = false

        override fun addDirectory(path: String, modifiedMillis: Long?) = throw IOException("This format cannot hold folders")

        override fun addFile(path: String, modifiedMillis: Long?, size: Long, source: FileReader) {
            if (added) throw IOException("This format holds one file only")
            added = true
            pump(source, size, path) { b, o, l -> stream.write(b, o, l) }
        }

        override fun finish(out: ByteSink) {
            try {
                stream.close()
                send(temp, out)
            } finally {
                temp.delete()
            }
        }

        override fun abort() {
            runCatching { stream.close() }
            temp.delete()
        }
    }
}
