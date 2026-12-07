package com.fountainpdl.archives.core.archive

import com.fountainpdl.archives.core.operations.FileReader

enum class CompressionLevel(val label: String) {
    STORE("Store (no compression)"),
    FAST("Fast"),
    NORMAL("Normal"),
    MAXIMUM("Maximum"),
}

/** What to build. The password stays in memory and never appears in text. */
data class CompressionSpec(
    val format: ArchiveFormat,
    /** File name of the archive, including its extension. */
    val name: String,
    val level: CompressionLevel = CompressionLevel.NORMAL,
    val password: Secret? = null,
)

/** One archive being built. All calls block. Exactly one of [finish] or [abort] ends it. */
interface ArchiveBuilder {
    fun addDirectory(path: String, modifiedMillis: Long?)

    /** Adds a file by reading exactly [size] bytes from [source]. Fails if the file is shorter. */
    fun addFile(path: String, modifiedMillis: Long?, size: Long, source: FileReader)

    /** Completes the archive and writes all of it to [out]. */
    fun finish(out: ByteSink)

    fun abort()
}

/** Creates archives. Formats it cannot write are reported by [canCreate]. */
interface ArchiveCreator {
    fun canCreate(format: ArchiveFormat): Boolean

    fun supportsPassword(format: ArchiveFormat): Boolean

    /** Single-stream formats (gz, bz2, xz) hold exactly one file and no folders. */
    fun holdsOneFileOnly(format: ArchiveFormat): Boolean = format == ArchiveFormat.GZIP || format == ArchiveFormat.BZIP2 || format == ArchiveFormat.XZ

    fun begin(spec: CompressionSpec): ArchiveBuilder
}
