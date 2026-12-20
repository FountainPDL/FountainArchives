package com.fountainpdl.archives.core.viewer

/** What a file opens in. Formats without a built-in viewer yet still open in another app. */
enum class ViewerKind { IMAGE, TEXT_OR_HEX, EXTERNAL }

object ViewerRouting {
    /** Formats that need their own viewer (planned); until it exists they go to another app. */
    private val notBuiltInYet = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "epub", "mobi",
        "mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "mp3", "m4a", "aac", "ogg", "opus", "flac", "wav", "amr",
        "apk", "apks", "apkm", "xapk", "aab", "heic", "heif", "avif",
    )

    fun kindFor(fileName: String, canShowImages: Boolean): ViewerKind {
        val dot = fileName.lastIndexOf('.')
        val extension = if (dot > 0 && dot < fileName.lastIndex) fileName.substring(dot + 1).lowercase() else ""
        return when {
            extension in notBuiltInYet -> ViewerKind.EXTERNAL
            extension in imageExtensions -> if (canShowImages) ViewerKind.IMAGE else ViewerKind.EXTERNAL
            else -> ViewerKind.TEXT_OR_HEX
        }
    }

    /** Pictures the platform decodes for the image viewer. SVG is shown as text (it is XML). */
    val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")

    const val READ_LIMIT_BYTES = 4 * 1024 * 1024
    const val EDIT_LIMIT_BYTES = 512 * 1024
    const val HEX_LIMIT_BYTES = 1024 * 1024
}
