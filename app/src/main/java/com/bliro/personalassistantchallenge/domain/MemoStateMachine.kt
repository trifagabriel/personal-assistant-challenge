package com.bliro.personalassistantchallenge.domain

sealed interface TransitionResult {
    data class Applied(val state: MemoState) : TransitionResult
    data class Rejected(val from: MemoState, val event: MemoEvent) : TransitionResult
}

/**
 * The only place that decides how a memo moves between states.
 * Pure function: no clock, no IO. Anything not listed here is rejected.
 */
class MemoStateMachine(private val maxAttempts: Int = DEFAULT_MAX_ATTEMPTS) {

    init {
        require(maxAttempts > 0) { "maxAttempts must be positive" }
    }

    fun transition(from: MemoState, event: MemoEvent): TransitionResult {
        val next = when (from) {
            is MemoState.Recorded -> fromRecorded(event)
            is MemoState.Queued -> fromQueued(from, event)
            is MemoState.Uploading -> fromUploading(from, event)
            is MemoState.Processing -> fromProcessing(from, event)
            is MemoState.Transcribed -> null
            is MemoState.Failed -> fromFailed(from, event)
        }
        return if (next != null) {
            TransitionResult.Applied(next)
        } else {
            TransitionResult.Rejected(from, event)
        }
    }

    private fun fromRecorded(event: MemoEvent): MemoState? = when (event) {
        MemoEvent.Enqueue -> MemoState.Queued()
        else -> null
    }

    private fun fromQueued(from: MemoState.Queued, event: MemoEvent): MemoState? = when (event) {
        MemoEvent.UploadStarted -> MemoState.Uploading(from.failedAttempts)
        else -> null
    }

    private fun fromUploading(from: MemoState.Uploading, event: MemoEvent): MemoState? = when (event) {
        is MemoEvent.UploadSucceeded -> MemoState.Processing(event.remoteId, from.failedAttempts)
        is MemoEvent.UploadFailed -> requeueOrFail(from.failedAttempts, event.error)
        MemoEvent.Interrupted -> MemoState.Queued(from.failedAttempts)
        else -> null
    }

    private fun fromProcessing(from: MemoState.Processing, event: MemoEvent): MemoState? = when (event) {
        is MemoEvent.TranscriptReady -> MemoState.Transcribed(from.remoteId, event.transcript)
        MemoEvent.ProcessingFailed -> requeueOrFail(from.failedAttempts, SyncError.ProcessingFailed)
        is MemoEvent.StatusRejected ->
            // A temporary status error is not a rejection. The memo stays here and is polled again.
            if (event.error.isRetryable) null else MemoState.Failed(event.error, from.failedAttempts)
        MemoEvent.PollingExhausted ->
            MemoState.Failed(SyncError.PollingExhausted, from.failedAttempts, from.remoteId)
        else -> null
    }

    private fun fromFailed(from: MemoState.Failed, event: MemoEvent): MemoState? = when (event) {
        MemoEvent.UserRetry -> when {
            !from.canRetry -> null
            from.remoteId != null -> MemoState.Processing(from.remoteId, failedAttempts = 0)
            else -> MemoState.Queued()
        }
        else -> null
    }

    /** Upload and processing failures share one budget, because both are fixed by uploading again. */
    private fun requeueOrFail(failedAttempts: Int, error: SyncError): MemoState {
        val failures = failedAttempts + 1
        return if (error.isRetryable && failures < maxAttempts) {
            MemoState.Queued(failures, error)
        } else {
            MemoState.Failed(error, failures)
        }
    }

    companion object {
        const val DEFAULT_MAX_ATTEMPTS = 5
    }
}
