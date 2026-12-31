package com.bliro.personalassistantchallenge.domain

import kotlinx.coroutines.flow.Flow

/** In memory repository for one memo that uses the real state machine and remembers every state it saved. */
class FakeMemoRepository(
    private var memo: Memo? = null,
    private val machine: MemoStateMachine = MemoStateMachine(),
) : MemoRepository {

    val savedStates = mutableListOf<MemoState>()
    val state: MemoState get() = checkNotNull(memo).state

    override suspend fun get(id: String): Memo? = memo?.takeIf { it.id == id }

    override fun observeAll(): Flow<List<Memo>> = error("Not used by these tests")

    override suspend fun add(memo: Memo) {
        this.memo = memo
        savedStates += memo.state
    }

    override suspend fun unfinishedIds(): List<String> = error("Not used by these tests")

    override suspend fun apply(id: String, event: MemoEvent): TransitionResult? {
        val current = get(id) ?: return null
        val result = machine.transition(current.state, event)
        if (result is TransitionResult.Applied) {
            memo = current.copy(state = result.state)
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
