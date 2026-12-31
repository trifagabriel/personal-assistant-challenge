package com.bliro.personalassistantchallenge.data.audio

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import com.bliro.personalassistantchallenge.domain.AudioRecorder
import com.bliro.personalassistantchallenge.domain.Recording
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Records M4A/AAC with MediaRecorder.
 *
 * Audio goes to one temporary file and is renamed only when it is complete. If the app is
 * killed while recording, the unfinished file never becomes a memo and the next start replaces it.
 */
class MediaAudioRecorder(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher,
) : AudioRecorder {

    /** Keeps start and stop from overlapping. */
    private val mutex = Mutex()
    private val directory = File(context.filesDir, "recordings")
    private val tempFile = File(directory, "recording.tmp")
    private var recorder: MediaRecorder? = null
    private var startedAt = 0L

    override suspend fun start(): Boolean = locked {
        if (recorder != null) return@locked false
        directory.mkdirs()
        val newRecorder = createRecorder()
        try {
            newRecorder.configure()
            newRecorder.prepare()
            newRecorder.start()
            startedAt = SystemClock.elapsedRealtime()
            recorder = newRecorder
            true
        } catch (_: IOException) {
            newRecorder.release()
            false
        } catch (_: RuntimeException) {
            // MediaRecorder reports a busy microphone or a missing permission this way.
            newRecorder.release()
            false
        }
    }

    override suspend fun stop(): Recording? = locked {
        val current = recorder ?: return@locked null
        recorder = null
        val duration = SystemClock.elapsedRealtime() - startedAt
        val hasAudio = try {
            current.stop()
            true
        } catch (_: RuntimeException) {
            // Thrown when stop comes so soon after start that there is no audio yet.
            false
        } finally {
            current.release()
        }
        val target = File(directory, "${UUID.randomUUID()}.m4a")
        if (hasAudio && duration >= MIN_DURATION_MILLIS && tempFile.renameTo(target)) {
            Recording(target.path, duration)
        } else {
            tempFile.delete()
            null
        }
    }

    private suspend fun <T> locked(block: () -> T): T =
        withContext(ioDispatcher) { mutex.withLock { block() } }

    private fun createRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

    private fun MediaRecorder.configure() {
        setAudioSource(MediaRecorder.AudioSource.MIC)
        setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        setAudioSamplingRate(44_100)
        setAudioEncodingBitRate(96_000)
        setOutputFile(tempFile.path)
    }

    private companion object {
        const val MIN_DURATION_MILLIS = 500L
    }
}
