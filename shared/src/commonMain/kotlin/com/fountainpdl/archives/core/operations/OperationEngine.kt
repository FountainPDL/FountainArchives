package com.fountainpdl.archives.core.operations

import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.ListResult
import com.fountainpdl.archives.core.storage.StorageGateway
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Copies, moves and deletes whole selections. It never follows links, never replaces a file
 * unless the person chose that for it, and copies to a temporary name before replacing so a
 * failure cannot destroy the original.
 */
class OperationEngine(
    private val gateway: StorageGateway,
    private val backend: FileBackend,
    private val maxProblems: Int = 200,
) {
    suspend fun run(
        request: OperationRequest,
        resolver: ConflictResolver,
        onProgress: (OperationProgress) -> Unit,
    ): OperationOutcome = Run(request, resolver, onProgress).execute()

    private class StopRequested : Exception()

    private class Totals(var entries: Int = 0, var bytes: Long = 0)

    private inner class Run(
        val request: OperationRequest,
        val resolver: ConflictResolver,
        val onProgress: (OperationProgress) -> Unit,
    ) {
        var progress = OperationProgress()
        var lastReport = TimeSource.Monotonic.markNow()
        val subtotals = HashMap<FileRef, Totals>()
        val destinationNames = HashMap<FileRef, MutableMap<String, FileItem>>()
        val problems = mutableListOf<Problem>()
        val created = mutableListOf<FileRef>()
        var completed = 0
        var skipped = 0
        var remembered: ConflictChoice? = null
        val deleting get() = request.kind == OperationKind.DELETE

        suspend fun execute(): OperationOutcome {
            var cancelled = false
            try {
                report(force = true)
                val totals = Totals()
                for (item in request.items) {
                    val t = scan(item)
                    totals.entries += t.entries
                    totals.bytes += t.bytes
                }
                progress = progress.copy(scanning = false, filesTotal = totals.entries, bytesTotal = totals.bytes)
                report(force = true)
                for (item in request.items) {
                    currentCoroutineContext().ensureActive()
                    guarded(item.name) {
                        if (deleting) delete(item) else transfer(item, request.sourceParent, request.destination!!)
                    }
                }
            } catch (_: StopRequested) {
                cancelled = true
            } catch (_: CancellationException) {
                cancelled = true
            }
            progress = progress.copy(current = null)
            onProgress(progress)
            return OperationOutcome(completed, skipped, problems.toList(), cancelled, created.toList())
        }

        // --- helpers -------------------------------------------------------------------------

        suspend fun guarded(name: String, block: suspend () -> Unit) {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (stop: StopRequested) {
                throw stop
            } catch (error: Exception) {
                addProblem(name, error.message ?: "Something went wrong")
            }
        }

        fun addProblem(name: String, message: String) {
            if (problems.size < maxProblems) problems.add(Problem(name, message))
        }

        fun advance(entries: Int, bytes: Long) {
            progress = progress.copy(filesDone = progress.filesDone + entries, bytesDone = progress.bytesDone + bytes)
            report()
        }

        fun report(force: Boolean = false) {
            if (force || lastReport.elapsedNow() >= INTERVAL) {
                lastReport = TimeSource.Monotonic.markNow()
                onProgress(progress)
            }
        }

        fun skipAdvance(item: FileItem) {
            val t = subtotals[item.ref]
            advance(t?.entries ?: if (item.isDirectory) 0 else 1, t?.bytes ?: (item.sizeBytes ?: 0))
        }

        suspend fun children(folder: FileItem): List<FileItem> = when (val result = gateway.list(folder.ref)) {
            is ListResult.Success -> {
                if (result.unreadableCount > 0) {
                    addProblem(folder.name, "${result.unreadableCount} items inside could not be read and were left alone")
                }
                result.items
            }
            ListResult.PermissionDenied -> throw FileOpException(OpErrorKind.PERMISSION, "No permission to read this folder")
            ListResult.NotFound -> throw FileOpException(OpErrorKind.NOT_FOUND, "The folder no longer exists")
            is ListResult.Failed -> throw FileOpException(OpErrorKind.OTHER, result.message)
        }

        suspend fun namesIn(parent: FileRef): MutableMap<String, FileItem> = destinationNames.getOrPut(parent) {
            val map = HashMap<String, FileItem>()
            when (val result = gateway.list(parent)) {
                is ListResult.Success -> result.items.forEach { map[it.name.lowercase()] = it }
                ListResult.PermissionDenied ->
                    throw FileOpException(OpErrorKind.PERMISSION, "No permission to read the destination folder")
                ListResult.NotFound -> throw FileOpException(OpErrorKind.NOT_FOUND, "The destination folder no longer exists")
                is ListResult.Failed -> throw FileOpException(OpErrorKind.OTHER, result.message)
            }
            map
        }

        // --- scanning ------------------------------------------------------------------------

        suspend fun scan(item: FileItem): Totals {
            currentCoroutineContext().ensureActive()
            if (item.isLink) return Totals(if (deleting) 1 else 0, 0)
            if (!item.isDirectory) return Totals(1, item.sizeBytes ?: 0)
            val total = Totals(if (deleting) 1 else 0, 0)
            val result = try {
                gateway.list(item.ref)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (result is ListResult.Success) {
                for (child in result.items) {
                    val t = scan(child)
                    total.entries += t.entries
                    total.bytes += t.bytes
                }
            }
            subtotals[item.ref] = total
            return total
        }

        // --- delete --------------------------------------------------------------------------

        suspend fun delete(item: FileItem) {
            currentCoroutineContext().ensureActive()
            progress = progress.copy(current = item.name)
            if (item.isLink || !item.isDirectory) {
                backend.deleteEntry(item)
                completed++
                advance(1, item.sizeBytes ?: 0)
                return
            }
            val before = problems.size
            for (child in children(item)) {
                guarded(child.name) { delete(child) }
            }
            if (problems.size == before) {
                backend.deleteEntry(item)
                completed++
                advance(1, 0)
            } else {
                skipped++
                addProblem(item.name, "Folder kept because something inside could not be deleted")
            }
        }

        // --- copy and move -------------------------------------------------------------------

        suspend fun transfer(item: FileItem, sourceParent: FileRef?, destParent: FileRef) {
            currentCoroutineContext().ensureActive()
            progress = progress.copy(current = item.name)
            report()
            if (item.isLink) {
                skipped++
                addProblem(item.name, "Skipped: links are not copied or moved")
                return
            }
            if (item.isDirectory && isSameOrInside(destParent, item.ref)) {
                addProblem(item.name, "A folder cannot be copied or moved into itself")
                skipAdvance(item)
                return
            }
            val names = namesIn(destParent)
            val existing = names[item.name.lowercase()]
            var targetName = item.name
            var replace: FileItem? = null

            if (existing != null) {
                when {
                    existing.ref == item.ref -> {
                        if (request.kind == OperationKind.MOVE) {
                            skipped++
                            skipAdvance(item)
                            return
                        }
                        targetName = uniqueName(item, names)
                    }
                    existing.isDirectory && item.isDirectory -> {
                        mergeFolder(item, existing)
                        return
                    }
                    else -> {
                        val canReplace = !existing.isDirectory && !item.isDirectory
                        val choice = decide(Conflict(item, existing, canReplace))
                        when (choice) {
                            ConflictChoice.SKIP -> {
                                skipped++
                                skipAdvance(item)
                                return
                            }
                            ConflictChoice.KEEP_BOTH -> targetName = uniqueName(item, names)
                            ConflictChoice.REPLACE -> replace = existing
                            ConflictChoice.CANCEL -> throw StopRequested()
                        }
                    }
                }
            }
            if (item.isDirectory) transferFolder(item, sourceParent, destParent, targetName)
            else transferFile(item, sourceParent, destParent, targetName, replace)
        }

        suspend fun decide(conflict: Conflict): ConflictChoice {
            val sticky = remembered
            if (sticky != null && (sticky != ConflictChoice.REPLACE || conflict.canReplace)) return sticky
            val decision = resolver.resolve(conflict)
            if (decision.choice == ConflictChoice.REPLACE && !conflict.canReplace) return ConflictChoice.SKIP
            if (decision.applyToAll && decision.choice != ConflictChoice.CANCEL) remembered = decision.choice
            return decision.choice
        }

        fun uniqueName(item: FileItem, names: Map<String, FileItem>): String =
            keepBothName(item.name, item.isDirectory, { names.containsKey(it.lowercase()) })
                ?: throw FileOpException(OpErrorKind.EXISTS, "No free name was found for ${item.name}")

        fun record(parent: FileRef, name: String, ref: FileRef, source: FileItem, isDirectory: Boolean) {
            destinationNames[parent]?.put(
                name.lowercase(),
                FileItem(name, ref, isDirectory, source.sizeBytes, source.modifiedMillis, name.startsWith(".")),
            )
            created.add(ref)
        }

        suspend fun transferFile(
            item: FileItem,
            sourceParent: FileRef?,
            destParent: FileRef,
            targetName: String,
            replace: FileItem?,
        ) {
            val size = item.sizeBytes ?: 0
            if (replace == null && request.kind == OperationKind.MOVE) {
                val moved = backend.moveEntry(item, sourceParent, destParent, targetName)
                if (moved != null) {
                    record(destParent, targetName, moved, item, false)
                    completed++
                    advance(1, size)
                    return
                }
            }
            if (replace != null) {
                // Copy beside the old file first; the old file is removed only after the copy is complete.
                val temporary = ".$targetName.fountain-part"
                val partRef = backend.copyFile(item, destParent, temporary, ::bytesWritten)
                val partItem = FileItem(temporary, partRef, false, item.sizeBytes, item.modifiedMillis, true)
                try {
                    backend.deleteEntry(replace)
                    val finalRef = backend.rename(partItem, targetName)
                    record(destParent, targetName, finalRef, item, false)
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    throw FileOpException(
                        OpErrorKind.OTHER,
                        "The copy is saved as \"$temporary\" in the destination, but replacing the old file failed: ${error.message}",
                        error,
                    )
                }
            } else {
                val ref = backend.copyFile(item, destParent, targetName, ::bytesWritten)
                record(destParent, targetName, ref, item, false)
            }
            if (request.kind == OperationKind.MOVE) {
                try {
                    backend.deleteEntry(item)
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    throw FileOpException(OpErrorKind.OTHER, "Copied, but the original could not be removed: ${error.message}", error)
                }
            }
            completed++
            advance(1, 0)
        }

        fun bytesWritten(count: Long) {
            progress = progress.copy(bytesDone = progress.bytesDone + count)
            report()
        }

        suspend fun transferFolder(item: FileItem, sourceParent: FileRef?, destParent: FileRef, targetName: String) {
            if (request.kind == OperationKind.MOVE) {
                val moved = backend.moveEntry(item, sourceParent, destParent, targetName)
                if (moved != null) {
                    record(destParent, targetName, moved, item, true)
                    val t = subtotals[item.ref]
                    completed += t?.entries ?: 1
                    advance(t?.entries ?: 0, t?.bytes ?: 0)
                    return
                }
            }
            val newRef = backend.createFolder(destParent, targetName)
            record(destParent, targetName, newRef, item, true)
            destinationNames[newRef] = HashMap() // freshly created, so known to be empty
            fillFolder(item, newRef)
        }

        suspend fun mergeFolder(item: FileItem, existing: FileItem) {
            fillFolder(item, existing.ref)
        }

        suspend fun fillFolder(source: FileItem, target: FileRef) {
            val before = problems.size
            val before2 = skipped
            for (child in children(source)) {
                currentCoroutineContext().ensureActive()
                guarded(child.name) { transfer(child, source.ref, target) }
            }
            if (request.kind == OperationKind.MOVE) {
                // The source folder goes only once everything in it has been moved.
                val remaining = (gateway.list(source.ref) as? ListResult.Success)?.items?.size
                if (problems.size == before && skipped == before2 && remaining == 0) {
                    backend.deleteEntry(source)
                }
            }
        }
    }

    private companion object {
        val INTERVAL = 150.milliseconds
    }
}
