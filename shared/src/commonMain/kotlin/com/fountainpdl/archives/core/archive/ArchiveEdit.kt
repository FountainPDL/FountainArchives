package com.fountainpdl.archives.core.archive

import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef

/** Changes an archive where it is. Only formats that can be rewritten safely are supported. */
interface ArchiveEditor {
    /** True when [format] at [ref] can be changed here. Archives in Android document folders cannot. */
    fun canEdit(format: ArchiveFormat, ref: FileRef): Boolean

    /** Returns null on success, otherwise text explaining what went wrong. The archive is left unchanged on failure. */
    suspend fun delete(ref: FileRef, password: Secret?, paths: Set<String>): String?

    /** Renames the file or folder at [path] (a folder keeps everything inside it). */
    suspend fun rename(ref: FileRef, password: Secret?, path: String, newName: String): String?

    /** Adds [items] (files and folders, copied in) under [folder] inside the archive. */
    suspend fun add(ref: FileRef, password: Secret?, folder: String, items: List<FileItem>): String?
}
