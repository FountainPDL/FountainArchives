package com.fountainpdl.archives.core.archive

import com.fountainpdl.archives.core.operations.NameRules

/** Turns an entry's stored path into safe relative segments, or says why it cannot be used. */
object ExtractionPaths {
    sealed interface Result {
        data class Safe(val segments: List<String>) : Result

        data class Rejected(val reason: String) : Result
    }

    const val MAX_DEPTH = 128

    fun sanitize(raw: String): Result {
        if (raw.isEmpty()) return Result.Rejected("empty name")
        if (raw.any { it == '\u0000' }) return Result.Rejected("name contains a null character")
        val unified = raw.replace('\\', '/')
        if (unified.startsWith("/")) return Result.Rejected("absolute path")
        if (unified.length >= 2 && unified[1] == ':' && unified[0].isLetter()) return Result.Rejected("drive path")
        val segments = ArrayList<String>()
        for (part in unified.split('/')) {
            when {
                part.isEmpty() || part == "." -> Unit
                part == ".." -> return Result.Rejected("path climbs out of the destination (..)")
                else -> {
                    NameRules.problem(part)?.let { return Result.Rejected("unusable name \"$part\": $it") }
                    segments.add(part)
                }
            }
        }
        if (segments.isEmpty()) return Result.Rejected("empty name")
        if (segments.size > MAX_DEPTH) return Result.Rejected("folders nested too deeply")
        return Result.Safe(segments)
    }
}

/** Limits that stop archive bombs. Checked against the bytes really produced, not the sizes the archive claims. */
data class ExtractionLimits(
    val maxEntries: Int = 500_000,
    val maxTotalBytes: Long = 64L * 1024 * 1024 * 1024,
    /** Expansion beyond this multiple (once past [ratioFloorBytes]) stops extraction unless the person allowed it. */
    val maxRatio: Long = 300,
    val ratioFloorBytes: Long = 1L * 1024 * 1024 * 1024,
) {
    /** Describes why [declaredBytes] from an archive of [archiveBytes] looks like a bomb, or null if it does not. */
    fun ratioProblem(declaredBytes: Long, archiveBytes: Long): String? {
        if (declaredBytes <= ratioFloorBytes) return null
        val ratio = declaredBytes / maxOf(1L, archiveBytes)
        return if (ratio > maxRatio) "It expands to ${ratio}x its size, which is unusual and can be a decompression bomb" else null
    }
}
