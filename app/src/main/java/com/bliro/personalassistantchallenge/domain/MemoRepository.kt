package com.bliro.personalassistantchallenge.domain

import kotlinx.coroutines.flow.Flow

interface MemoRepository {
    /** All memos, newest first. Emits again after every change. */
    fun observeAll(): Flow<List<Memo>>

    suspend fun add(memo: Memo)

    suspend fun get(id: String): Memo?

    /** Ids of memos that still have sync work to do. */
    suspend fun unfinishedIds(): List<String>

    /**
     * Runs the event through the state machine and saves the result in one atomic step.
     * This is the only way to change a memo's state. Returns null if the memo does not exist.
     */
    suspend fun apply(id: String, event: MemoEvent): TransitionResult?
}
