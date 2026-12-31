package com.bliro.personalassistantchallenge.data.audio

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import com.bliro.personalassistantchallenge.domain.AudioRecorder
import com.bliro.personalassistantchallenge.domain.Recording
import com.bliro.personalassistantchallenge.domain.StopResult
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
 * Audio goes to a temporary file that is renamed only when it is complete, so an unfinished
 * file never becomes a memo. Temporary files of failed recordings are kept, not deleted,
 * because the audio in them may still be recoverable.
 */
class MediaAudioRecorder(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher,
) : AudioRecorder {

    /** Keeps start and stop from overlapping. */
    private val mutex = Mutex()
    private val directory = File(context.filesDir, "recordings")
    private var recorder: MediaRecorder? = null
    private var tempFile: File? = null
    private var startedAt = 0L

    override suspend fun start(): Boolean = locked {
        if (recorder != null) return@locked false
        directory.mkdirs()
        val newFile = File(directory, "${UUID.randomUUID()}.tmp")
        val newRecorder = createRecorder()
        try {
            newRecorder.configure(newFile)
            newRecorder.prepare()
            newRecorder.start()
            startedAt = SystemClock.elapsedRealtime()
            recorder = newRecorder
            tempFile = newFile
            true
        } catch (_: IOException) {
            newRecorder.release()
            newFile.delete()
            false
        } catch (_: RuntimeException) {
            // MediaRecorder reports a busy microphone or a missing permission this way.
            newRecorder.release()
            newFile.delete()
            false
        }
    }

    override suspend fun stop(): StopResult = locked {
        val current = recorder ?: return@locked StopResult.NothingRecorded
        val file = checkNotNull(tempFile)
        recorder = null
        tempFile = null
        val duration = SystemClock.elapsedRealtime() - startedAt
        val isComplete = try {
            current.stop()
            true
        } catch (_: RuntimeException) {
            // Either stop came so soon that there is no audio yet, or finishing the file failed.
            false
        } finally {
            current.release()
        }
        val target = File(directory, "${file.nameWithoutExtension}.m4a")
        when {
            duration < MIN_DURATION_MILLIS -> {
                file.delete()
                StopResult.NothingRecorded
            }
            isComplete && file.renameTo(target) -> StopResult.Completed(Recording(target.path, duration))
            else -> StopResult.Failed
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

    private fun MediaRecorder.configure(file: File) {
        setAudioSource(MediaRecorder.AudioSource.MIC)
        setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        setAudioSamplingRate(44_100)
        setAudioEncodingBitRate(96_000)
        setOutputFile(file.path)
    }

    private companion object {
        const val MIN_DURATION_MILLIS = 500L
    }
}
