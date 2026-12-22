package com.fountainpdl.archives.core.viewer

/** Document formats the app reads (and, for DOCX and ODT, edits) as text. */
enum class DocFormat(val label: String, val editable: Boolean) {
    DOCX("Word document", true),
    ODT("OpenDocument text", true),
    EPUB("Book", false),
    XLSX("Excel spreadsheet", false),
    ODS("OpenDocument spreadsheet", false),
    PPTX("PowerPoint presentation", false),
    ODP("OpenDocument presentation", false),
    ;

    companion object {
        fun fromFileName(name: String): DocFormat? = when (name.substringAfterLast('.', "").lowercase()) {
            "docx" -> DOCX
            "odt" -> ODT
            "epub" -> EPUB
            "xlsx" -> XLSX
            "ods" -> ODS
            "pptx" -> PPTX
            "odp" -> ODP
            else -> null
        }
    }
}

/**
 * Reads and writes documents as text with one paragraph per line. Writing changes only paragraphs
 * whose text was edited; pictures, tables, styles and everything else in the file are kept.
 */
interface Documents {
    /** Throws [IllegalArgumentException] with a readable message when the file is not a usable document. */
    fun read(bytes: ByteArray, format: DocFormat): String

    /** Returns the whole file again, with [text] (one paragraph per line) applied to [original]. */
    fun write(original: ByteArray, format: DocFormat, text: String): ByteArray

    companion object {
        const val LIMIT_BYTES = 32 * 1024 * 1024
    }
}
