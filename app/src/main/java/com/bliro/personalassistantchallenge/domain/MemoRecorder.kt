package com.bliro.personalassistantchallenge.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Records audio and turns the result into a saved memo that is handed to sync. */
class MemoRecorder(
    private val audioRecorder: AudioRecorder,
    private val repository: MemoRepository,
    private val syncScheduler: SyncScheduler,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    suspend fun start(): Boolean = audioRecorder.start()

    /**
     * Returns false if there was nothing to save. Not cancellable, because the user may be
     * closing the screen right now and the recording must still be saved.
     */
    suspend fun stopAndSave(): Boolean = withContext(NonCancellable) {
        val recording = audioRecorder.stop() ?: return@withContext false
        val now = nowMillis()
        val memo = Memo(
            id = newId(),
            title = "Memo " + TITLE_FORMAT.format(Instant.ofEpochMilli(now).atZone(zone())),
            filePath = recording.filePath,
            createdAtMillis = now,
            durationMillis = recording.durationMillis,
        )
        repository.add(memo)
        repository.apply(memo.id, MemoEvent.Enqueue)
        syncScheduler.schedule(memo.id)
        true
    }

    private companion object {
        val TITLE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    }
}
