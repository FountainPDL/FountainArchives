package com.fountainpdl.archives.core.operations

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class JobStatus { QUEUED, RUNNING, WAITING_FOR_CHOICE, DONE, DONE_WITH_PROBLEMS, CANCELLED }

data class OperationJob(
    val id: Long,
    val request: OperationRequest,
    val status: JobStatus = JobStatus.QUEUED,
    val progress: OperationProgress = OperationProgress(),
    val conflict: Conflict? = null,
    val outcome: OperationOutcome? = null,
) {
    val title: String
        get() {
            val count = request.items.size
            val what = if (count == 1) request.items.first().name else "$count items"
            return "${request.kind.verb} $what"
        }
    val active: Boolean get() = status == JobStatus.QUEUED || status == JobStatus.RUNNING || status == JobStatus.WAITING_FOR_CHOICE
}

/** Runs operations one after another so two jobs never fight over the same folders. */
class OperationQueue(
    private val scope: CoroutineScope,
    private val engine: OperationEngine,
    private val extractor: ExtractEngine? = null,
    private val creator: CreateEngine? = null,
    private val onJobFinished: (OperationJob) -> Unit = {},
) {
    private val _jobs = MutableStateFlow<List<OperationJob>>(emptyList())
    val jobs: StateFlow<List<OperationJob>> = _jobs

    private val waiting = Channel<Long>(Channel.UNLIMITED)
    private val running = HashMap<Long, Job>()
    private val pending = HashMap<Long, CompletableDeferred<ConflictDecision>>()
    private var nextId = 1L

    init {
        scope.launch {
            for (id in waiting) {
                val job = _jobs.value.firstOrNull { it.id == id } ?: continue
                if (job.status != JobStatus.QUEUED) continue // cancelled while waiting
                execute(job)
            }
        }
    }

    fun enqueue(request: OperationRequest): Long {
        val id = nextId++
        _jobs.update { it + OperationJob(id, request) }
        waiting.trySend(id)
        return id
    }

    fun resolve(id: Long, decision: ConflictDecision) {
        pending.remove(id)?.complete(decision)
    }

    fun cancel(id: Long) {
        val job = _jobs.value.firstOrNull { it.id == id } ?: return
        when (job.status) {
            JobStatus.QUEUED -> change(id) { it.copy(status = JobStatus.CANCELLED, outcome = OperationOutcome(0, 0, emptyList(), true)) }
            JobStatus.RUNNING, JobStatus.WAITING_FOR_CHOICE -> {
                pending.remove(id)?.complete(ConflictDecision(ConflictChoice.CANCEL))
                running[id]?.cancel()
            }
            else -> Unit
        }
    }

    /** Removes finished jobs from the list. */
    fun dismissFinished() {
        _jobs.update { list -> list.filter { it.active } }
    }

    fun dismiss(id: Long) {
        _jobs.update { list -> list.filter { it.id != id || it.active } }
    }

    private suspend fun execute(job: OperationJob) {
        var outcome: OperationOutcome? = null
        val runner = scope.launch {
            change(job.id) { it.copy(status = JobStatus.RUNNING) }
            val resolver = ConflictResolver { conflict ->
                    val answer = CompletableDeferred<ConflictDecision>()
                    pending[job.id] = answer
                    change(job.id) { it.copy(status = JobStatus.WAITING_FOR_CHOICE, conflict = conflict) }
                    val decision = answer.await()
                    change(job.id) { it.copy(status = JobStatus.RUNNING, conflict = null) }
                    decision
                }
            val onProgress = { progress: OperationProgress -> change(job.id) { it.copy(progress = progress) } }
            val request = job.request
            outcome = when (request.kind) {
                OperationKind.EXTRACT -> extractor?.extract(request, resolver, onProgress)
                OperationKind.TEST -> extractor?.test(request, onProgress)
                OperationKind.COMPRESS -> creator?.create(request, resolver, onProgress)
                else -> engine.run(request, resolver, onProgress)
            } ?: OperationOutcome(0, 0, listOf(Problem(job.title, "Archives cannot be opened on this device")), false)
        }
        running[job.id] = runner
        runner.join()
        job.request.extraction?.password?.clear() // passwords do not outlive their job
        job.request.compression?.password?.clear()
        running.remove(job.id)
        pending.remove(job.id)
        val result = outcome ?: OperationOutcome(0, 0, emptyList(), cancelled = true)
        change(job.id) {
            it.copy(
                status = when {
                    result.cancelled -> JobStatus.CANCELLED
                    result.problems.isEmpty() -> JobStatus.DONE
                    else -> JobStatus.DONE_WITH_PROBLEMS
                },
                conflict = null,
                outcome = result,
            )
        }
        _jobs.value.firstOrNull { it.id == job.id }?.let(onJobFinished)
    }

    private fun change(id: Long, transform: (OperationJob) -> OperationJob) {
        _jobs.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }
}
