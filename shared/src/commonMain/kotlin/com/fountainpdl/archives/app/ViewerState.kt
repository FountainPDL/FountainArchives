package com.fountainpdl.archives.app

import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.viewer.Language
import com.fountainpdl.archives.core.viewer.LineEnding

/** Fingerprints of one file: running while [results] is null. */
data class ChecksumState(
    val item: FileItem,
    val bytesDone: Long = 0,
    val results: Map<com.fountainpdl.archives.core.operations.HashAlgorithm, String>? = null,
    val error: String? = null,
)

/** The built-in viewer that is open on top of everything else. */
sealed interface ViewerState {
    val item: FileItem

    data class Loading(override val item: FileItem) : ViewerState

    data class Failed(override val item: FileItem, val message: String) : ViewerState

    /** Text and code. [text] is what the editor shows; [saved] is what is in the file. */
    data class Text(
        override val item: FileItem,
        val parent: FileRef?,
        val language: Language,
        val text: String,
        val saved: String,
        val hasBom: Boolean,
        val lineEnding: LineEnding,
        /** Why the file cannot be edited, or null when it can. */
        val readOnlyReason: String?,
        val saving: Boolean = false,
        val error: String? = null,
        /** True while the "unsaved changes" question is showing. */
        val askDiscard: Boolean = false,
        /** Set when this is a document shown as text, one paragraph per line. */
        val document: com.fountainpdl.archives.core.viewer.DocFormat? = null,
    ) : ViewerState {
        val dirty: Boolean get() = text != saved
        val canEdit: Boolean get() = readOnlyReason == null
    }

    /** The first part of a file shown as bytes. */
    class Hex(
        override val item: FileItem,
        val bytes: ByteArray,
        val truncated: Boolean,
        /** Set when the file looked like text but could not be shown as text. */
        val why: String?,
    ) : ViewerState

    /** Pictures in the same folder, so the user can swipe between them. */
    data class Images(override val item: FileItem, val items: List<FileItem>, val index: Int) : ViewerState

    /** A PDF, song or video shown by the platform's own components. */
    data class Embedded(override val item: FileItem) : ViewerState
}
