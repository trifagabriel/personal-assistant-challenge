package com.bliro.personalassistantchallenge.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Flat database row. MemoState is spread over state, remoteId, attemptCount, transcript and lastError. */
@Entity(tableName = "memos")
data class MemoEntity(
    @PrimaryKey val id: String,
    val title: String,
    val filePath: String,
    val createdAtMillis: Long,
    val durationMillis: Long,
    val state: StoredState,
    val remoteId: String? = null,
    val attemptCount: Int = 0,
    val transcript: String? = null,
    val lastError: String? = null,
)

/** Room saves these by name. Renaming one needs a database migration. */
enum class StoredState { RECORDED, QUEUED, UPLOADING, PROCESSING, TRANSCRIBED, FAILED }
