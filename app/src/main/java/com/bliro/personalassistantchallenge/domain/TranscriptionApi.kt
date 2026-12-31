package com.bliro.personalassistantchallenge.domain

/** Expected failures are returned as values. Only cancellation is thrown. */
interface TranscriptionApi {
    /** Returns the remote id of the upload. */
    suspend fun upload(memo: Memo): ApiResult<String>

    suspend fun status(remoteId: String): ApiResult<RemoteStatus>
}

sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data class Failure(val error: SyncError) : ApiResult<Nothing>
}

sealed interface RemoteStatus {
    data object InProgress : RemoteStatus
    data class Completed(val transcript: String) : RemoteStatus
    data object Failed : RemoteStatus
}
