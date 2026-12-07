package com.fountainpdl.archives.core.operations

import com.fountainpdl.archives.core.archive.ByteSink
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef

/** A file being written from a stream. Exactly one of [commit] or [abort] ends it. Calls block. */
interface FileWriter : ByteSink {
    /** Finishes the file and returns where it is. */
    fun commit(): FileRef

    /** Discards the partly written file. Safe to call after a failure. */
    fun abort()
}

/** A file being read as a stream. Calls block. */
interface FileReader {
    /** Returns the number of bytes read, or -1 at the end. */
    fun read(buffer: ByteArray, offset: Int, length: Int): Int

    fun close()
}

enum class OpErrorKind { PERMISSION, NOT_FOUND, EXISTS, NO_SPACE, INVALID_NAME, UNSUPPORTED, OTHER }

/** A failed storage change, with wording that can be shown to the person. */
class FileOpException(val kind: OpErrorKind, message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Changes to storage, one entry at a time. Every create and copy must fail with
 * [OpErrorKind.EXISTS] rather than replace something, and a failed or cancelled copy must
 * remove its partial file. Replacing, merging and recursion are decided by [OperationEngine].
 */
interface FileBackend {
    suspend fun createFolder(parent: FileRef, name: String): FileRef

    suspend fun createFile(parent: FileRef, name: String): FileRef

    suspend fun rename(item: FileItem, newName: String): FileRef

    /** Removes a file, a link (never what it points to), or an empty folder. Permanent. */
    suspend fun deleteEntry(item: FileItem)

    /** Copies one file's contents. [onBytes] receives the size of each chunk written. */
    suspend fun copyFile(source: FileItem, destinationParent: FileRef, name: String, onBytes: (Long) -> Unit): FileRef

    /** Starts a new file written from a stream (used by extraction). Fails with EXISTS rather than replace. Blocking. */
    fun openWriter(parent: FileRef, name: String, modifiedMillis: Long?): FileWriter

    /** Opens a file for reading as a stream (used when building archives). Blocking. */
    fun openReader(item: FileItem): FileReader =
        throw FileOpException(OpErrorKind.UNSUPPORTED, "Reading files is not supported here")

    /**
     * Moves a file or a whole folder without copying when the storage allows it. Returns null
     * when that is not possible here, and the caller then copies and deletes instead.
     */
    suspend fun moveEntry(item: FileItem, sourceParent: FileRef?, destinationParent: FileRef, name: String): FileRef?
}

/** Rules for names typed by a person. Storage may still refuse a name these accept. */
object NameRules {
    private const val MAX_LENGTH = 255

    /** Null when [name] is acceptable, otherwise the reason. */
    fun problem(name: String): String? = when {
        name.isBlank() -> "Enter a name"
        name == "." || name == ".." -> "That name is not allowed"
        name.length > MAX_LENGTH -> "The name is too long"
        name.any { it == '/' || it == '\\' || it == '\u0000' } -> "A name cannot contain / or \\"
        name.any { it.isISOControl() } -> "The name contains a hidden control character"
        name != name.trim() -> "The name cannot start or end with a space"
        else -> null
    }
}

/** True when [candidate] is [folder] itself or lies inside it. Used to stop a folder being copied into itself. */
fun isSameOrInside(candidate: FileRef, folder: FileRef): Boolean = when {
    candidate is FileRef.Path && folder is FileRef.Path -> {
        val a = candidate.path.trimEnd('/', '\\')
        val b = folder.path.trimEnd('/', '\\')
        a == b || a.startsWith("$b/") || a.startsWith("$b\\")
    }
    candidate is FileRef.Document && folder is FileRef.Document ->
        candidate.treeUri == folder.treeUri &&
            (candidate.documentId == folder.documentId || candidate.documentId.startsWith(folder.documentId.trimEnd('/') + "/"))
    else -> false
}
