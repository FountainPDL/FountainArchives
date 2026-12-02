package com.fountainpdl.archives.core.storage

import com.fountainpdl.archives.core.model.FileCategory

enum class TypeFilter(val label: String, private val category: FileCategory? = null) {
    ALL("All types"),
    FOLDERS("Folders"),
    IMAGES("Images", FileCategory.IMAGE),
    VIDEOS("Videos", FileCategory.VIDEO),
    AUDIO("Audio", FileCategory.AUDIO),
    DOCUMENTS("Documents", FileCategory.DOCUMENT),
    ARCHIVES("Archives", FileCategory.ARCHIVE),
    APPS("App packages", FileCategory.APP_PACKAGE),
    OTHER("Other files", FileCategory.OTHER);

    fun matches(item: FileItem): Boolean = when (this) {
        ALL -> true
        FOLDERS -> item.isDirectory
        else -> !item.isDirectory && FileCategory.fromFileName(item.name) == category
    }

    companion object {
        /** The file categories offered on the home screen. */
        val categories = listOf(IMAGES, VIDEOS, AUDIO, DOCUMENTS, ARCHIVES, APPS)
    }
}

enum class SizeFilter(val label: String, val minimumBytes: Long) {
    ANY("Any size", 0),
    OVER_1_MB("Over 1 MB", 1L shl 20),
    OVER_10_MB("Over 10 MB", 10L shl 20),
    OVER_100_MB("Over 100 MB", 100L shl 20),
    OVER_1_GB("Over 1 GB", 1L shl 30),
}

enum class AgeFilter(val label: String, val days: Int?) {
    ANY("Any date", null),
    DAY("Past 24 hours", 1),
    WEEK("Past 7 days", 7),
    MONTH("Past 30 days", 30),
    YEAR("Past year", 365),
}

private const val MILLIS_PER_DAY = 86_400_000L

/** A file name search. [text] matches any part of the name, ignoring case. */
data class SearchQuery(
    val text: String = "",
    val type: TypeFilter = TypeFilter.ALL,
    val size: SizeFilter = SizeFilter.ANY,
    val age: AgeFilter = AgeFilter.ANY,
) {
    /** True when nothing narrows the search, so there is nothing worth running. */
    val isEmpty: Boolean
        get() = text.isBlank() && type == TypeFilter.ALL && size == SizeFilter.ANY && age == AgeFilter.ANY

    fun matches(item: FileItem, nowMillis: Long): Boolean {
        if (!type.matches(item)) return false
        if (text.isNotBlank() && !item.name.contains(text.trim(), ignoreCase = true)) return false
        // Items with an unknown size or date cannot satisfy a size or date filter.
        if (size != SizeFilter.ANY && (item.sizeBytes ?: -1) <= size.minimumBytes) return false
        val days = age.days ?: return true
        val modified = item.modifiedMillis ?: return false
        return modified >= nowMillis - days * MILLIS_PER_DAY
    }
}
