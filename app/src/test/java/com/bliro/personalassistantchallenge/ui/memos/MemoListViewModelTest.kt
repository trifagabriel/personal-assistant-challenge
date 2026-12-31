package com.bliro.personalassistantchallenge.ui.memos

import com.bliro.personalassistantchallenge.domain.FakeAudioRecorder
import com.bliro.personalassistantchallenge.domain.FakeConnectivityObserver
import com.bliro.personalassistantchallenge.domain.FakeMemoRepository
import com.bliro.personalassistantchallenge.domain.FakeSyncScheduler
import com.bliro.personalassistantchallenge.domain.Memo
import com.bliro.personalassistantchallenge.domain.MemoRecorder
import com.bliro.personalassistantchallenge.domain.MemoState
import com.bliro.personalassistantchallenge.domain.StopResult
import com.bliro.personalassistantchallenge.domain.SyncError
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MemoListViewModelTest {

    private val audioRecorder = FakeAudioRecorder()
    private val scheduler = FakeSyncScheduler()
    private val connectivity = FakeConnectivityObserver()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `recording is saved on stop and appears in the list`() = runTest {
        val viewModel = observedViewModel(FakeMemoRepository())

        viewModel.startRecording()
        assertTrue(viewModel.uiState.value.isRecording)
        viewModel.stopRecording()

        val state = viewModel.uiState.value
        assertFalse(state.isRecording)
        assertEquals(listOf(MemoState.Queued()), state.memos.map { it.state })
        assertEquals(state.memos.map { it.id }, scheduler.scheduled)
    }

    @Test
    fun `stop without a recording does nothing`() = runTest {
        val viewModel = observedViewModel(FakeMemoRepository())

        viewModel.stopRecording()

        assertEquals(MemoListUiState(), viewModel.uiState.value)
    }

    @Test
    fun `problems are shown as state and cleared by the next recording`() = runTest {
        val viewModel = observedViewModel(FakeMemoRepository())

        audioRecorder.canStart = false
        viewModel.startRecording()
        assertEquals(MemoListUiState(notice = Notice.COULD_NOT_START), viewModel.uiState.value)

        audioRecorder.canStart = true
        audioRecorder.stopResult = StopResult.NothingRecorded
        viewModel.startRecording()
        assertEquals(MemoListUiState(isRecording = true), viewModel.uiState.value)
        viewModel.stopRecording()
        assertEquals(MemoListUiState(notice = Notice.NOTHING_RECORDED), viewModel.uiState.value)

        audioRecorder.stopResult = StopResult.Failed
        viewModel.startRecording()
        viewModel.stopRecording()
        assertEquals(MemoListUiState(notice = Notice.COULD_NOT_SAVE), viewModel.uiState.value)
    }

    @Test
    fun `retry requeues and schedules a memo that can be retried`() = runTest {
        val repository = repositoryWith(MemoState.Failed(SyncError.Http(503), 5))

        observedViewModel(repository).retry("id-1")

        assertEquals(MemoState.Queued(), repository.state)
        assertEquals(listOf("id-1"), scheduler.scheduledAfterCurrentRun)
    }

    @Test
    fun `retry of a terminal failure changes nothing`() = runTest {
        val failed = MemoState.Failed(SyncError.Http(400), 1)
        val repository = repositoryWith(failed)

        observedViewModel(repository).retry("id-1")

        assertEquals(failed, repository.state)
        assertTrue(scheduler.scheduledAfterCurrentRun.isEmpty())
    }

    @Test
    fun `losing and regaining the connection updates the state`() = runTest {
        val viewModel = observedViewModel(FakeMemoRepository())
        assertFalse(viewModel.uiState.value.isOffline)

        connectivity.isOnline.value = false
        assertTrue(viewModel.uiState.value.isOffline)

        connectivity.isOnline.value = true
        assertFalse(viewModel.uiState.value.isOffline)
    }

    @Test
    fun `closing the screen while the recorder is starting still stops and saves`() = runTest {
        val started = CompletableDeferred<Unit>()
        val repository = FakeMemoRepository()
        // Starting the real recorder is a blocking call, so cancelling does not interrupt it.
        val slowRecorder = FakeAudioRecorder(onStart = { withContext(NonCancellable) { started.await() } })
        val viewModel = observedViewModel(repository, slowRecorder)

        viewModel.startRecording()
        viewModel.stopRecording()
        viewModel.viewModelScope.cancel()
        started.complete(Unit)

        assertEquals(MemoState.Queued(), repository.state)
    }

    private fun repositoryWith(state: MemoState) =
        FakeMemoRepository(Memo("id-1", "Title", "/a.m4a", 0, 1_500, state))

    /** WhileSubscribed only updates while someone is collecting, so the test collects like the UI does. */
    private fun TestScope.observedViewModel(
        repository: FakeMemoRepository,
        recorder: FakeAudioRecorder = audioRecorder,
    ): MemoListViewModel {
        val viewModel = MemoListViewModel(
            repository = repository,
            memoRecorder = MemoRecorder(recorder, repository, scheduler),
            syncScheduler = scheduler,
            connectivityObserver = connectivity,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        return viewModel
    }
}
