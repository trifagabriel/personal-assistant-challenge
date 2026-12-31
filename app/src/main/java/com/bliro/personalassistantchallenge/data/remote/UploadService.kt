package com.bliro.personalassistantchallenge.data.remote

import kotlinx.serialization.Serializable
import okhttp3.MultipartBody
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path

/** The HTTP contract. Nothing outside data/remote should see these types. */
interface UploadService {

    @Multipart
    @POST("uploads")
    suspend fun upload(
        @Part audio: MultipartBody.Part,
        @Part config: MultipartBody.Part,
    ): UploadResponse

    @GET("uploads/{id}/status")
    suspend fun status(@Path("id") id: String): StatusResponse
}

@Serializable
data class UploadResponse(val uploadId: String)

@Serializable
data class StatusResponse(val status: String, val transcript: String? = null)

/** Memo metadata, sent as the config part. */
@Serializable
data class UploadConfig(
    val clientId: String,
    val title: String,
    val createdAt: String,
    val durationMillis: Long,
)
