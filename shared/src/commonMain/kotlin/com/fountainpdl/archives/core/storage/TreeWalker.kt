package com.fountainpdl.archives.core.storage

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** A folder to scan. [trail] runs from its location root to the folder itself. */
data class ScanRoot(val locationId: String, val trail: List<Crumb>)

/** A found item. [parentTrail] ends with the folder that contains it. */
data class ScanHit(val item: FileItem, val locationId: String, val parentTrail: List<Crumb>)

data class ScanProgress(
    val hits: List<ScanHit> = emptyList(),
    val foldersScanned: Int = 0,
    /** Folders that were refused, failed, or were only partly listed. */
    val unreadableFolders: Int = 0,
    val running: Boolean = true,
    /** True when a safety limit stopped the scan early. */
    val truncated: Boolean = false,
)

data class FolderStats(
    val bytes: Long = 0,
    val files: Int = 0,
    val folders: Int = 0,
    val unreadableFolders: Int = 0,
    val unknownSizes: Int = 0,
    val running: Boolean = true,
    val truncated: Boolean = false,
) {
    /** False when the totals can only be a lower bound. */
    val isExact: Boolean get() = !running && !truncated && unreadableFolders == 0 && unknownSizes == 0
}

/** Cancellable breadth-first traversal over any [StorageGateway]. */
class TreeWalker(
    private val gateway: StorageGateway,
    private val maxFolders: Int = 50_000,
    private val maxDepth: Int = 40,
    private val maxHits: Int = 3_000,
) {
    suspend fun find(
        roots: List<ScanRoot>,
        includeHidden: Boolean,
        matches: (FileItem) -> Boolean,
        onProgress: (ScanProgress) -> Unit,
    ) {
        val hits = mutableListOf<ScanHit>()
        var lastReport = TimeSource.Monotonic.markNow()
        val outcome = walk(
            roots = roots,
            includeHidden = includeHidden,
            onItem = { item, locationId, parentTrail ->
                if (matches(item)) hits.add(ScanHit(item, locationId, parentTrail))
                hits.size < maxHits
            },
            onFolderDone = { scanned, unreadable ->
                // Reporting every folder would redraw the screen far too often.
                if (lastReport.elapsedNow() >= REPORT_INTERVAL) {
                    lastReport = TimeSource.Monotonic.markNow()
                    onProgress(ScanProgress(hits.toList(), scanned, unreadable))
                }
            },
        )
        onProgress(ScanProgress(hits.toList(), outcome.scanned, outcome.unreadable, false, outcome.truncated))
    }

    /** Totals everything beneath [folder], including hidden items. Links are not followed. */
    suspend fun measure(folder: ScanRoot, onProgress: (FolderStats) -> Unit) {
        var stats = FolderStats()
        var lastReport = TimeSource.Monotonic.markNow()
        val outcome = walk(
            roots = listOf(folder),
            includeHidden = true,
            onItem = { item, _, _ ->
                stats = if (item.isDirectory) {
                    stats.copy(folders = stats.folders + 1)
                } else {
                    stats.copy(
                        files = stats.files + 1,
                        bytes = stats.bytes + (item.sizeBytes ?: 0),
                        unknownSizes = stats.unknownSizes + if (item.sizeBytes == null && !item.isLink) 1 else 0,
                    )
                }
                true
            },
            onFolderDone = { _, unreadable ->
                if (lastReport.elapsedNow() >= REPORT_INTERVAL) {
                    lastReport = TimeSource.Monotonic.markNow()
                    onProgress(stats.copy(unreadableFolders = unreadable))
                }
            },
        )
        onProgress(
            stats.copy(unreadableFolders = outcome.unreadable, running = false, truncated = outcome.truncated),
        )
    }

    private data class Outcome(val scanned: Int, val unreadable: Int, val truncated: Boolean)

    private suspend fun walk(
        roots: List<ScanRoot>,
        includeHidden: Boolean,
        onItem: (FileItem, String, List<Crumb>) -> Boolean,
        onFolderDone: (scanned: Int, unreadable: Int) -> Unit,
    ): Outcome {
        val queue = ArrayDeque(roots)
        // Some document providers can report cycles.
        val visited = roots.mapTo(mutableSetOf()) { it.trail.last().ref }
        var scanned = 0
        var unreadable = 0
        var truncated = false
        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            if (scanned >= maxFolders) return Outcome(scanned, unreadable, true)
            val folder = queue.removeFirst()
            val result = try {
                gateway.list(folder.trail.last().ref)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ListResult.Failed(error.message ?: "Unreadable")
            }
            scanned++
            if (result !is ListResult.Success) {
                unreadable++
            } else {
                if (result.mayBeIncomplete || result.unreadableCount > 0) unreadable++
                for (item in result.items) {
                    if (item.isHidden && !includeHidden) continue
                    if (!onItem(item, folder.locationId, folder.trail)) return Outcome(scanned, unreadable, true)
                    if (item.isDirectory && !item.isLink && visited.add(item.ref)) {
                        if (folder.trail.size >= maxDepth) {
                            truncated = true
                        } else {
                            queue.add(ScanRoot(folder.locationId, folder.trail + Crumb(item.name, item.ref)))
                        }
                    }
                }
            }
            onFolderDone(scanned, unreadable)
        }
        return Outcome(scanned, unreadable, truncated)
    }

    private companion object {
        val REPORT_INTERVAL = 300.milliseconds
    }
}
