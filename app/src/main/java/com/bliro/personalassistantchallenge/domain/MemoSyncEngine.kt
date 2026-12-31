package com.bliro.personalassistantchallenge.domain

class MemoSyncEngine(
    private val repository: MemoRepository,
    private val api: TranscriptionApi,
    private val retryPolicy: RetryPolicy = RetryPolicy(),
    private val pollIntervalMillis: Long = 2_000,
    private val maxPolls: Int = 60,
) {
    // Stub for the red step.
    suspend fun sync(memoId: String) = Unit
}
