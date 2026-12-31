package com.bliro.personalassistantchallenge.domain

interface AudioRecorder {
    /** Returns false if recording could not start, for example because the microphone is in use. */
    suspend fun start(): Boolean

    suspend fun stop(): StopResult
}

data class Recording(val filePath: String, val durationMillis: Long)

sealed interface StopResult {
    data class Completed(val recording: Recording) : StopResult

    /** Too short to be useful, or nothing was being recorded. */
    data object NothingRecorded : StopResult

    /** There was a real recording, but it could not be finished, for example because storage is full. */
    data object Failed : StopResult
}
