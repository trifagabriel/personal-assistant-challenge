package com.bliro.personalassistantchallenge.domain

interface SyncScheduler {
    /** Asks for the memo to be synced as soon as there is a network. Safe to call more than once. */
    fun schedule(memoId: String)

    /**
     * For a retry by the user. A run that is just finishing may still count as active,
     * so this one waits for it instead of being ignored.
     */
    fun scheduleAfterCurrentRun(memoId: String)
}
