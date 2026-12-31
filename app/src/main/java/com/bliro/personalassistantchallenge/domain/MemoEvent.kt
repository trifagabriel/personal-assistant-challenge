package com.bliro.personalassistantchallenge.domain

/** Everything that can happen to a memo. Events are facts, the state machine decides what they mean. */
sealed interface MemoEvent {
    data object Enqueue : MemoEvent
    data object UploadStarted : MemoEvent
    data class UploadSucceeded(val remoteId: String) : MemoEvent
    data class UploadFailed(val error: SyncError) : MemoEvent

    /** Sync found the memo in Uploading on start, so an earlier run was cut off. */
    data object Interrupted : MemoEvent

    data class TranscriptReady(val transcript: String) : MemoEvent
    data object ProcessingFailed : MemoEvent

    /** The status request was refused for good, for example with a 404. */
    data class StatusRejected(val error: SyncError) : MemoEvent
    data object PollingExhausted : MemoEvent
    data object UserRetry : MemoEvent
}
