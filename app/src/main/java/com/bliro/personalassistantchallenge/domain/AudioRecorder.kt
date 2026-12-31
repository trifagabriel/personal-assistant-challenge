package com.bliro.personalassistantchallenge.domain

interface AudioRecorder {
    /** Returns false if recording could not start, for example because the microphone is in use. */
    suspend fun start(): Boolean

    /** Returns the finished file, or null if nothing usable was recorded. */
    suspend fun stop(): Recording?
}

data class Recording(val filePath: String, val durationMillis: Long)
