package com.fountainpdl.archives.platform

import com.fountainpdl.archives.core.operations.FileBackend
import com.fountainpdl.archives.core.operations.FileReader
import com.fountainpdl.archives.core.operations.FileWriter
import com.fountainpdl.archives.core.operations.FileOpException
import com.fountainpdl.archives.core.operations.NameRules
import com.fountainpdl.archives.core.operations.OpErrorKind
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.DirectoryNotEmptyException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** File changes on ordinary paths (desktop, and Android with all-files access). */
open class PathFileBackend : FileBackend {
    override suspend fun createFolder(parent: FileRef, name: String): FileRef = io {
        val target = child(parent, name)
        Files.createDirectory(target)
        FileRef.Path(target.toString())
    }

    override suspend fun createFile(parent: FileRef, name: String): FileRef = io {
        val target = child(parent, name)
        Files.createFile(target)
        FileRef.Path(target.toString())
    }

    override suspend fun rename(item: FileItem, newName: String): FileRef = io {
        val source = pathOf(item.ref)
        val target = child(FileRef.Path(source.parent.toString()), newName)
        if (target != source && Files.exists(target, LinkOption.NOFOLLOW_LINKS) && !sameFileIgnoringCase(source, target)) {
            throw FileAlreadyExistsException(target.toString())
        }
        Files.move(source, target, StandardCopyOption.ATOMIC_MOVE)
        FileRef.Path(target.toString())
    }

    override suspend fun deleteEntry(item: FileItem) = io {
        // Files.delete removes a link itself, never what it points to, and refuses a non-empty folder.
        Files.delete(pathOf(item.ref))
    }

    override suspend fun copyFile(
        source: FileItem,
        destinationParent: FileRef,
        name: String,
        onBytes: (Long) -> Unit,
    ): FileRef = io {
        val from = pathOf(source.ref)
        val to = child(destinationParent, name)
        var finished = false
        try {
            Files.newInputStream(from).use { input ->
                Files.newOutputStream(to, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { output ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        onBytes(read.toLong())
                    }
                }
            }
            finished = true
            source.modifiedMillis?.let { runCatching { Files.setLastModifiedTime(to, java.nio.file.attribute.FileTime.fromMillis(it)) } }
            FileRef.Path(to.toString())
        } finally {
            if (!finished) withContext(NonCancellable) { runCatching { Files.deleteIfExists(to) } }
        }
    }

    override suspend fun moveEntry(item: FileItem, sourceParent: FileRef?, destinationParent: FileRef, name: String): FileRef? =
        io {
            val from = pathOf(item.ref)
            val to = child(destinationParent, name)
            if (Files.exists(to, LinkOption.NOFOLLOW_LINKS)) throw FileAlreadyExistsException(to.toString())
            try {
                Files.move(from, to, StandardCopyOption.ATOMIC_MOVE)
                FileRef.Path(to.toString())
            } catch (_: AtomicMoveNotSupportedException) {
                null // another volume: the caller copies and then deletes
            } catch (error: FileSystemException) {
                // A rename across volumes reports a generic failure on some systems.
                if (error.message?.contains("cross-device", ignoreCase = true) == true ||
                    error.message?.contains("Invalid cross", ignoreCase = true) == true
                ) null else throw error
            }
        }

    override fun openReader(item: FileItem): FileReader {
        val input = try {
            Files.newInputStream(pathOf(item.ref))
        } catch (error: Exception) {
            throw translate(error)
        }
        return object : FileReader {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = try {
                input.read(buffer, offset, length)
            } catch (error: IOException) {
                throw translate(error)
            }

            override fun close() = runCatching { input.close() }.let { }
        }
    }

    override fun openWriter(parent: FileRef, name: String, modifiedMillis: Long?): FileWriter {
        val target = try {
            child(parent, name)
        } catch (error: Exception) {
            throw translate(error)
        }
        val output = try {
            java.io.BufferedOutputStream(Files.newOutputStream(target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE), 128 * 1024)
        } catch (error: Exception) {
            throw translate(error)
        }
        return object : FileWriter {
            var open = true

            override fun write(buffer: ByteArray, offset: Int, length: Int) {
                try {
                    output.write(buffer, offset, length)
                } catch (error: IOException) {
                    throw translate(error)
                }
            }

            override fun commit(): FileRef {
                open = false
                try {
                    output.close()
                    modifiedMillis?.takeIf { it > 0 }?.let {
                        runCatching { Files.setLastModifiedTime(target, java.nio.file.attribute.FileTime.fromMillis(it)) }
                    }
                } catch (error: IOException) {
                    runCatching { Files.deleteIfExists(target) }
                    throw translate(error)
                }
                return FileRef.Path(target.toString())
            }

            override fun abort() {
                if (open) runCatching { output.close() }
                open = false
                runCatching { Files.deleteIfExists(target) }
            }
        }
    }

    protected fun pathOf(ref: FileRef): Path = when (ref) {
        is FileRef.Path -> Paths.get(ref.path)
        is FileRef.Document -> throw FileOpException(OpErrorKind.UNSUPPORTED, "This location cannot be changed here")
    }

    protected fun child(parent: FileRef, name: String): Path {
        NameRules.problem(name)?.let { throw FileOpException(OpErrorKind.INVALID_NAME, it) }
        return pathOf(parent).resolve(name)
    }

    private fun sameFileIgnoringCase(a: Path, b: Path) =
        a.toString().equals(b.toString(), ignoreCase = true) && Files.exists(a) && Files.isSameFile(a, b)

    protected suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (error: Exception) {
            throw translate(error)
        }
    }

    companion object {
        fun translate(error: Exception): Exception = when (error) {
            is CancellationException, is FileOpException -> error
            is FileAlreadyExistsException -> FileOpException(OpErrorKind.EXISTS, "An item with that name already exists", error)
            is NoSuchFileException -> FileOpException(OpErrorKind.NOT_FOUND, "The item no longer exists", error)
            is AccessDeniedException, is SecurityException ->
                FileOpException(OpErrorKind.PERMISSION, "Not allowed to change this location", error)
            is DirectoryNotEmptyException -> FileOpException(OpErrorKind.OTHER, "The folder is not empty", error)
            is InvalidPathException -> FileOpException(OpErrorKind.INVALID_NAME, "This name is not valid on this device", error)
            is IOException -> {
                val text = error.message.orEmpty()
                when {
                    text.contains("No space", ignoreCase = true) || text.contains("not enough space", ignoreCase = true) ->
                        FileOpException(OpErrorKind.NO_SPACE, "There is not enough free space", error)
                    text.contains("Read-only", ignoreCase = true) ->
                        FileOpException(OpErrorKind.PERMISSION, "This location is read-only", error)
                    else -> FileOpException(OpErrorKind.OTHER, text.ifBlank { "The storage reported an error" }, error)
                }
            }
            else -> error
        }
    }
}
