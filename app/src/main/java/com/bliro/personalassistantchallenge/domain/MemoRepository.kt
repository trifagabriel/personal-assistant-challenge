package com.bliro.personalassistantchallenge.domain

interface MemoRepository {
    suspend fun get(id: String): Memo?

    /**
     * Runs the event through the state machine and saves the result in one atomic step.
     * This is the only way to change a memo's state. Returns null if the memo does not exist.
     */
    suspend fun apply(id: String, event: MemoEvent): TransitionResult?
}
