package com.fountainpdl.archives.core.operations

import com.fountainpdl.archives.core.archive.ArchiveCreator
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.ListResult
import com.fountainpdl.archives.core.storage.StorageGateway
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private class StopBuilding : Exception()

/**
 * Builds an archive from a selection. Links are never followed or stored. The archive is
 * assembled first and only then written to its final name, so a failure or Cancel leaves
 * nothing half-written, and replacing an existing archive cannot destroy it on failure.
 */
class CreateEngine(
    private val gateway: StorageGateway,
    private val backend: FileBackend,
    private val creator: ArchiveCreator,
    private val blocking: CoroutineDispatcher = Dispatchers.IO,
    private val maxProblems: Int = 200,
) {
    private class Entry(val path: String, val item: FileItem)

    suspend fun create(request: OperationRequest, resolver: ConflictResolver, onProgress: (OperationProgress) -> Unit): OperationOutcome {
        val spec = request.compression!!
        val destination = request.destination!!
        val problems = mutableListOf<Problem>()
        fun problem(name: String, message: String) {
            if (problems.size < maxProblems) problems.add(Problem(name, message))
        }
        var progress = OperationProgress()
        onProgress(progress)
        try {
            NameRules.problem(spec.name)?.let { return fail(spec.name, it) }
            if (!creator.canCreate(spec.format)) return fail(spec.name, "${spec.format.label} archives cannot be created here")
            if (spec.password != null && !creator.supportsPassword(spec.format)) {
                return fail(spec.name, "${spec.format.label} archives cannot have a password")
            }

            // 1. Find everything to add.
            val entries = mutableListOf<Entry>()
            val folders = mutableListOf<Entry>()
            suspend fun walk(item: FileItem, path: String, depth: Int) {
                currentCoroutineContext().ensureActive()
                when {
                    item.isLink -> problem(item.name, "Links are not stored in archives, so this was left out")
                    item.isDirectory -> {
                        folders.add(Entry(path, item))
                        if (depth > 128) return problem(item.name, "Folders are nested too deeply, so this was left out")
                        when (val result = gateway.list(item.ref)) {
                            is ListResult.Success -> {
                                if (result.unreadableCount > 0) problem(item.name, "${result.unreadableCount} items inside could not be read and were left out")
                                for (child in result.items) walk(child, "$path/${child.name}", depth + 1)
                            }
                            ListResult.PermissionDenied -> problem(item.name, "No permission to read this folder")
                            ListResult.NotFound -> problem(item.name, "The folder no longer exists")
                            is ListResult.Failed -> problem(item.name, result.message)
                        }
                    }
                    else -> entries.add(Entry(path, item))
                }
            }
            for (item in request.items) walk(item, item.name, 0)

            if (creator.holdsOneFileOnly(spec.format) && (entries.size != 1 || folders.isNotEmpty() || request.items.size != 1)) {
                return fail(spec.name, "${spec.format.label} holds a single file. Choose one file, or use ZIP, 7z or TAR for several.")
            }

            // 2. Decide the final name.
            val existing = (gateway.list(destination) as? ListResult.Success)?.items.orEmpty()
            val clash = existing.firstOrNull { it.name.equals(spec.name, ignoreCase = true) }
            var finalName = spec.name
            var replacing: FileItem? = null
            if (clash != null) {
                val choice = resolver.resolve(Conflict(request.items.first(), clash, canReplace = !clash.isDirectory)).choice
                when {
                    choice == ConflictChoice.CANCEL -> return OperationOutcome(0, 0, problems, cancelled = true)
                    choice == ConflictChoice.SKIP || (choice == ConflictChoice.REPLACE && clash.isDirectory) ->
                        return OperationOutcome(0, 1, problems, cancelled = false)
                    choice == ConflictChoice.KEEP_BOTH -> {
                        val taken = existing.map { it.name.lowercase() }.toSet()
                        finalName = keepBothName(spec.name, false, { it.lowercase() in taken })
                            ?: return fail(spec.name, "No free name was found for the archive")
                    }
                    else -> replacing = clash
                }
            }
            // The archive being replaced must not be packed into itself.
            val files = entries.filter { it.item.ref != replacing?.ref }

            val totalBytes = files.sumOf { it.item.sizeBytes ?: 0 }
            progress = OperationProgress(scanning = false, filesTotal = files.size, bytesTotal = totalBytes)
            onProgress(progress)

            // 3. Build, then write.
            val temporaryName = if (replacing != null) ".$finalName.fountain-part" else finalName
            val created = withContext(blocking) {
                val builder = creator.begin(spec)
                var writer: FileWriter? = null
                var finished = false
                try {
                    var filesDone = 0
                    var bytesDone = 0L
                    var last = TimeSource.Monotonic.markNow()
                    val active = currentCoroutineContext()
                    for (folder in folders) builder.addDirectory(folder.path, folder.item.modifiedMillis)
                    for (entry in files) {
                        if (!active.isActive) throw StopBuilding()
                        val reader = try {
                            backend.openReader(entry.item)
                        } catch (error: FileOpException) {
                            problem(entry.item.name, error.message ?: "The file could not be read")
                            continue
                        }
                        val checked = object : FileReader {
                            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                                if (!active.isActive) throw StopBuilding()
                                val count = reader.read(buffer, offset, length)
                                if (count > 0) {
                                    bytesDone += count
                                    if (last.elapsedNow() >= 150.milliseconds) {
                                        last = TimeSource.Monotonic.markNow()
                                        onProgress(progress.copy(filesDone = filesDone, bytesDone = bytesDone, current = entry.item.name))
                                    }
                                }
                                return count
                            }

                            override fun close() = reader.close()
                        }
                        try {
                            builder.addFile(entry.path, entry.item.modifiedMillis, entry.item.sizeBytes ?: -1, checked)
                        } finally {
                            runCatching { reader.close() }
                        }
                        filesDone++
                    }
                    if (!active.isActive) throw StopBuilding()
                    writer = backend.openWriter(destination, temporaryName, null)
                    builder.finish(writer)
                    val ref = writer.commit()
                    writer = null
                    finished = true
                    progress = progress.copy(filesDone = filesDone, bytesDone = bytesDone, current = null)
                    ref
                } finally {
                    if (!finished) {
                        runCatching { writer?.abort() }
                        runCatching { builder.abort() }
                    }
                }
            }

            // 4. Swap a replaced archive in, only now that the new one is complete.
            var result: FileRef = created
            if (replacing != null) {
                backend.deleteEntry(replacing)
                result = backend.rename(FileItem(temporaryName, created, false, null, null, true), finalName)
            }
            onProgress(progress)
            return OperationOutcome(1, 0, problems, cancelled = false, created = listOf(result))
        } catch (_: StopBuilding) {
            return OperationOutcome(0, 0, problems, cancelled = true)
        } catch (error: CancellationException) {
            return OperationOutcome(0, 0, problems, cancelled = true)
        } catch (error: Exception) {
            problem(spec.name, error.message ?: "The archive could not be created")
            return OperationOutcome(0, 0, problems, cancelled = false)
        }
    }

    private fun fail(name: String, message: String) = OperationOutcome(0, 0, listOf(Problem(name, message)), cancelled = false)
}
