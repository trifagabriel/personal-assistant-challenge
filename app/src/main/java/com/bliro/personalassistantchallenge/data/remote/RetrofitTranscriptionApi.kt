package com.bliro.personalassistantchallenge.data.remote

import com.bliro.personalassistantchallenge.domain.ApiResult
import com.bliro.personalassistantchallenge.domain.Memo
import com.bliro.personalassistantchallenge.domain.RemoteStatus
import com.bliro.personalassistantchallenge.domain.SyncError
import com.bliro.personalassistantchallenge.domain.TranscriptionApi
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class RetrofitTranscriptionApi(
    private val service: UploadService,
    private val ioDispatcher: CoroutineDispatcher,
    private val onUnknownStatus: (String) -> Unit = {},
) : TranscriptionApi {

    override suspend fun upload(memo: Memo): ApiResult<String> = withContext(ioDispatcher) {
        val file = File(memo.filePath)
        if (!file.isFile) return@withContext ApiResult.Failure(SyncError.AudioFileMissing)

        val config = UploadConfig(
            clientId = memo.id,
            title = memo.title,
            createdAt = Instant.ofEpochMilli(memo.createdAtMillis).toString(),
            durationMillis = memo.durationMillis,
        )
        call {
            service.upload(
                // asRequestBody streams from disk, so a long recording is never held in memory.
                audio = MultipartBody.Part.createFormData(
                    "audio", "${memo.id}.m4a", file.asRequestBody(AUDIO_TYPE),
                ),
                config = MultipartBody.Part.createFormData(
                    "config", "config.json", json.encodeToString(config).toRequestBody(JSON_TYPE),
                ),
            ).uploadId
        }
    }

    override suspend fun status(remoteId: String): ApiResult<RemoteStatus> = call {
        val response = service.status(remoteId)
        when (response.status) {
            "completed" -> RemoteStatus.Completed(response.transcript.orEmpty())
            "failed" -> RemoteStatus.Failed
            "pending", "processing" -> RemoteStatus.InProgress
            else -> {
                // Keep polling. The engine's poll limit stops this from going on forever.
                onUnknownStatus(response.status)
                RemoteStatus.InProgress
            }
        }
    }

    /** Turns expected failures into values. Cancellation is not listed, so it passes through. */
    private suspend fun <T> call(block: suspend () -> T): ApiResult<T> = try {
        ApiResult.Success(block())
    } catch (e: HttpException) {
        ApiResult.Failure(SyncError.Http(e.code()))
    } catch (_: IOException) {
        ApiResult.Failure(SyncError.Network)
    } catch (_: SerializationException) {
        // A 2xx that is not our JSON, for example a wifi login page. No usable response.
        ApiResult.Failure(SyncError.Network)
    }

    companion object {
        /** The API document lists http, but Android blocks cleartext traffic and https works. */
        const val BASE_URL = "https://ios-challenge-backend-202501-production.up.railway.app/"

        private val AUDIO_TYPE = "audio/mp4".toMediaType()
        private val JSON_TYPE = "application/json".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }

        fun create(
            ioDispatcher: CoroutineDispatcher,
            baseUrl: String = BASE_URL,
            statusTimeoutMillis: Int = 10_000,
            onUnknownStatus: (String) -> Unit = {},
        ): RetrofitTranscriptionApi {
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                // The server takes 35 seconds to send a 504. For uploads we wait for that real answer.
                .readTimeout(45, TimeUnit.SECONDS)
                // A status check is cheap to repeat, and good answers take under 3 seconds.
                .addInterceptor { chain ->
                    val request = chain.request()
                    if (request.method == "GET") {
                        chain.withReadTimeout(statusTimeoutMillis, TimeUnit.MILLISECONDS).proceed(request)
                    } else {
                        chain.proceed(request)
                    }
                }
                // All retries belong to MemoSyncEngine, so OkHttp must not add hidden ones.
                .retryOnConnectionFailure(false)
                .build()
            val service = Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(client)
                .addConverterFactory(json.asConverterFactory(JSON_TYPE))
                .build()
                .create(UploadService::class.java)
            return RetrofitTranscriptionApi(service, ioDispatcher, onUnknownStatus)
        }
    }
}
