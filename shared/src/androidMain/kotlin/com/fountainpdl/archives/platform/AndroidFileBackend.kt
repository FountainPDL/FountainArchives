package com.fountainpdl.archives.platform

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.webkit.MimeTypeMap
import com.fountainpdl.archives.core.operations.FileOpException
import com.fountainpdl.archives.core.operations.FileReader
import com.fountainpdl.archives.core.operations.FileWriter
import com.fountainpdl.archives.core.operations.NameRules
import com.fountainpdl.archives.core.operations.OpErrorKind
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Changes on Android: ordinary paths (with all-files access) and folders granted through the
 * Storage Access Framework. Copies between the two kinds go through streams.
 */
class AndroidFileBackend(context: Context) : PathFileBackend() {
    private val resolver = context.applicationContext.contentResolver

    private fun uri(ref: FileRef.Document): Uri =
        DocumentsContract.buildDocumentUriUsingTree(Uri.parse(ref.treeUri), ref.documentId)

    private fun <T> documents(block: () -> T): T = try {
        block()
    } catch (error: SecurityException) {
        throw FileOpException(
            OpErrorKind.PERMISSION,
            "This folder was added without permission to change it. Remove it in Settings and add it again.",
            error,
        )
    } catch (error: FileNotFoundException) {
        throw FileOpException(OpErrorKind.NOT_FOUND, "The item no longer exists", error)
    } catch (error: UnsupportedOperationException) {
        throw FileOpException(OpErrorKind.UNSUPPORTED, "This storage provider does not support that change", error)
    } catch (error: IllegalArgumentException) {
        throw FileOpException(OpErrorKind.INVALID_NAME, "The storage provider refused this name", error)
    } catch (error: java.io.IOException) {
        throw translate(error)
    }

    private fun documentRef(parent: FileRef.Document, created: Uri): FileRef.Document =
        FileRef.Document(parent.treeUri, DocumentsContract.getDocumentId(created))

    private fun createDocument(parent: FileRef.Document, mime: String, name: String): FileRef {
        NameRules.problem(name)?.let { throw FileOpException(OpErrorKind.INVALID_NAME, it) }
        val created = documents { DocumentsContract.createDocument(resolver, uri(parent), mime, name) }
            ?: throw FileOpException(OpErrorKind.OTHER, "The storage provider could not create \"$name\"")
        return documentRef(parent, created)
    }

    override suspend fun createFolder(parent: FileRef, name: String): FileRef =
        if (parent is FileRef.Document) io { createDocument(parent, Document.MIME_TYPE_DIR, name) }
        else super.createFolder(parent, name)

    override suspend fun createFile(parent: FileRef, name: String): FileRef =
        if (parent is FileRef.Document) io { createDocument(parent, mimeFor(name), name) }
        else super.createFile(parent, name)

    override suspend fun rename(item: FileItem, newName: String): FileRef {
        val ref = item.ref
        if (ref !is FileRef.Document) return super.rename(item, newName)
        return io {
            NameRules.problem(newName)?.let { throw FileOpException(OpErrorKind.INVALID_NAME, it) }
            val renamed = documents { DocumentsContract.renameDocument(resolver, uri(ref), newName) }
                ?: throw FileOpException(OpErrorKind.OTHER, "The storage provider could not rename this item")
            documentRef(ref, renamed)
        }
    }

    override suspend fun deleteEntry(item: FileItem) {
        val ref = item.ref
        if (ref !is FileRef.Document) return super.deleteEntry(item)
        io {
            val ok = documents { DocumentsContract.deleteDocument(resolver, uri(ref)) }
            if (!ok) throw FileOpException(OpErrorKind.OTHER, "The storage provider could not delete this item")
        }
    }

    override suspend fun moveEntry(item: FileItem, sourceParent: FileRef?, destinationParent: FileRef, name: String): FileRef? {
        val from = item.ref
        if (from is FileRef.Path && destinationParent is FileRef.Path) return super.moveEntry(item, sourceParent, destinationParent, name)
        // Documents move without copying only inside one granted folder, and keep their name.
        if (from !is FileRef.Document || destinationParent !is FileRef.Document || sourceParent !is FileRef.Document) return null
        if (from.treeUri != destinationParent.treeUri || item.name != name) return null
        return io {
            val moved = try {
                documents { DocumentsContract.moveDocument(resolver, uri(from), uri(sourceParent), uri(destinationParent)) }
            } catch (_: FileOpException) {
                null // fall back to copy and delete
            }
            moved?.let { documentRef(destinationParent, it) }
        }
    }

