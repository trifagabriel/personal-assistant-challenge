package com.bliro.personalassistantchallenge.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bliro.personalassistantchallenge.domain.Memo
import com.bliro.personalassistantchallenge.domain.MemoEvent
import com.bliro.personalassistantchallenge.domain.MemoState
import com.bliro.personalassistantchallenge.domain.MemoStateMachine
import com.bliro.personalassistantchallenge.domain.TransitionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on a device, because the transaction and the file on disk need real SQLite. */
@RunWith(AndroidJUnit4::class)
class RoomMemoRepositoryTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var database: MemoDatabase
    private lateinit var repository: RoomMemoRepository

    @Before
    fun setUp() {
        context.deleteDatabase(DB_NAME)
        open()
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun stateAndRemoteIdSurviveReopeningTheDatabase() = runBlocking {
        repository.add(memo("a", MemoState.Uploading(1)))
        repository.apply("a", MemoEvent.UploadSucceeded("r1"))

        database.close()
        open()

        assertEquals(MemoState.Processing("r1", 1), repository.get("a")?.state)
    }

    @Test
    fun onlyOneOfManySimultaneousCallersCanStartTheUpload() = runBlocking {
        repository.add(memo("a", MemoState.Queued()))

        val results = List(20) {
            async(Dispatchers.Default) { repository.apply("a", MemoEvent.UploadStarted) }
        }.awaitAll()

        assertEquals(1, results.count { it is TransitionResult.Applied })
        assertEquals(19, results.count { it is TransitionResult.Rejected })
        assertEquals(MemoState.Uploading(0), repository.get("a")?.state)
    }

    @Test
    fun listIsNewestFirstAndUnfinishedSkipsFinalStates() = runBlocking {
        repository.add(memo("old", MemoState.Processing("r1", 0), createdAt = 1))
        repository.add(memo("done", MemoState.Transcribed("r2", "hello"), createdAt = 2))
        repository.add(memo("new", MemoState.Recorded, createdAt = 3))

        assertEquals(listOf("new", "done", "old"), repository.observeAll().first().map { it.id })
        assertEquals(listOf("old", "new"), repository.unfinishedIds())
    }

    private fun open() {
        database = Room.databaseBuilder(context, MemoDatabase::class.java, DB_NAME).build()
        repository = RoomMemoRepository(database, MemoStateMachine())
    }

    private fun memo(id: String, state: MemoState, createdAt: Long = 0) =
        Memo(id, "Title", "/$id.m4a", createdAt, durationMillis = 1_000, state = state)

    private companion object {
        const val DB_NAME = "repository-test.db"
    }
}
