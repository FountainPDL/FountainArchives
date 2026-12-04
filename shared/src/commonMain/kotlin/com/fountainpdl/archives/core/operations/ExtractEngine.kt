package com.fountainpdl.archives.core.operations

import com.fountainpdl.archives.core.archive.ArchiveAbort
import com.fountainpdl.archives.core.archive.ArchiveEntry
import com.fountainpdl.archives.core.archive.ArchiveHandle
import com.fountainpdl.archives.core.archive.ArchiveOpen
import com.fountainpdl.archives.core.archive.ArchiveService
import com.fountainpdl.archives.core.archive.ArchiveVisitor
import com.fountainpdl.archives.core.archive.ByteSink
import com.fountainpdl.archives.core.archive.ExtractionPaths
import com.fountainpdl.archives.core.storage.FileItem
import com.fountainpdl.archives.core.storage.FileRef
import com.fountainpdl.archives.core.storage.ListResult
import com.fountainpdl.archives.core.storage.StorageGateway
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private class StopRequested : Exception()

/**
 * Extracts archives and checks their integrity. Nothing from an archive is ever run. Entry paths are
 * sanitised (no absolute paths, no "..", no links), existing files are replaced only when the person
 * said so, and limits are enforced on the bytes actually produced.
 */
class ExtractEngine(
    private val gateway: StorageGateway,
    private val backend: FileBackend,
    private val archives: ArchiveService,
    /** Archive readers block, so they run on this dispatcher. */
    private val blocking: CoroutineDispatcher = Dispatchers.Default,
    private val maxProblems: Int = 200,
) {
    private class Target(val parent: FileRef, val finalName: String, val writeName: String, val replace: FileItem?)

    private class Committed(val target: Target, val ref: FileRef)

    suspend fun extract(request: OperationRequest, resolver: ConflictResolver, onProgress: (OperationProgress) -> Unit): OperationOutcome =
        Extraction(request, resolver, onProgress).execute()

    suspend fun test(request: OperationRequest, onProgress: (OperationProgress) -> Unit): OperationOutcome =
        Testing(request, onProgress).execute()

    private suspend fun open(spec: ExtractionSpec): ArchiveHandle {
        val opened = archives.open(spec.archive.ref, spec.archive.name, spec.password)
        return when (opened) {
            is ArchiveOpen.Opened -> opened.handle
            ArchiveOpen.NeedsPassword -> throw FileOpException(OpErrorKind.PERMISSION, "A password is needed to open this archive")
            ArchiveOpen.WrongPassword -> throw FileOpException(OpErrorKind.PERMISSION, "The password is wrong")
            is ArchiveOpen.Unsupported -> throw FileOpException(OpErrorKind.UNSUPPORTED, opened.message)
            is ArchiveOpen.Corrupt -> throw FileOpException(OpErrorKind.OTHER, "The archive is damaged: ${opened.message}")
            is ArchiveOpen.Failed -> throw FileOpException(OpErrorKind.OTHER, opened.message)
        }
    }

    // --- integrity test ----------------------------------------------------------------------

    private inner class Testing(val request: OperationRequest, val onProgress: (OperationProgress) -> Unit) {
        val spec = request.extraction!!
        val problems = mutableListOf<Problem>()
        var verified = 0
        var progress = OperationProgress()
        var last = TimeSource.Monotonic.markNow()

        suspend fun execute(): OperationOutcome {
            var cancelled = false
            var handle: ArchiveHandle? = null
            try {
                onProgress(progress)
                handle = open(spec)
                val files = handle.entries.filter { !it.isDirectory && !it.isLink }
                val total = files.sumOf { it.size ?: 0 }
                progress = progress.copy(scanning = false, filesTotal = files.size, bytesTotal = total)
                onProgress(progress)
                val job = currentCoroutineContext()[Job]
                val limits = spec.limits
                var written = 0L
                withContext(blocking) {
                    handle.process(null, object : ArchiveVisitor {
                        var entryBytes = 0L

                        override fun begin(entry: ArchiveEntry): ByteSink {
                            job?.ensureActive()
                            entryBytes = 0
                            progress = progress.copy(current = entry.path)
                            return ByteSink { _, _, length ->
                                job?.ensureActive()
                                entryBytes += length
                                written += length
                                if (written > limits.maxTotalBytes) throw ArchiveAbort("Stopped: the archive holds more data than the safety limit allows")
                                progress = progress.copy(bytesDone = progress.bytesDone + length)
                                if (last.elapsedNow() >= INTERVAL) {
                                    last = TimeSource.Monotonic.markNow()
                                    onProgress(progress)
                                }
                            }
                        }

                        override fun end(entry: ArchiveEntry, error: String?) {
                            if (error == null) verified++ else if (problems.size < maxProblems) problems.add(Problem(entry.path, error))
                            progress = progress.copy(filesDone = progress.filesDone + 1)
                        }
                    })
                }
            } catch (_: CancellationException) {
                cancelled = true
            } catch (error: ArchiveAbort) {
                problems.add(Problem(spec.archive.name, error.message ?: "Stopped"))
            } catch (error: FileOpException) {
                problems.add(Problem(spec.archive.name, error.message ?: "Could not open the archive"))
            } catch (error: Exception) {
                problems.add(Problem(spec.archive.name, error.message ?: "Could not read the archive"))
            } finally {
                runCatching { handle?.close() }
            }
            onProgress(progress.copy(current = null))
            return OperationOutcome(verified, 0, problems.toList(), cancelled)
        }
    }

    // --- extraction --------------------------------------------------------------------------

    private inner class Extraction(
        val request: OperationRequest,
        val resolver: ConflictResolver,
        val onProgress: (OperationProgress) -> Unit,
    ) {
        val spec = request.extraction!!
        val limits = spec.limits
        val problems = mutableListOf<Problem>()
        val created = mutableListOf<FileRef>()
        val names = HashMap<FileRef, MutableMap<String, FileItem>>()
        val folders = HashMap<String, FileRef>()
        val planned = HashSet<String>()
        val targets = HashMap<String, Target>()
        val committed = mutableListOf<Pair<Committed, FileItem>>()
        val liveWriters = HashMap<String, FileWriter>()
        var completed = 0
        var skipped = 0
        var remembered: ConflictChoice? = null
        var progress = OperationProgress()
        var last = TimeSource.Monotonic.markNow()

        fun problem(name: String, message: String) {
            if (problems.size < maxProblems) problems.add(Problem(name, message))
        }

        fun report(force: Boolean = false) {
            if (force || last.elapsedNow() >= INTERVAL) {
                last = TimeSource.Monotonic.markNow()
                onProgress(progress)
            }
        }

        suspend fun namesIn(parent: FileRef): MutableMap<String, FileItem> = names.getOrPut(parent) {
            val map = HashMap<String, FileItem>()
            when (val result = gateway.list(parent)) {
                is ListResult.Success -> result.items.forEach { map[it.name.lowercase()] = it }
                ListResult.PermissionDenied -> throw FileOpException(OpErrorKind.PERMISSION, "No permission to read the destination folder")
                ListResult.NotFound -> throw FileOpException(OpErrorKind.NOT_FOUND, "The destination folder no longer exists")
                is ListResult.Failed -> throw FileOpException(OpErrorKind.OTHER, result.message)
            }
            map
        }

        fun unique(name: String, taken: Map<String, FileItem>, isDirectory: Boolean, parentKey: String): String =
            keepBothName(name, isDirectory, { taken.containsKey(it.lowercase()) || planned.contains("$parentKey/${it.lowercase()}") })
                ?: throw FileOpException(OpErrorKind.EXISTS, "No free name was found for $name")

        fun parentKey(parent: FileRef) = parent.toString()

        /** Creates (or reuses) the folders of [segments] below [root], returning the innermost. */
        suspend fun ensureDir(root: FileRef, segments: List<String>): FileRef {
            var current = root
            var key = ""
            for (segment in segments) {
                key = "$key/${segment.lowercase()}"
                val cached = folders[key]
                if (cached != null) {
                    current = cached
                    continue
                }
                val siblings = namesIn(current)
                val existing = siblings[segment.lowercase()]
                val ref = when {
                    existing != null && existing.isDirectory && !existing.isLink -> existing.ref
                    existing != null -> {
                        // A file or link already has this name; a folder is made beside it under a new name.
                        val alt = unique(segment, siblings, true, parentKey(current))
                        make(current, alt, siblings)
                    }
                    else -> make(current, segment, siblings)
                }
                folders[key] = ref
                current = ref
            }
            return current
        }

        suspend fun make(parent: FileRef, name: String, siblings: MutableMap<String, FileItem>): FileRef {
            val ref = backend.createFolder(parent, name)
            siblings[name.lowercase()] = FileItem(name, ref, true, null, null, name.startsWith("."))
            names[ref] = HashMap()
            created.add(ref)
            return ref
        }

        suspend fun decide(conflict: Conflict): ConflictChoice {
            val sticky = remembered
            if (sticky != null && (sticky != ConflictChoice.REPLACE || conflict.canReplace)) return sticky
            val decision = resolver.resolve(conflict)
            if (decision.choice == ConflictChoice.REPLACE && !conflict.canReplace) return ConflictChoice.SKIP
            if (decision.applyToAll && decision.choice != ConflictChoice.CANCEL) remembered = decision.choice
            return decision.choice
        }

        suspend fun execute(): OperationOutcome {
            var cancelled = false
            var handle: ArchiveHandle? = null
            try {
                onProgress(progress)
                handle = open(spec)
                plan(handle)
                if (targets.isNotEmpty()) stream(handle)
                finishReplacements()
            } catch (_: CancellationException) {
                cancelled = true
            } catch (_: StopRequested) {
                cancelled = true
            } catch (error: ArchiveAbort) {
                problem(spec.archive.name, error.message ?: "Stopped")
            } catch (error: FileOpException) {
                problem(spec.archive.name, error.message ?: "Extraction failed")
            } catch (error: Exception) {
                problem(spec.archive.name, error.message ?: "Extraction failed")
            } finally {
                runCatching { handle?.close() }
            }
            withContext(NonCancellable) {
                for (writer in liveWriters.values) runCatching { writer.abort() }
                liveWriters.clear()
                // Copies made beside a file that was to be replaced are removed again if the job did not finish.
                for ((c, _) in committed) {
                    runCatching { backend.deleteEntry(FileItem(c.target.writeName, c.ref, false, null, null, true)) }
                }
                committed.clear()
            }
            onProgress(progress.copy(current = null))
            return OperationOutcome(completed, skipped, problems.toList(), cancelled, created.toList())
        }

        suspend fun plan(handle: ArchiveHandle) {
            val entries = handle.entries
            if (entries.size > limits.maxEntries) {
                throw FileOpException(OpErrorKind.OTHER, "The archive has ${entries.size} entries, more than the safety limit of ${limits.maxEntries}")
            }
            val selection = spec.selection
            val chosen = entries.filter { entry ->
                if (selection == null) true else !entry.isDirectory && entry.path in selection
            }
            val declared = chosen.filter { !it.isDirectory && !it.isLink }.sumOf { it.size ?: 0 }
            val archiveBytes = spec.archive.sizeBytes ?: 0
            if (declared > limits.maxTotalBytes) {
                throw FileOpException(OpErrorKind.OTHER, "The archive holds more data than the safety limit allows")
            }
            if (!spec.allowHighRatio) {
                limits.ratioProblem(declared, archiveBytes)?.let { throw FileOpException(OpErrorKind.OTHER, it) }
            }
            progress = progress.copy(scanning = false, bytesTotal = declared)

            var root = request.destination!!
            spec.intoFolder?.let { wanted ->
                val siblings = namesIn(root)
                val name = if (siblings.containsKey(wanted.lowercase())) unique(wanted, siblings, true, parentKey(root)) else wanted
                root = make(root, name, siblings)
            }

            val base = spec.baseDir.trim('/')
            var fileCount = 0
            for (entry in chosen) {
                currentCoroutineContext().ensureActive()
                if (entry.isLink) {
                    skipped++
                    problem(entry.path, "Skipped: links and special files are never extracted")
                    continue
                }
                val relative = if (base.isNotEmpty() && entry.path.startsWith("$base/")) entry.path.removePrefix("$base/") else entry.path
                val safe = ExtractionPaths.sanitize(relative)
                if (safe is ExtractionPaths.Result.Rejected) {
                    skipped++
                    problem(entry.path, "Skipped: ${safe.reason}")
                    continue
                }
                val segments = (safe as ExtractionPaths.Result.Safe).segments
                try {
                    if (entry.isDirectory) {
                        ensureDir(root, segments)
                        continue
                    }
                    val parent = ensureDir(root, segments.dropLast(1))
                    val target = planFile(entry, parent, segments.last()) ?: continue
                    targets[entry.path] = target
                    fileCount++
                } catch (error: CancellationException) {
                    throw error
                } catch (error: StopRequested) {
                    throw error
                } catch (error: Exception) {
                    problem(entry.path, error.message ?: "Could not prepare this item")
                }
            }
            progress = progress.copy(filesTotal = fileCount, bytesTotal = targets.keys.sumOf { path -> entries.first { it.path == path }.size ?: 0 })
            report(force = true)
        }

        suspend fun planFile(entry: ArchiveEntry, parent: FileRef, name: String): Target? {
            val siblings = namesIn(parent)
            val key = parentKey(parent)
            val existing = siblings[name.lowercase()]
            if (existing == null) {
                if (!planned.add("$key/${name.lowercase()}")) {
                    skipped++
                    problem(entry.path, "Skipped: another entry in the archive has the same name")
                    return null
                }
                return Target(parent, name, name, null)
            }
            val source = FileItem(name, FileRef.Path("archive:${entry.path}"), false, entry.size, entry.modifiedMillis, false)
            val canReplace = !existing.isDirectory
            when (decide(Conflict(source, existing, canReplace))) {
                ConflictChoice.SKIP -> {
                    skipped++
                    return null
                }
                ConflictChoice.KEEP_BOTH -> {
                    val alt = unique(name, siblings, false, key)
                    planned.add("$key/${alt.lowercase()}")
                    return Target(parent, alt, alt, null)
                }
                ConflictChoice.REPLACE -> return Target(parent, name, ".$name.fountain-part", existing)
                ConflictChoice.CANCEL -> throw StopRequested()
            }
        }

        suspend fun stream(handle: ArchiveHandle) {
            val job = currentCoroutineContext()[Job]
            var written = 0L
            val archiveBytes = spec.archive.sizeBytes ?: 0
            val sizes = handle.entries.associate { it.path to it.size }
            withContext(blocking) {
                handle.process(targets.keys, object : ArchiveVisitor {
                    var entryBytes = 0L

                    val started = HashSet<String>()

                    override fun begin(entry: ArchiveEntry): ByteSink? {
                        job?.ensureActive()
                        val target = targets[entry.path] ?: return null
                        if (!started.add(entry.path)) return null // a repeated path is never written twice
                        val writer = backend.openWriter(target.parent, target.writeName, entry.modifiedMillis)
                        liveWriters[entry.path] = writer
                        entryBytes = 0
                        progress = progress.copy(current = entry.path)
                        val declared = sizes[entry.path]
                        return ByteSink { buffer, offset, length ->
                            job?.ensureActive()
                            entryBytes += length
                            written += length
                            if (declared != null && entryBytes > declared) {
                                throw ArchiveAbort("Stopped: \"${entry.path}\" holds more data than the archive says, which can be a decompression bomb")
                            }
                            if (written > limits.maxTotalBytes) throw ArchiveAbort("Stopped: the safety limit for extracted data was reached")
                            if (!spec.allowHighRatio && written > limits.ratioFloorBytes && written / maxOf(1L, archiveBytes) > limits.maxRatio) {
                                throw ArchiveAbort("Stopped: the archive expands far more than normal, which can be a decompression bomb")
                            }
                            writer.write(buffer, offset, length)
                            progress = progress.copy(bytesDone = progress.bytesDone + length)
                            report()
                        }
                    }

                    override fun end(entry: ArchiveEntry, error: String?) {
                        val target = targets[entry.path] ?: return
                        val writer = liveWriters.remove(entry.path) ?: run {
                            if (error != null) problem(entry.path, error)
                            return
                        }
                        if (error != null) {
                            writer.abort()
                            problem(entry.path, error)
                            return
                        }
                        try {
                            val ref = writer.commit()
                            if (target.replace == null) {
                                created.add(ref)
                                completed++
                            } else {
                                committed.add(Committed(target, ref) to target.replace)
                            }
                            progress = progress.copy(filesDone = progress.filesDone + 1)
                        } catch (failure: Exception) {
                            if (failure is CancellationException) throw failure
                            problem(entry.path, failure.message ?: "Could not finish writing")
                        }
                    }
                })
            }
        }

        /** Swaps copies saved under temporary names for the files they replace. */
        suspend fun finishReplacements() {
            val pending = committed.toList()
            for ((c, old) in pending) {
                try {
                    backend.deleteEntry(old)
                    val ref = backend.rename(FileItem(c.target.writeName, c.ref, false, null, null, true), c.target.finalName)
                    created.add(ref)
                    completed++
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    problem(c.target.finalName, "The new copy is saved as \"${c.target.writeName}\", but replacing the old file failed: ${error.message}")
                }
                committed.remove(c to old)
            }
        }
    }

    private companion object {
        val INTERVAL = 150.milliseconds
    }
}
