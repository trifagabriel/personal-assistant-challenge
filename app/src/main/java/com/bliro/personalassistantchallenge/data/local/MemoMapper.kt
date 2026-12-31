package com.bliro.personalassistantchallenge.data.local

import com.bliro.personalassistantchallenge.domain.Memo
import com.bliro.personalassistantchallenge.domain.MemoState
import com.bliro.personalassistantchallenge.domain.SyncError

fun Memo.toEntity(): MemoEntity {
    val base = MemoEntity(
        id = id,
        title = title,
        filePath = filePath,
        createdAtMillis = createdAtMillis,
        durationMillis = durationMillis,
        state = StoredState.RECORDED,
    )
    return when (val state = state) {
        is MemoState.Recorded -> base
        is MemoState.Queued -> base.copy(
            state = StoredState.QUEUED,
            attemptCount = state.failedAttempts,
            lastError = state.lastError?.toCode(),
        )
        is MemoState.Uploading -> base.copy(
            state = StoredState.UPLOADING,
            attemptCount = state.failedAttempts,
        )
        is MemoState.Processing -> base.copy(
            state = StoredState.PROCESSING,
            remoteId = state.remoteId,
            attemptCount = state.failedAttempts,
        )
        is MemoState.Transcribed -> base.copy(
            state = StoredState.TRANSCRIBED,
            remoteId = state.remoteId,
            transcript = state.transcript,
        )
        is MemoState.Failed -> base.copy(
            state = StoredState.FAILED,
            remoteId = state.remoteId,
            attemptCount = state.failedAttempts,
            lastError = state.error.toCode(),
        )
    }
}

fun MemoEntity.toDomain() = Memo(
    id = id,
    title = title,
    filePath = filePath,
    createdAtMillis = createdAtMillis,
    durationMillis = durationMillis,
    state = when (state) {
        StoredState.RECORDED -> MemoState.Recorded
        StoredState.QUEUED -> MemoState.Queued(attemptCount, lastError?.toSyncError())
        StoredState.UPLOADING -> MemoState.Uploading(attemptCount)
        StoredState.PROCESSING -> MemoState.Processing(required(remoteId, "remoteId"), attemptCount)
        StoredState.TRANSCRIBED ->
            MemoState.Transcribed(required(remoteId, "remoteId"), required(transcript, "transcript"))
        StoredState.FAILED ->
            MemoState.Failed(required(lastError, "lastError").toSyncError(), attemptCount, remoteId)
    },
)

/** Only this file writes rows, so a missing value is a bug and should fail loudly. */
private fun MemoEntity.required(value: String?, column: String): String =
    checkNotNull(value) { "Memo $id is $state but has no $column" }

private const val HTTP_PREFIX = "HTTP_"

private fun SyncError.toCode(): String = when (this) {
    SyncError.Network -> "NETWORK"
    is SyncError.Http -> "$HTTP_PREFIX$code"
    SyncError.ProcessingFailed -> "PROCESSING_FAILED"
    SyncError.PollingExhausted -> "POLLING_EXHAUSTED"
    SyncError.AudioFileMissing -> "AUDIO_FILE_MISSING"
}

private fun String.toSyncError(): SyncError = when (this) {
    "NETWORK" -> SyncError.Network
    "PROCESSING_FAILED" -> SyncError.ProcessingFailed
    "POLLING_EXHAUSTED" -> SyncError.PollingExhausted
    "AUDIO_FILE_MISSING" -> SyncError.AudioFileMissing
    else -> SyncError.Http(
        checkNotNull(removePrefix(HTTP_PREFIX).toIntOrNull()) { "Unknown error code $this" },
    )
}
