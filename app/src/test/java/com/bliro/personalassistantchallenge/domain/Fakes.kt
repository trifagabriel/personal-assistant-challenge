package com.bliro.personalassistantchallenge.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/** In memory repository for one memo that uses the real state machine and remembers every state it saved. */
class FakeMemoRepository(
    initialMemo: Memo? = null,
    private val machine: MemoStateMachine = MemoStateMachine(),
) : MemoRepository {

    private val memo = MutableStateFlow(initialMemo)
    val savedStates = mutableListOf<MemoState>()
    val state: MemoState get() = checkNotNull(memo.value).state

    override suspend fun get(id: String): Memo? = memo.value?.takeIf { it.id == id }

    override fun observeAll(): Flow<List<Memo>> = memo.map(::listOfNotNull)

    override suspend fun add(memo: Memo) {
        this.memo.value = memo
        savedStates += memo.state
    }

    override suspend fun unfinishedIds(): List<String> = error("Not used by these tests")

    override suspend fun apply(id: String, event: MemoEvent): TransitionResult? {
        val current = get(id) ?: return null
        val result = machine.transition(current.state, event)
        if (result is TransitionResult.Applied) {
            memo.value = current.copy(state = result.state)
            savedStates += result.state
        }
        return result
    }
}

/** Answers calls from a script, in order. A call without a scripted answer fails the test. */
class FakeTranscriptionApi(
    private val onUpload: suspend (call: Int) -> ApiResult<String> = { error("Unexpected upload") },
    private val onStatus: suspend (call: Int) -> ApiResult<RemoteStatus> = { error("Unexpected status call") },
) : TranscriptionApi {

    var uploadCalls = 0
        private set
    val polledIds = mutableListOf<String>()

    override suspend fun upload(memo: Memo): ApiResult<String> = onUpload(++uploadCalls)

    override suspend fun status(remoteId: String): ApiResult<RemoteStatus> {
        polledIds += remoteId
        return onStatus(polledIds.size)
    }
}

class FakeAudioRecorder(
    var canStart: Boolean = true,
    var stopResult: StopResult = StopResult.Completed(Recording("/a.m4a", 1_500)),
    private val onStart: suspend () -> Unit = {},
) : AudioRecorder {
    override suspend fun start(): Boolean {
        onStart()
        return canStart
    }

    override suspend fun stop(): StopResult = stopResult
}

class FakeSyncScheduler : SyncScheduler {
    val scheduled = mutableListOf<String>()
    val scheduledAfterCurrentRun = mutableListOf<String>()

    override fun schedule(memoId: String) {
        scheduled += memoId
    }

    override fun scheduleAfterCurrentRun(memoId: String) {
        scheduledAfterCurrentRun += memoId
    }
}

class FakeConnectivityObserver : ConnectivityObserver {
    override val isOnline = MutableStateFlow(true)
}
