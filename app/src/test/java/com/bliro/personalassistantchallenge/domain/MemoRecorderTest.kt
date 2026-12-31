package com.bliro.personalassistantchallenge.domain

import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MemoRecorderTest {

    private val repository = FakeMemoRepository()
    private val scheduler = FakeSyncScheduler()
    private val completed = StopResult.Completed(Recording("/a.m4a", 1_500))

    @Test
    fun `finished recording is saved, queued and scheduled`() = runTest {
        assertEquals(SaveResult.SAVED, recorder { completed }.stopAndSave())

        assertEquals(
            Memo("id-1", "Memo 1970-01-01 00:00", "/a.m4a", 0, 1_500, MemoState.Queued()),
            repository.get("id-1"),
        )
        assertEquals(listOf(MemoState.Recorded, MemoState.Queued()), repository.savedStates)
        assertEquals(listOf("id-1"), scheduler.scheduled)
    }

    @Test
    fun `nothing is saved when there is no usable audio`() = runTest {
        assertEquals(SaveResult.NOTHING_RECORDED, recorder { StopResult.NothingRecorded }.stopAndSave())
        assertEquals(SaveResult.FAILED, recorder { StopResult.Failed }.stopAndSave())

        assertTrue(repository.savedStates.isEmpty())
        assertTrue(scheduler.scheduled.isEmpty())
    }

    @Test
    fun `recording is still saved when the caller is cancelled`() = runTest {
        val recorder = recorder {
            delay(100)
            completed
        }

        val job = launch { recorder.stopAndSave() }
        runCurrent()
        job.cancelAndJoin()

        assertEquals(MemoState.Queued(), repository.state)
        assertEquals(listOf("id-1"), scheduler.scheduled)
    }

    private fun recorder(onStop: suspend () -> StopResult) = MemoRecorder(
        audioRecorder = object : AudioRecorder {
            override suspend fun start() = true
            override suspend fun stop() = onStop()
        },
        repository = repository,
        syncScheduler = scheduler,
        nowMillis = { 0 },
        newId = { "id-1" },
        zone = { ZoneOffset.UTC },
    )
}
