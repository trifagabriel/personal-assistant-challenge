package com.bliro.personalassistantchallenge.domain

import kotlinx.coroutines.delay

/**
 * Drives one memo from its saved state to Transcribed or Failed.
 *
 * Each step reads the saved state, does the work that state calls for, and reports what
 * happened as an event. Nothing important lives in memory, so after process death a new
 * run simply continues from the last saved state.
 *
 * Cancellation is never caught here. It leaves the saved state as it is for the next run.
 */
class MemoSyncEngine(
    private val repository: MemoRepository,
    private val api: TranscriptionApi,
    private val retryPolicy: RetryPolicy = RetryPolicy(),
    private val pollIntervalMillis: Long = 2_000,
    private val maxPolls: Int = 60,
) {
    /** Must not run twice at the same time for one memo. The scheduler guarantees that. */
    suspend fun sync(memoId: String) {
        // Finding Uploading at the start means an earlier run was cut off before it got an answer.
        if (repository.get(memoId)?.state is MemoState.Uploading) {
            repository.apply(memoId, MemoEvent.Interrupted)
        }

        while (true) {
            val memo = repository.get(memoId) ?: return
            val event = runStep(memo) ?: return
            // A rejected event means the memo changed under us. Stop instead of looping on it.
            if (repository.apply(memoId, event) !is TransitionResult.Applied) return
        }
    }

    /** Returns null when the memo is in a final state and there is nothing left to do. */
    private suspend fun runStep(memo: Memo): MemoEvent? = when (val state = memo.state) {
        is MemoState.Recorded -> MemoEvent.Enqueue
        is MemoState.Queued -> {
            if (state.failedAttempts > 0) delay(retryPolicy.delayMillis(state.failedAttempts))
            MemoEvent.UploadStarted
        }
        is MemoState.Uploading -> upload(memo)
        is MemoState.Processing -> pollUntilDone(state.remoteId)
        is MemoState.Transcribed, is MemoState.Failed -> null
    }

    private suspend fun upload(memo: Memo): MemoEvent = when (val result = api.upload(memo)) {
        is ApiResult.Success -> MemoEvent.UploadSucceeded(result.value)
        is ApiResult.Failure -> MemoEvent.UploadFailed(result.error)
    }

    /** Temporary status errors only cost one poll. They never cause a new upload. */
    private suspend fun pollUntilDone(remoteId: String): MemoEvent {
        repeat(maxPolls) { poll ->
            if (poll > 0) delay(pollIntervalMillis)
            when (val result = api.status(remoteId)) {
                is ApiResult.Success -> when (val status = result.value) {
                    is RemoteStatus.Completed -> return MemoEvent.TranscriptReady(status.transcript)
                    RemoteStatus.Failed -> return MemoEvent.ProcessingFailed
                    RemoteStatus.InProgress -> Unit
                }
                is ApiResult.Failure ->
                    if (!result.error.isRetryable) return MemoEvent.StatusRejected(result.error)
            }
        }
        return MemoEvent.PollingExhausted
    }
}
