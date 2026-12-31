package com.bliro.personalassistantchallenge

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import androidx.room.Room
import androidx.work.WorkManager
import com.bliro.personalassistantchallenge.data.audio.MediaAudioRecorder
import com.bliro.personalassistantchallenge.data.connectivity.AndroidConnectivityObserver
import com.bliro.personalassistantchallenge.data.local.MemoDatabase
import com.bliro.personalassistantchallenge.data.local.RoomMemoRepository
import com.bliro.personalassistantchallenge.data.remote.RetrofitTranscriptionApi
import com.bliro.personalassistantchallenge.data.sync.WorkManagerSyncScheduler
import com.bliro.personalassistantchallenge.domain.ConnectivityObserver
import com.bliro.personalassistantchallenge.domain.MemoRecorder
import com.bliro.personalassistantchallenge.domain.MemoRepository
import com.bliro.personalassistantchallenge.domain.MemoStateMachine
import com.bliro.personalassistantchallenge.domain.MemoSyncEngine
import com.bliro.personalassistantchallenge.domain.SyncScheduler
import kotlinx.coroutines.Dispatchers

/** Manual dependency injection. The only place that knows which class implements which interface. */
class AppContainer(context: Context) {

    val repository: MemoRepository = RoomMemoRepository(
        database = Room.databaseBuilder(context, MemoDatabase::class.java, "memos.db").build(),
        stateMachine = MemoStateMachine(),
    )

    val syncScheduler: SyncScheduler = WorkManagerSyncScheduler(WorkManager.getInstance(context))

    val connectivityObserver: ConnectivityObserver =
        AndroidConnectivityObserver(context.getSystemService(ConnectivityManager::class.java))

    val memoRecorder = MemoRecorder(
        audioRecorder = MediaAudioRecorder(context, Dispatchers.IO),
        repository = repository,
        syncScheduler = syncScheduler,
    )

    val syncEngine = MemoSyncEngine(
        repository = repository,
        api = RetrofitTranscriptionApi.create(
            ioDispatcher = Dispatchers.IO,
            onUnknownStatus = { Log.w("TranscriptionApi", "Unknown status from server: $it") },
        ),
    )
}
