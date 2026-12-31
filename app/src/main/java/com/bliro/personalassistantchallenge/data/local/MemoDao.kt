package com.bliro.personalassistantchallenge.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoDao {
    @Query("SELECT * FROM memos ORDER BY createdAtMillis DESC")
    fun observeAll(): Flow<List<MemoEntity>>

    @Query("SELECT * FROM memos WHERE id = :id")
    suspend fun get(id: String): MemoEntity?

    @Query("SELECT id FROM memos WHERE state NOT IN (:finalStates) ORDER BY createdAtMillis")
    suspend fun idsNotIn(finalStates: List<StoredState>): List<String>

    @Insert
    suspend fun insert(memo: MemoEntity)

    @Update
    suspend fun update(memo: MemoEntity)
}
