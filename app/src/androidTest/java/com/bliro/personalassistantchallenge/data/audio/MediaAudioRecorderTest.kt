package com.bliro.personalassistantchallenge.data.audio

import android.Manifest
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bliro.personalassistantchallenge.domain.StopResult
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaAudioRecorderTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val recorder = MediaAudioRecorder(context, Dispatchers.IO)

    @Before
    fun grantMicrophone() {
        instrumentation.uiAutomation
            .grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)
    }

    @Test
    fun recordsAPlayableM4aFile() = runBlocking {
        assertTrue(recorder.start())
        assertFalse("a second start must be refused", recorder.start())
        delay(1_500)
        val recording = (recorder.stop() as StopResult.Completed).recording

        val metadata = MediaMetadataRetriever().apply { setDataSource(recording.filePath) }
        assertEquals("audio/mp4", metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE))
        val fileDuration = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
        assertEquals(fileDuration.toDouble(), recording.durationMillis.toDouble(), 500.0)
        assertTrue(File(recording.filePath).delete())
    }

    @Test
    fun tooShortRecordingLeavesNothingBehind() = runBlocking {
        val directory = File(context.filesDir, "recordings")
        val before = directory.list().orEmpty().toSet()

        assertTrue(recorder.start())
        assertEquals(StopResult.NothingRecorded, recorder.stop())

        assertEquals(before, directory.list().orEmpty().toSet())
        assertEquals("stop without start does nothing", StopResult.NothingRecorded, recorder.stop())
    }
}
