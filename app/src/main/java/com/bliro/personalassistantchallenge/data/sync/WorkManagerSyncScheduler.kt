package com.bliro.personalassistantchallenge.data.sync

import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.bliro.personalassistantchallenge.domain.SyncScheduler

/** Decides when sync may run. What happens during a sync is up to MemoSyncEngine. */
class WorkManagerSyncScheduler(private val workManager: WorkManager) : SyncScheduler {

    override fun schedule(memoId: String) {
        val request = OneTimeWorkRequestBuilder<MemoSyncWorker>()
            .setInputData(workDataOf(MemoSyncWorker.KEY_MEMO_ID to memoId))
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
            )
            .build()
        // One unique name per memo plus KEEP means a memo never has two syncs at the same time.
        workManager.enqueueUniqueWork("memo-sync-$memoId", ExistingWorkPolicy.KEEP, request)
    }
}
