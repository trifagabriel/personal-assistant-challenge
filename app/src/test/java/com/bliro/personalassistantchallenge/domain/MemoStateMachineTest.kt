package com.bliro.personalassistantchallenge.domain

import com.bliro.personalassistantchallenge.domain.MemoEvent.Enqueue
import com.bliro.personalassistantchallenge.domain.MemoEvent.Interrupted
import com.bliro.personalassistantchallenge.domain.MemoEvent.StatusRejected
import com.bliro.personalassistantchallenge.domain.MemoEvent.TranscriptReady
import com.bliro.personalassistantchallenge.domain.MemoEvent.UploadFailed
import com.bliro.personalassistantchallenge.domain.MemoEvent.UploadStarted
import com.bliro.personalassistantchallenge.domain.MemoEvent.UploadSucceeded
import com.bliro.personalassistantchallenge.domain.MemoEvent.UserRetry
import com.bliro.personalassistantchallenge.domain.MemoState.Failed
import com.bliro.personalassistantchallenge.domain.MemoState.Processing
import com.bliro.personalassistantchallenge.domain.MemoState.Queued
import com.bliro.personalassistantchallenge.domain.MemoState.Recorded
import com.bliro.personalassistantchallenge.domain.MemoState.Transcribed
import com.bliro.personalassistantchallenge.domain.MemoState.Uploading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoStateMachineTest {

    private val machine = MemoStateMachine(maxAttempts = 3)
    private val temporary = SyncError.Http(503)
    private val permanent = SyncError.Http(400)

    @Test
    fun `happy path goes from recorded to transcribed`() {
        assertMoves(Recorded, Enqueue, Queued())
        assertMoves(Queued(), UploadStarted, Uploading(0))
        assertMoves(Uploading(0), UploadSucceeded("r1"), Processing("r1", 0))
        assertMoves(Processing("r1", 0), TranscriptReady("hello"), Transcribed("r1", "hello"))
    }

    @Test
    fun `retryable upload failure requeues until attempts run out`() {
        assertMoves(Uploading(0), UploadFailed(temporary), Queued(1, temporary))
        assertMoves(Queued(1, temporary), UploadStarted, Uploading(1))
        assertMoves(Uploading(1), UploadFailed(temporary), Queued(2, temporary))
        assertMoves(Uploading(2), UploadFailed(temporary), Failed(temporary, 3))
    }

    @Test
    fun `terminal upload failure fails at once and cannot be retried`() {
        val failed = Failed(permanent, 1)
        assertMoves(Uploading(0), UploadFailed(permanent), failed)
        assertFalse(failed.canRetry)
        assertRejected(failed, UserRetry)
    }

    @Test
    fun `interrupted upload does not use up an attempt`() {
        assertMoves(Uploading(2), Interrupted, Queued(2))
    }

    @Test
    fun `processing failure drops the remote id and shares the attempt budget`() {
        val error = SyncError.ProcessingFailed
        assertMoves(Processing("r1", 1), MemoEvent.ProcessingFailed, Queued(2, error))
        assertMoves(Processing("r1", 2), MemoEvent.ProcessingFailed, Failed(error, 3, remoteId = null))
    }

    @Test
    fun `only a terminal error can reject a status request`() {
        assertMoves(Processing("r1", 0), StatusRejected(SyncError.Http(404)), Failed(SyncError.Http(404), 0))
        assertRejected(Processing("r1", 0), StatusRejected(SyncError.Http(504)))
    }

    @Test
    fun `retry after polling ran out resumes polling instead of uploading again`() {
        val failed = Failed(SyncError.PollingExhausted, 1, remoteId = "r1")
        assertMoves(Processing("r1", 1), MemoEvent.PollingExhausted, failed)
        assertMoves(failed, UserRetry, Processing("r1", 0))
    }

    @Test
    fun `retry after failed uploads starts over with fresh attempts`() {
        assertMoves(Failed(temporary, 3), UserRetry, Queued())
    }

    /** Checks every state against every event, so a new accidental transition breaks the test. */
    @Test
    fun `every transition that is not listed is rejected`() {
        val states = listOf(
            Recorded, Queued(), Uploading(0), Processing("r1", 0),
            Transcribed("r1", "hello"), Failed(temporary, 3), Failed(permanent, 1),
        )
        val events = listOf(
            Enqueue, UploadStarted, UploadSucceeded("r2"), UploadFailed(temporary), Interrupted,
            TranscriptReady("text"), MemoEvent.ProcessingFailed, StatusRejected(permanent),
            MemoEvent.PollingExhausted, UserRetry,
        )
        val allowed: Map<MemoState, Set<MemoEvent>> = mapOf(
            Recorded to setOf(Enqueue),
            Queued() to setOf(UploadStarted),
            Uploading(0) to setOf(UploadSucceeded("r2"), UploadFailed(temporary), Interrupted),
            Processing("r1", 0) to setOf(
                TranscriptReady("text"), MemoEvent.ProcessingFailed,
                StatusRejected(permanent), MemoEvent.PollingExhausted,
            ),
            Failed(temporary, 3) to setOf(UserRetry),
        )

        for (state in states) for (event in events) {
            val applied = machine.transition(state, event) is TransitionResult.Applied
            assertEquals("$state + $event", event in allowed[state].orEmpty(), applied)
        }
    }

    @Test
    fun `http errors are split into temporary and permanent`() {
        listOf(408, 429, 500, 503, 504).forEach { assertTrue("$it", SyncError.Http(it).isRetryable) }
        listOf(400, 401, 404, 413, 415).forEach { assertFalse("$it", SyncError.Http(it).isRetryable) }
    }

    private fun assertMoves(from: MemoState, event: MemoEvent, to: MemoState) =
        assertEquals(TransitionResult.Applied(to), machine.transition(from, event))

    private fun assertRejected(from: MemoState, event: MemoEvent) =
        assertEquals(TransitionResult.Rejected(from, event), machine.transition(from, event))
}
