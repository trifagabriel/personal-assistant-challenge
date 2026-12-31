package com.bliro.personalassistantchallenge.domain

data class Memo(
    /** Client generated UUID. Sent with every upload so the server could recognise duplicates. */
    val id: String,
    val title: String,
    val filePath: String,
    val createdAtMillis: Long,
    val durationMillis: Long,
    val state: MemoState = MemoState.Recorded,
)