    override suspend fun copyFile(
        source: FileItem,
        destinationParent: FileRef,
        name: String,
        onBytes: (Long) -> Unit,
    ): FileRef {
        val from = source.ref
        if (from is FileRef.Path && destinationParent is FileRef.Path) return super.copyFile(source, destinationParent, name, onBytes)
        return io {
            NameRules.problem(name)?.let { throw FileOpException(OpErrorKind.INVALID_NAME, it) }
            var target: FileRef? = null
            var finished = false
            try {
                openInput(from).use { input ->
                    target = when (destinationParent) {
                        is FileRef.Document -> createDocument(destinationParent, source.mimeType ?: mimeFor(name), name)
                        is FileRef.Path -> {
                            val file = child(destinationParent, name)
                            Files.newOutputStream(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).close()
                            FileRef.Path(file.toString())
                        }
                    }
                    openOutput(target!!).use { output -> pump(input, output, onBytes) }
                }
                finished = true
                target!!
            } finally {
                if (!finished) withContext(NonCancellable) {
                    target?.let { runCatching { removeQuietly(it) } }
                }
            }
        }
    }

    override fun openReader(item: FileItem): FileReader {
        if (item.ref !is FileRef.Document) return super.openReader(item)
        val input = try {
            openInput(item.ref)
        } catch (error: Exception) {
            throw if (error is FileOpException) error else translate(error)
        }
        return object : FileReader {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = try {
                input.read(buffer, offset, length)
            } catch (error: java.io.IOException) {
                throw translate(error)
            }

            override fun close() = runCatching { input.close() }.let { }
        }
    }

    override fun openWriter(parent: FileRef, name: String, modifiedMillis: Long?): FileWriter {
        if (parent !is FileRef.Document) return super.openWriter(parent, name, modifiedMillis)
        NameRules.problem(name)?.let { throw FileOpException(OpErrorKind.INVALID_NAME, it) }
        val ref = createDocument(parent, mimeFor(name), name)
        val output = try {
            java.io.BufferedOutputStream(openOutput(ref), 128 * 1024)
        } catch (error: Exception) {
            runCatching { removeQuietly(ref) }
            throw if (error is FileOpException) error else translate(error)
        }
        return object : FileWriter {
            var open = true

            override fun write(buffer: ByteArray, offset: Int, length: Int) {
                try {
                    output.write(buffer, offset, length)
                } catch (error: java.io.IOException) {
                    throw translate(error)
                }
            }

            override fun commit(): FileRef {
                open = false
                try {
                    output.close()
                } catch (error: java.io.IOException) {
                    runCatching { removeQuietly(ref) }
                    throw translate(error)
                }
                return ref
            }

            override fun abort() {
                if (open) runCatching { output.close() }
                open = false
                runCatching { removeQuietly(ref) }
            }
        }
    }

    private suspend fun pump(input: InputStream, output: OutputStream, onBytes: (Long) -> Unit) {
        val buffer = ByteArray(256 * 1024)
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            onBytes(read.toLong())
        }
        output.flush()
    }

    private fun openInput(ref: FileRef): InputStream = when (ref) {
        is FileRef.Path -> Files.newInputStream(pathOf(ref))
        is FileRef.Document -> documents {
            resolver.openInputStream(uri(ref)) ?: throw FileOpException(OpErrorKind.OTHER, "The file could not be opened")
        }
    }

    private fun openOutput(ref: FileRef): OutputStream = when (ref) {
        is FileRef.Path -> Files.newOutputStream(pathOf(ref), StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)
        is FileRef.Document -> documents {
            resolver.openOutputStream(uri(ref), "wt") ?: throw FileOpException(OpErrorKind.OTHER, "The destination could not be written")
        }
    }

    private fun removeQuietly(ref: FileRef) {
        when (ref) {
            is FileRef.Path -> File(ref.path).delete()
            is FileRef.Document -> DocumentsContract.deleteDocument(resolver, uri(ref))
        }
    }

    private fun mimeFor(name: String): String {
        val extension = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
    }
}
