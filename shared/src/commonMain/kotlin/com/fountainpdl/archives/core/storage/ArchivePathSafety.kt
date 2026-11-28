package com.fountainpdl.archives.core.storage

sealed interface EntryPathResult {
    /** [segments] are safe to resolve one by one beneath an extraction root. */
    data class Safe(val segments: List<String>) : EntryPathResult {
        val relativePath: String get() = segments.joinToString("/")
    }

    data class Rejected(val reason: RejectionReason) : EntryPathResult
}

enum class RejectionReason {
    EMPTY,
    ABSOLUTE_PATH,
    PARENT_TRAVERSAL,
    CONTROL_CHARACTER,
    AMBIGUOUS_SEGMENT,
    DRIVE_OR_STREAM_SEPARATOR,
}

/**
 * First line of defence against "zip slip": validates an entry name taken from an
 * untrusted archive. Suspicious names are rejected rather than silently rewritten.
 *
 * This checks the name only. An extractor must also refuse to write through
 * symbolic links and confirm the final destination is still inside the root.
 */
object ArchivePathSafety {
    fun check(entryName: String): EntryPathResult {
        if (entryName.isEmpty()) return reject(RejectionReason.EMPTY)
        if (entryName.any { it.code < 0x20 || it.code == 0x7F }) return reject(RejectionReason.CONTROL_CHARACTER)

        val normalized = entryName.replace('\\', '/')
        if (normalized.startsWith('/')) return reject(RejectionReason.ABSOLUTE_PATH)

        val segments = mutableListOf<String>()
        for (segment in normalized.split('/')) {
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> return reject(RejectionReason.PARENT_TRAVERSAL)
                // Windows strips trailing dots and spaces, which can turn ".. " into "..".
                segment.all { it == '.' || it == ' ' } -> return reject(RejectionReason.AMBIGUOUS_SEGMENT)
                // Drive letters ("C:") and NTFS alternate data streams. Rejected on every
                // platform so that extraction behaves the same everywhere.
                ':' in segment -> return reject(RejectionReason.DRIVE_OR_STREAM_SEPARATOR)
                else -> segments.add(segment)
            }
        }
        return if (segments.isEmpty()) reject(RejectionReason.EMPTY) else EntryPathResult.Safe(segments)
    }

    private fun reject(reason: RejectionReason) = EntryPathResult.Rejected(reason)
}
