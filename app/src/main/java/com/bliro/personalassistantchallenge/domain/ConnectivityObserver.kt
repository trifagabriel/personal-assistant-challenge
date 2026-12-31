package com.bliro.personalassistantchallenge.domain

import kotlinx.coroutines.flow.Flow

/** Only used to inform the user. Sync itself is held back by WorkManager's network constraint. */
interface ConnectivityObserver {
    /** Emits the current value at once, then every change. */
    val isOnline: Flow<Boolean>
}
