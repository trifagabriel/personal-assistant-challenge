package com.bliro.personalassistantchallenge

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MemoApp : Application() {

    lateinit var container: AppContainer
        private set

    /** Lives as long as the process, so it is never cancelled. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        rescheduleUnfinishedMemos()
    }

    /** Covers a crash between saving a memo and scheduling it. Already scheduled memos are left alone. */
    private fun rescheduleUnfinishedMemos() {
        appScope.launch {
            container.repository.unfinishedIds().forEach(container.syncScheduler::schedule)
        }
    }
}
