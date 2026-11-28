package com.fountainpdl.archives.core.model

/**
 * Coarse grouping by file name only. It says nothing about file contents, and an
 * [ARCHIVE] result does not mean the app can open that format.
 */
enum class FileCategory(val label: String, private val extensions: Set<String>) {
    IMAGE("Images", setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg")),
    VIDEO("Videos", setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v")),
    AUDIO("Audio", setOf("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav", "amr")),
    DOCUMENT(
        "Documents",
        setOf("pdf", "txt", "md", "rtf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "csv"),
    ),
    APP_PACKAGE("App packages", setOf("apk", "apks", "apkm", "xapk", "aab")),
    ARCHIVE("Archives", setOf("zip", "7z", "rar", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz")),
    OTHER("Other", emptySet());

    companion object {
        fun fromFileName(name: String): FileCategory {
            val dot = name.lastIndexOf('.')
            // A leading dot marks a hidden file (".zip" has no extension).
            if (dot <= 0 || dot == name.lastIndex) return OTHER
            val extension = name.substring(dot + 1).lowercase()
            return entries.firstOrNull { extension in it.extensions } ?: OTHER
        }
    }
}
