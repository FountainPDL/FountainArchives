package com.fountainpdl.archives.core.operations

import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef

enum class OperationKind(val verb: String) { COPY("Copy"), MOVE("Move"), DELETE("Delete") }

data class OperationRequest(
    val kind: OperationKind,
    val items: List<FileItem>,
    /** Folder receiving the items; null for delete. */
    val destination: FileRef? = null,
    /** Folder the items came from, when every item shares one. Allows a faster move. */
    val sourceParent: FileRef? = null,
) {
    init {
        require(items.isNotEmpty()) { "Nothing to do" }
        require((kind == OperationKind.DELETE) == (destination == null)) { "Only delete has no destination" }
    }
}

enum class ConflictChoice { SKIP, REPLACE, KEEP_BOTH, CANCEL }

/** An item that already exists at the destination. */
data class Conflict(
    val source: FileItem,
    val existing: FileItem,
    /** False when a file and a folder share the name, which can never be replaced in one step. */
    val canReplace: Boolean,
)

data class ConflictDecision(val choice: ConflictChoice, val applyToAll: Boolean = false)

fun interface ConflictResolver {
    suspend fun resolve(conflict: Conflict): ConflictDecision
}

data class Problem(val name: String, val message: String)

data class OperationProgress(
    val scanning: Boolean = true,
    val filesDone: Int = 0,
    val filesTotal: Int = 0,
    val bytesDone: Long = 0,
    val bytesTotal: Long = 0,
    val current: String? = null,
) {
    val fraction: Float?
        get() = when {
            scanning -> null
            bytesTotal > 0 -> (bytesDone.toDouble() / bytesTotal).toFloat().coerceIn(0f, 1f)
            filesTotal > 0 -> (filesDone.toDouble() / filesTotal).toFloat().coerceIn(0f, 1f)
            else -> null
        }
}

data class OperationOutcome(
    val completed: Int,
    val skipped: Int,
    val problems: List<Problem>,
    val cancelled: Boolean,
    /** Where created items ended up, so the screen can show them. */
    val created: List<FileRef> = emptyList(),
) {
    val clean: Boolean get() = problems.isEmpty() && !cancelled
}
