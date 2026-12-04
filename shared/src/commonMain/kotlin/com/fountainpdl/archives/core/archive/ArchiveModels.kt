package com.fountainpdl.archives.core.archive

import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef

enum class ArchiveFormat(val label: String, val extensions: List<String>, val readOnly: Boolean = false) {
    ZIP("ZIP", listOf("zip")),
    SEVEN_Z("7z", listOf("7z")),
    TAR_GZ("TAR.GZ", listOf("tar.gz", "tgz")),
    TAR_BZ2("TAR.BZ2", listOf("tar.bz2", "tbz2", "tbz")),
    TAR_XZ("TAR.XZ", listOf("tar.xz", "txz")),
    TAR("TAR", listOf("tar")),
    GZIP("GZIP", listOf("gz")),
    BZIP2("BZIP2", listOf("bz2")),
    XZ("XZ", listOf("xz")),
    RAR("RAR", listOf("rar"), readOnly = true),
    ;

    /** The file name without this format's extension. */
    fun stem(fileName: String): String {
        val lower = fileName.lowercase()
        val ext = extensions.firstOrNull { lower.endsWith(".$it") } ?: return fileName
        return fileName.dropLast(ext.length + 1).ifEmpty { fileName }
    }

    /** True when the whole file is one compressed stream with no folder structure. */
    val singleStream: Boolean get() = this == GZIP || this == BZIP2 || this == XZ

    companion object {
        /** Recognises a format from the file name only; the reader checks the contents. */
        fun detect(fileName: String): ArchiveFormat? {
            val lower = fileName.lowercase()
            return entries
                .flatMap { format -> format.extensions.map { it to format } }
                .sortedByDescending { it.first.length } // "tar.gz" before "gz"
                .firstOrNull { lower.endsWith(".${it.first}") && lower.length > it.first.length + 1 }
                ?.second
        }
    }
}

/** One item inside an archive. [path] uses "/" and has no leading or trailing slash. */
data class ArchiveEntry(
    val path: String,
    val isDirectory: Boolean,
    /** Uncompressed size, or null when the format does not say. */
    val size: Long?,
    val compressedSize: Long? = null,
    val modifiedMillis: Long? = null,
    val encrypted: Boolean = false,
    /** Symbolic or hard link, or a device or other special entry. These are never extracted. */
    val isLink: Boolean = false,
) {
    val name: String get() = path.substringAfterLast('/')
    val parentPath: String get() = path.substringBeforeLast('/', "")
}

/** A password held in memory only. Its text never appears in logs or in a toString. */
class Secret(private val chars: CharArray) {
    constructor(text: String) : this(text.toCharArray())

    fun copy(): CharArray = chars.copyOf()

    fun clear() = chars.fill('\u0000')

    override fun toString(): String = "Secret(••••)"
}

fun interface ByteSink {
    fun write(buffer: ByteArray, offset: Int, length: Int)
}

/** Thrown by a visitor to stop reading an archive at once, for example when a limit is hit. */
class ArchiveAbort(message: String) : RuntimeException(message)

/** Receives entries as a reader streams through an archive. All calls are blocking and happen in order. */
interface ArchiveVisitor {
    /** Returns where to write the entry's contents, or null to skip it. */
    fun begin(entry: ArchiveEntry): ByteSink?

    /** [error] is null when the whole entry was read and verified. */
    fun end(entry: ArchiveEntry, error: String?)
}

interface ArchiveHandle : AutoCloseable {
    val format: ArchiveFormat
    val entries: List<ArchiveEntry>

    /** True when at least one entry needs a password. */
    val hasEncryptedEntries: Boolean

    /**
     * Streams the files whose path is in [wanted] (all files when null) through [visitor], reading the
     * archive once from start to finish. An entry that fails is reported through [ArchiveVisitor.end]
     * and the rest continue, unless the visitor throws [ArchiveAbort].
     */
    fun process(wanted: Set<String>?, visitor: ArchiveVisitor)
}

sealed interface ArchiveOpen {
    class Opened(val handle: ArchiveHandle) : ArchiveOpen

    data object NeedsPassword : ArchiveOpen

    data object WrongPassword : ArchiveOpen

    data class Unsupported(val message: String) : ArchiveOpen

    data class Corrupt(val message: String) : ArchiveOpen

    data class Failed(val message: String) : ArchiveOpen
}

sealed interface CacheResult {
    data class Ready(val item: FileItem) : CacheResult

    data class Refused(val message: String) : CacheResult
}

/** Reads archives. Implemented per platform with pure Kotlin or Java libraries. */
interface ArchiveService {
    fun supports(format: ArchiveFormat): Boolean

    suspend fun open(ref: FileRef, name: String, password: Secret?): ArchiveOpen

    /** Extracts one entry into a private cache folder, for previews and nested archives. */
    suspend fun extractToCache(ref: FileRef, name: String, password: Secret?, entryPath: String, maxBytes: Long): CacheResult

    /** Deletes everything this service put in its cache folder. */
    fun clearCache()
}
