package com.fountainpdl.archives.core.storage

/** A reference to a file or folder. Android document URIs are never treated as paths. */
sealed interface FileRef {
    data class Path(val path: String) : FileRef

    /** A document inside a folder the user granted through Android's Storage Access Framework. */
    data class Document(val treeUri: String, val documentId: String) : FileRef
}

data class FileItem(
    val name: String,
    val ref: FileRef,
    val isDirectory: Boolean,
    /** Null when unknown, and always null for folders. */
    val sizeBytes: Long?,
    val modifiedMillis: Long?,
    val isHidden: Boolean,
    val mimeType: String? = null,
    /** A symbolic link. Recursive scans do not follow links, to avoid loops. */
    val isLink: Boolean = false,
)

data class SpaceInfo(val totalBytes: Long, val freeBytes: Long) {
    val usedBytes: Long get() = (totalBytes - freeBytes).coerceAtLeast(0)
    val usedFraction: Float
        get() = if (totalBytes <= 0) 0f else (usedBytes.toDouble() / totalBytes).toFloat().coerceIn(0f, 1f)
}

enum class LocationKind { INTERNAL, REMOVABLE, USER_FOLDER, APP_PRIVATE, HOME, FILE_SYSTEM }

data class StorageLocation(
    val id: String,
    val name: String,
    val kind: LocationKind,
    /** Null when the location exists but the app has not been allowed to browse it. */
    val root: FileRef?,
    val space: SpaceInfo? = null,
    val description: String? = null,
) {
    val canForget: Boolean get() = kind == LocationKind.USER_FOLDER
}

data class Crumb(val name: String, val ref: FileRef)

/** A well-known folder. [trail] runs from the location root to the folder itself. */
data class FolderShortcut(val name: String, val locationId: String, val trail: List<Crumb>)

/** Whether broad file access applies on this platform, and whether it is granted. */
enum class FullAccess { NOT_APPLICABLE, GRANTED, NOT_GRANTED }

data class StorageSnapshot(
    val locations: List<StorageLocation> = emptyList(),
    val shortcuts: List<FolderShortcut> = emptyList(),
    val fullAccess: FullAccess = FullAccess.NOT_APPLICABLE,
)

sealed interface ListResult {
    data class Success(
        val items: List<FileItem>,
        /** Entries that exist but whose details could not be read. */
        val unreadableCount: Int = 0,
        /** True when a document provider says it has not finished loading. */
        val mayBeIncomplete: Boolean = false,
    ) : ListResult

    data object PermissionDenied : ListResult

    data object NotFound : ListResult

    data class Failed(val message: String) : ListResult
}

/** Read-only storage access. Implementations must not block the calling thread. */
interface StorageGateway {
    suspend fun snapshot(): StorageSnapshot

    suspend fun list(folder: FileRef): ListResult
}
