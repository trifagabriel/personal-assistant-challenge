package com.bliro.personalassistantchallenge.domain

/** Why a sync step failed. Each error knows whether trying again can help. */
sealed interface SyncError {
    val isRetryable: Boolean

    /** No usable response: offline, connection dropped or client side timeout. */
    data object Network : SyncError {
        override val isRetryable = true
    }

    /** Server errors, 408 and 429 are temporary. Any other code means the request itself is wrong. */
    data class Http(val code: Int) : SyncError {
        override val isRetryable = code >= 500 || code == 408 || code == 429
    }

    /** The server accepted the audio but could not transcribe it. A new upload may work. */
    data object ProcessingFailed : SyncError {
        override val isRetryable = true
    }

    /** The server did not finish within our polling limit. */
    data object PollingExhausted : SyncError {
        override val isRetryable = true
    }

    /** The local recording is gone, so there is nothing left to upload. */
    data object AudioFileMissing : SyncError {
        override val isRetryable = false
    }
}
