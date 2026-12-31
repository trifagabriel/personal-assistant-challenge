package com.bliro.personalassistantchallenge.domain

/**
 * Lifecycle of a memo. Each state carries only the data that is valid in it,
 * so for example a memo cannot be Processing without a remoteId.
 *
 * failedAttempts counts failures, not starts. Being killed or going offline
 * in the middle of an upload does not use up an attempt.
 */
sealed interface MemoState {

    /** Saved locally, not yet handed to sync. */
    data object Recorded : MemoState

    /** Waiting to upload, either for the first time or after a failure. */
    data class Queued(
        val failedAttempts: Int = 0,
        val lastError: SyncError? = null,
    ) : MemoState

    data class Uploading(val failedAttempts: Int) : MemoState

    /** Uploaded. The server is transcribing it under remoteId. */
    data class Processing(val remoteId: String, val failedAttempts: Int) : MemoState

    data class Transcribed(val remoteId: String, val transcript: String) : MemoState

    /** remoteId is kept only when the upload is still valid and polling can continue. */
    data class Failed(
        val error: SyncError,
        val failedAttempts: Int,
        val remoteId: String? = null,
    ) : MemoState {
        val canRetry: Boolean get() = error.isRetryable
    }
}
