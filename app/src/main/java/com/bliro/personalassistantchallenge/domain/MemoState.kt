package com.bliro.personalassistantchallenge.domain

/**
 * Lifecycle of a memo. Each state carries only the data that is valid in it,
 * so for example a memo cannot be Processing without a remoteId.
 *
 * failedAttempts counts failures, not starts. An upload that is cut off because the app
 * was killed or WorkManager stopped it does not use up an attempt. A connection that breaks
 * before WorkManager reacts is reported as a network error and does count.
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
