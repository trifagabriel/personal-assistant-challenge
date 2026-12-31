package com.bliro.personalassistantchallenge.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bliro.personalassistantchallenge.MemoApp

/**
 * Gives MemoSyncEngine a place to run in the background. It has no retry logic of its own.
 *
 * The result is always success, because the outcome of the sync is the memo state in Room.
 * If the network drops, WorkManager cancels this run and starts a new one when it is back.
 */
class MemoSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val memoId = inputData.getString(KEY_MEMO_ID) ?: return Result.failure()
        // WorkManager creates workers itself, so the engine is looked up here, not injected.
        val engine = (applicationContext as MemoApp).container.syncEngine
        engine.sync(memoId)
        return Result.success()
    }

    companion object {
        const val KEY_MEMO_ID = "memoId"
    }
}
