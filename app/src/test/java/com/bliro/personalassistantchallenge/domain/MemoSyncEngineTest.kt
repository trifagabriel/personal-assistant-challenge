package com.bliro.personalassistantchallenge.domain

import com.bliro.personalassistantchallenge.domain.ApiResult.Failure
import com.bliro.personalassistantchallenge.domain.ApiResult.Success
import com.bliro.personalassistantchallenge.domain.MemoState.Failed
import com.bliro.personalassistantchallenge.domain.MemoState.Processing
import com.bliro.personalassistantchallenge.domain.MemoState.Queued
import com.bliro.personalassistantchallenge.domain.MemoState.Recorded
import com.bliro.personalassistantchallenge.domain.MemoState.Transcribed
import com.bliro.personalassistantchallenge.domain.MemoState.Uploading
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Runs on virtual time, so backoff and polling delays are checked without waiting for them. */
@OptIn(ExperimentalCoroutinesApi::class)
class MemoSyncEngineTest {

    private val unavailable = SyncError.Http(503)
    private val completed = Success(RemoteStatus.Completed("hello"))
    private val inProgress = Success(RemoteStatus.InProgress)

    @Test
    fun `first upload fails, retry succeeds and the memo is transcribed`() = runTest {
        val repository = repositoryWith(Recorded)
        val api = FakeTranscriptionApi(
            onUpload = { call -> if (call == 1) Failure(unavailable) else Success("r1") },
            onStatus = { call -> if (call == 1) inProgress else completed },
        )

        engine(repository, api).sync(MEMO_ID)

        assertEquals(
            listOf(
                Queued(), Uploading(0), Queued(1, unavailable), Uploading(1),
                Processing("r1", 1), Transcribed("r1", "hello"),
            ),
            repository.savedStates,
        )
        assertEquals(2, api.uploadCalls)
        assertEquals("2s backoff plus one 2s poll interval", 4_000L, currentTime)
    }

    @Test
    fun `gives up after five failed uploads with growing delays between them`() = runTest {
        val repository = repositoryWith(Recorded)
        val api = FakeTranscriptionApi(onUpload = { Failure(unavailable) })

        engine(repository, api).sync(MEMO_ID)

        assertEquals(Failed(unavailable, 5), repository.state)
        assertEquals(5, api.uploadCalls)
        assertEquals("2 + 4 + 8 + 16 seconds", 30_000L, currentTime)
    }

    @Test
    fun `terminal error stops at once and a later sync does nothing`() = runTest {
        val badRequest = SyncError.Http(400)
        val repository = repositoryWith(Recorded)
        val api = FakeTranscriptionApi(onUpload = { Failure(badRequest) })

        engine(repository, api).sync(MEMO_ID)
        engine(repository, api).sync(MEMO_ID)

        assertEquals(Failed(badRequest, 1), repository.state)
        assertEquals(1, api.uploadCalls)
    }

    @Test
    fun `remote id is saved before the first poll`() = runTest {
        val repository = repositoryWith(Recorded)
        var stateAtFirstPoll: MemoState? = null
        val api = FakeTranscriptionApi(
            onUpload = { Success("r1") },
            onStatus = {
                stateAtFirstPoll = repository.state
                completed
            },
        )

        engine(repository, api).sync(MEMO_ID)

        assertEquals(Processing("r1", 0), stateAtFirstPoll)
    }

    @Test
    fun `memo left in processing resumes polling without a new upload`() = runTest {
        val repository = repositoryWith(Processing("r1", 0))
        val api = FakeTranscriptionApi(onStatus = { completed })

        engine(repository, api).sync(MEMO_ID)

        assertEquals(Transcribed("r1", "hello"), repository.state)
        assertEquals(listOf("r1"), api.polledIds)
        assertEquals(0, api.uploadCalls)
    }

    @Test
    fun `status timeout and network loss keep polling the same upload`() = runTest {
        val repository = repositoryWith(Processing("r1", 0))
        val api = FakeTranscriptionApi(
            onStatus = { call ->
                when (call) {
                    1 -> Failure(SyncError.Http(504))
                    2 -> Failure(SyncError.Network)
                    else -> completed
                }
            },
        )

        engine(repository, api).sync(MEMO_ID)

        assertEquals(listOf(Transcribed("r1", "hello")), repository.savedStates)
        assertEquals(listOf("r1", "r1", "r1"), api.polledIds)
        assertEquals(0, api.uploadCalls)
    }

    @Test
    fun `unknown upload id on status is terminal`() = runTest {
        val notFound = SyncError.Http(404)
        val repository = repositoryWith(Processing("r1", 0))
        val api = FakeTranscriptionApi(onStatus = { Failure(notFound) })

        engine(repository, api).sync(MEMO_ID)

        assertEquals(Failed(notFound, 0), repository.state)
        assertEquals(1, api.polledIds.size)
    }

    @Test
    fun `processing failure uploads again and polls the new id`() = runTest {
        val repository = repositoryWith(Recorded)
        val api = FakeTranscriptionApi(
            onUpload = { call -> Success("r$call") },
            onStatus = { call -> if (call == 1) Success(RemoteStatus.Failed) else completed },
        )

        engine(repository, api).sync(MEMO_ID)

        assertEquals(Transcribed("r2", "hello"), repository.state)
        assertEquals(listOf("r1", "r2"), api.polledIds)
    }

    @Test
    fun `polling stops at its limit and keeps the remote id`() = runTest {
        val repository = repositoryWith(Processing("r1", 0))
        val api = FakeTranscriptionApi(onStatus = { inProgress })

        engine(repository, api, maxPolls = 3).sync(MEMO_ID)

        assertEquals(Failed(SyncError.PollingExhausted, 0, "r1"), repository.state)
        assertEquals(3, api.polledIds.size)
    }

    @Test
    fun `cancelled upload is not a failure and the next sync finishes the memo`() = runTest {
        val repository = repositoryWith(Queued())
        val api = FakeTranscriptionApi(
            onUpload = { call -> if (call == 1) awaitCancellation() else Success("r1") },
            onStatus = { completed },
        )

        val firstRun = launch { engine(repository, api).sync(MEMO_ID) }
        runCurrent()
        firstRun.cancelAndJoin()
        assertEquals(Uploading(0), repository.state)

        engine(repository, api).sync(MEMO_ID)

        assertEquals(
            listOf(
                Uploading(0), Queued(0), Uploading(0),
                Processing("r1", 0), Transcribed("r1", "hello"),
            ),
            repository.savedStates,
        )
    }

    private fun engine(
        repository: MemoRepository,
        api: TranscriptionApi,
        maxPolls: Int = 60,
    ) = MemoSyncEngine(
        repository = repository,
        api = api,
        retryPolicy = RetryPolicy(random = { 1.0 }),
        maxPolls = maxPolls,
    )

    private fun repositoryWith(state: MemoState) = FakeMemoRepository(
        Memo(MEMO_ID, "Test memo", "/memo.m4a", createdAtMillis = 0, durationMillis = 1_000, state = state),
    )

    private companion object {
        const val MEMO_ID = "memo-1"
    }
}
