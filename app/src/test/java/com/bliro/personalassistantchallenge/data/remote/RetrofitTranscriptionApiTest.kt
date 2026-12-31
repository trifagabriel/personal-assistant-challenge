package com.bliro.personalassistantchallenge.data.remote

import com.bliro.personalassistantchallenge.domain.ApiResult
import com.bliro.personalassistantchallenge.domain.Memo
import com.bliro.personalassistantchallenge.domain.RemoteStatus
import com.bliro.personalassistantchallenge.domain.SyncError
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Runs the real Retrofit and OkHttp setup against a local server. */
class RetrofitTranscriptionApiTest {

    @get:Rule val server = MockWebServer()
    @get:Rule val folder = TemporaryFolder()

    private val unknownStatuses = mutableListOf<String>()
    private lateinit var api: RetrofitTranscriptionApi
    private lateinit var memo: Memo

    @Before
    fun setUp() {
        api = RetrofitTranscriptionApi.create(
            ioDispatcher = Dispatchers.IO,
            baseUrl = server.url("/").toString(),
            statusTimeoutMillis = 300,
            onUnknownStatus = unknownStatuses::add,
        )
        val audio = folder.newFile("memo.m4a").apply { writeText("fake audio") }
        memo = Memo("memo-1", "My title", audio.path, createdAtMillis = 0, durationMillis = 1_500)
    }

    @Test
    fun `upload sends audio with metadata and returns the remote id`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"uploadId":"r1","extra":true}"""))

        assertEquals(ApiResult.Success("r1"), api.upload(memo))

        val request = server.takeRequest()
        val body = request.body.readUtf8()
        assertEquals("POST /uploads HTTP/1.1", request.requestLine)
        assertTrue(body.contains("""name="audio"; filename="memo-1.m4a""""))
        assertTrue(body.contains("fake audio"))
        assertTrue(
            body.contains(
                """{"clientId":"memo-1","title":"My title","createdAt":"1970-01-01T00:00:00Z","durationMillis":1500}""",
            ),
        )
    }

    @Test
    fun `http errors keep their code`() = runBlocking {
        for (code in listOf(400, 503, 504)) {
            server.enqueue(MockResponse().setResponseCode(code))
            assertEquals(ApiResult.Failure(SyncError.Http(code)), api.upload(memo))
        }
    }

    @Test
    fun `dropped connection is a network error and is not silently retried`() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))

        assertEquals(ApiResult.Failure(SyncError.Network), api.upload(memo))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `success code with a body that is not our json is a network error`() = runBlocking {
        server.enqueue(MockResponse().setBody("<html>Please log in to the wifi</html>"))
        assertEquals(ApiResult.Failure(SyncError.Network), api.upload(memo))
    }

    @Test
    fun `missing audio file fails without calling the server`() = runBlocking {
        val result = api.upload(memo.copy(filePath = "/does/not/exist.m4a"))

        assertEquals(ApiResult.Failure(SyncError.AudioFileMissing), result)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `status values are mapped and an unknown one keeps polling`() = runBlocking {
        val expected = mapOf(
            """{"status":"completed","transcript":"hello"}""" to RemoteStatus.Completed("hello"),
            """{"status":"failed"}""" to RemoteStatus.Failed,
            """{"status":"queued"}""" to RemoteStatus.InProgress,
            """{"status":"processing","progress":40}""" to RemoteStatus.InProgress,
            """{"status":"brand_new"}""" to RemoteStatus.InProgress,
        )
        for ((body, status) in expected) {
            server.enqueue(MockResponse().setBody(body))
            assertEquals(ApiResult.Success(status), api.status("r1"))
        }
        assertEquals("/uploads/r1/status", server.takeRequest().path)
        assertEquals(listOf("brand_new"), unknownStatuses)
    }

    @Test
    fun `slow answer times out for status but not for upload`() = runBlocking {
        val slow = MockResponse().setHeadersDelay(900, TimeUnit.MILLISECONDS)
        server.enqueue(slow.clone().setBody("""{"uploadId":"r1"}"""))
        server.enqueue(slow.clone().setBody("""{"status":"completed"}"""))

        assertEquals(ApiResult.Success("r1"), api.upload(memo))
        assertEquals(ApiResult.Failure(SyncError.Network), api.status("r1"))
    }

    @Test
    fun `cancelling an upload is not reported as a failure`() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        var result: ApiResult<String>? = null

        val job = launch(Dispatchers.Default) { result = api.upload(memo) }
        assertNotNull("upload should have started", server.takeRequest(5, TimeUnit.SECONDS))
        job.cancelAndJoin()

        assertNull(result)
    }
}
