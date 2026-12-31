package com.bliro.personalassistantchallenge.data.local

import androidx.room.withTransaction
import com.bliro.personalassistantchallenge.domain.Memo
import com.bliro.personalassistantchallenge.domain.MemoEvent
import com.bliro.personalassistantchallenge.domain.MemoRepository
import com.bliro.personalassistantchallenge.domain.MemoStateMachine
import com.bliro.personalassistantchallenge.domain.TransitionResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomMemoRepository(
    private val database: MemoDatabase,
    private val stateMachine: MemoStateMachine,
) : MemoRepository {

    private val dao = database.memoDao()

    override fun observeAll(): Flow<List<Memo>> =
        dao.observeAll().map { rows -> rows.map(MemoEntity::toDomain) }

    override suspend fun add(memo: Memo) = dao.insert(memo.toEntity())

    override suspend fun get(id: String): Memo? = dao.get(id)?.toDomain()

    override suspend fun unfinishedIds(): List<String> =
        dao.idsNotIn(listOf(StoredState.TRANSCRIBED, StoredState.FAILED))

    /**
     * Read, decide and write share one transaction, so two callers cannot both act on the
     * same old state, and the new state and its remoteId are saved together or not at all.
     */
    override suspend fun apply(id: String, event: MemoEvent): TransitionResult? =
        database.withTransaction {
            val memo = dao.get(id)?.toDomain() ?: return@withTransaction null
            val result = stateMachine.transition(memo.state, event)
            if (result is TransitionResult.Applied) {
                dao.update(memo.copy(state = result.state).toEntity())
            }
            result
        }
}
