package com.fountainpdl.archives.platform

import com.fountainpdl.archives.core.archive.ArchiveAbort
import com.fountainpdl.archives.core.archive.ArchiveBuilder
import com.fountainpdl.archives.core.archive.ArchiveCreator
import com.fountainpdl.archives.core.archive.ArchiveEditor
import com.fountainpdl.archives.core.operations.Checksums
import com.fountainpdl.archives.core.archive.CompressionSpec
import com.fountainpdl.archives.core.archive.ArchiveEntry
import com.fountainpdl.archives.core.archive.ArchiveFormat
import com.fountainpdl.archives.core.archive.ArchiveOpen
import com.fountainpdl.archives.core.archive.ArchiveService
import com.fountainpdl.archives.core.archive.ArchiveVisitor
import com.fountainpdl.archives.core.archive.ByteSink
import com.fountainpdl.archives.core.archive.CacheResult
import com.fountainpdl.archives.core.archive.Secret
import com.fountainpdl.archives.core.operations.NameRules
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.platform.libs.Readers
import com.fountainpdl.archives.platform.libs.Writers
import com.fountainpdl.archives.platform.libs.ZipEditor
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Gives archive readers an ordinary file for a location that is not one (an Android document). */
fun interface LocalCopy {
    /** Copies [ref] into [folder] and returns the copy. */
    suspend fun copyTo(ref: FileRef, name: String, folder: File): File
}

/** Reads archives on the JVM and on Android. All readers are pure Java or Kotlin libraries. */
class JvmArchiveService(
    private val cacheDir: File,
    private val localCopy: LocalCopy? = null,
    private val blocking: CoroutineDispatcher = Dispatchers.IO,
) : ArchiveService, ArchiveCreator, ArchiveEditor, Checksums by JvmChecksums, com.fountainpdl.archives.core.viewer.Documents by JvmDocuments {
    override fun canEdit(format: ArchiveFormat, ref: FileRef) = format == ArchiveFormat.ZIP && ref is FileRef.Path

    private suspend fun edit(block: () -> String?): String? = withContext(blocking) {
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            error.message ?: "The archive could not be changed"
        }
    }

    override suspend fun delete(ref: FileRef, password: Secret?, paths: Set<String>) = edit { ZipEditor.delete(ref, password, paths) }

    override suspend fun rename(ref: FileRef, password: Secret?, path: String, newName: String) = edit { ZipEditor.rename(ref, password, path, newName) }

    override suspend fun add(ref: FileRef, password: Secret?, folder: String, items: List<FileItem>) = edit { ZipEditor.add(ref, password, folder, items) }

    override fun canCreate(format: ArchiveFormat) = format != ArchiveFormat.RAR

    override fun supportsPassword(format: ArchiveFormat) = format == ArchiveFormat.ZIP || format == ArchiveFormat.SEVEN_Z

    override fun begin(spec: CompressionSpec): ArchiveBuilder = Writers.begin(spec, File(cacheDir, "build"))

    override fun supports(format: ArchiveFormat) = true

    override suspend fun open(ref: FileRef, name: String, password: Secret?): ArchiveOpen = withContext(blocking) {
        val file = try {
            localFile(ref, name)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            return@withContext ArchiveOpen.Failed(error.message ?: "The archive could not be read")
        }
        val named = ArchiveFormat.detect(name)
            ?: return@withContext ArchiveOpen.Unsupported("This file type is not a supported archive")
        val format = reconcile(named, Readers.sniff(file))
        // The handle keeps this copy while it is open and wipes it when closed.
        val chars = password?.copy()
        val result = try {
            Readers.open(file, format, name, chars)
        } catch (error: Throwable) {
            chars?.fill('\u0000')
            throw error
        }
        if (result !is ArchiveOpen.Opened) chars?.fill('\u0000')
        result
    }

    /** A file's contents win over its name, so a mislabelled archive still opens. */
    private fun reconcile(named: ArchiveFormat, sniffed: ArchiveFormat?): ArchiveFormat = when {
        sniffed == null -> named
        sniffed == named -> named
        sniffed == ArchiveFormat.GZIP && named == ArchiveFormat.TAR_GZ -> named
        sniffed == ArchiveFormat.BZIP2 && named == ArchiveFormat.TAR_BZ2 -> named
        sniffed == ArchiveFormat.XZ && named == ArchiveFormat.TAR_XZ -> named
        else -> sniffed
    }

    private suspend fun localFile(ref: FileRef, name: String): File = when (ref) {
        is FileRef.Path -> File(ref.path)
        is FileRef.Document -> {
            val copier = localCopy ?: throw IllegalStateException("Archives in this location cannot be opened here")
            val folder = File(cacheDir, "source").also { it.mkdirs() }
            copier.copyTo(ref, name, folder)
        }
    }

    override suspend fun extractToCache(
        ref: FileRef,
        name: String,
        password: Secret?,
        entryPath: String,
        maxBytes: Long,
    ): CacheResult = withContext(blocking) {
        val opened = open(ref, name, password)
        val handle = (opened as? ArchiveOpen.Opened)?.handle
            ?: return@withContext CacheResult.Refused("The archive could not be opened")
        handle.use {
            val entry = handle.entries.firstOrNull { it.path == entryPath && !it.isDirectory && !it.isLink }
                ?: return@withContext CacheResult.Refused("That item is not a regular file")
            if ((entry.size ?: 0) > maxBytes) return@withContext CacheResult.Refused("This file is too large to open from inside an archive")
            val folder = Files.createTempDirectory(File(cacheDir, "entries").also { it.mkdirs() }.toPath(), "e").toFile()
            val leaf = entry.name.takeIf { NameRules.problem(it) == null } ?: "file"
            val target = File(folder, leaf)
            var failure: String? = null
            try {
                target.outputStream().buffered().use { out ->
                    var written = 0L
                    handle.process(setOf(entryPath), object : ArchiveVisitor {
                        override fun begin(entry: ArchiveEntry) = ByteSink { buffer, offset, length ->
                            written += length
                            if (written > maxBytes) throw ArchiveAbort("The file is larger than allowed")
                            out.write(buffer, offset, length)
                        }

                        override fun end(entry: ArchiveEntry, error: String?) {
                            failure = error
                        }
                    })
                }
            } catch (error: ArchiveAbort) {
                failure = error.message
            }
            if (failure != null) {
                folder.deleteRecursively()
                return@withContext CacheResult.Refused(failure ?: "The file could not be read")
            }
            CacheResult.Ready(
                FileItem(leaf, FileRef.Path(target.path), false, target.length(), entry.modifiedMillis ?: target.lastModified(), leaf.startsWith(".")),
            )
        }
    }

    override fun clearCache() {
        cacheDir.listFiles()?.forEach { it.deleteRecursively() }
    }
}
