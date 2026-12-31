package com.bliro.personalassistantchallenge.data.local

import com.bliro.personalassistantchallenge.domain.Memo
import com.bliro.personalassistantchallenge.domain.MemoState
import com.bliro.personalassistantchallenge.domain.SyncError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MemoMapperTest {

    private val memo = Memo("memo-1", "Title", "/memo.m4a", createdAtMillis = 10, durationMillis = 20)

    @Test
    fun `every state survives saving and loading`() {
        val errors = listOf(
            SyncError.Network, SyncError.Http(503), SyncError.ProcessingFailed,
            SyncError.PollingExhausted, SyncError.AudioFileMissing,
        )
        val states = listOf(
            MemoState.Recorded,
            MemoState.Queued(),
            MemoState.Uploading(2),
            MemoState.Processing("r1", 3),
            MemoState.Transcribed("r1", "hello"),
            MemoState.Failed(SyncError.PollingExhausted, 1, remoteId = "r1"),
        ) + errors.map { MemoState.Queued(1, it) } + errors.map { MemoState.Failed(it, 5) }

        states.forEach { state ->
            val original = memo.copy(state = state)
            assertEquals(original, original.toEntity().toDomain())
        }
    }

    @Test
    fun `processing row without a remote id is refused`() {
        val broken = memo.toEntity().copy(state = StoredState.PROCESSING)
        assertThrows(IllegalStateException::class.java) { broken.toDomain() }
    }
}
