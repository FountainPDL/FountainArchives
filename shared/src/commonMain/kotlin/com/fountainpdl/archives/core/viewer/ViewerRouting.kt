package com.fountainpdl.archives.core.viewer

/** What a file opens in. Formats without a built-in viewer yet still open in another app. */
enum class ViewerKind { IMAGE, TEXT_OR_HEX, EMBEDDED, EXTERNAL }

object ViewerRouting {
    /** Formats that need their own viewer (planned); until it exists they go to another app. */
    private val notBuiltInYet = setOf(
        "doc", "xls", "ppt", "rtf", "mobi",
                "apk", "apks", "apkm", "xapk", "aab", "heic", "heif", "avif",
    )

    /** Played or rendered by the platform's own components (PDF pages, audio and video). */
    val embeddedExtensions = setOf(
        "pdf", "ttf", "otf",
        "mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "mp3", "m4a", "aac", "ogg", "opus", "flac", "wav", "amr",
    )

    val documentExtensions = setOf("docx", "odt", "epub", "xlsx", "ods", "pptx", "odp")

    fun kindFor(fileName: String, canShowImages: Boolean, canEmbed: Boolean = false, canReadDocuments: Boolean = false): ViewerKind {
        val dot = fileName.lastIndexOf('.')
        val extension = if (dot > 0 && dot < fileName.lastIndex) fileName.substring(dot + 1).lowercase() else ""
        return when {
            extension in embeddedExtensions -> if (canEmbed) ViewerKind.EMBEDDED else ViewerKind.EXTERNAL
            extension in documentExtensions -> if (canReadDocuments) ViewerKind.TEXT_OR_HEX else ViewerKind.EXTERNAL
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
