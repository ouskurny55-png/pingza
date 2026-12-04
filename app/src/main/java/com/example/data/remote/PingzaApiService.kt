package com.example.data.remote

import com.squareup.moshi.Moshi
import okhttp3.ConnectionPool
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface PingzaApiService {
    @GET("api/settings/branding")
    suspend fun getBranding(): BrandingDto

    @GET("api/settings/welcome-call")
    suspend fun getWelcomeCallConfig(): WelcomeCallConfigDto

    @GET("api/settings/sequences/{stage}")
    suspend fun getSequenceConfig(
        @Path("stage") stage: String
    ): SequenceConfigDto

    @GET("api/conversations/{sessionId}")
    suspend fun getConversation(
        @Path("sessionId") sessionId: String
    ): ConversationGetResponse

    @POST("api/conversations/{sessionId}/messages")
    suspend fun postMessage(
        @Path("sessionId") sessionId: String,
        @Body payload: PostMessageRequest
    ): PostMessageResponse

    @PATCH("api/conversations/{sessionId}/messages/{messageId}/status")
    suspend fun patchMessageStatus(
        @Path("sessionId") sessionId: String,
        @Path("messageId") messageId: String,
        @Body payload: StatusPatchRequest
    ): GenericOkResponse

    @POST("api/conversations/{sessionId}/stage")
    suspend fun postStage(
        @Path("sessionId") sessionId: String,
        @Body payload: Map<String, Boolean>
    ): PostMessageResponse

    @POST("api/conversations/{sessionId}/code")
    suspend fun submitCode(
        @Path("sessionId") sessionId: String,
        @Body payload: CodeSubmitRequest
    ): PostMessageResponse

    @POST("api/conversations/{sessionId}/calls")
    suspend fun logCall(
        @Path("sessionId") sessionId: String,
        @Body payload: LogCallRequest
    ): PostMessageResponse

    @POST("api/media/upload-chunk")
    suspend fun uploadMediaChunk(
        @Query("id") id: String,
        @Query("index") index: Int = 0,
        @Query("totalChunks") totalChunks: Int = 1,
        @Query("mimeType") mimeType: String,
        @Query("fileName") fileName: String,
        @Body body: RequestBody
    ): GenericOkResponse
}

object PingzaNetworkClient {

    fun create(): PingzaApiService {
        val headersInterceptor = Interceptor { chain ->
            val request = chain.request().newBuilder()
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .header("Pragma", "no-cache")
                .header("X-Pingza-Client", "android-app/1.0")
                .build()
            chain.proceed(request)
        }

        val client = OkHttpClient.Builder()
            .addInterceptor(headersInterceptor)
            .connectionPool(ConnectionPool(2, 30, TimeUnit.SECONDS))
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        val moshi = Moshi.Builder().build()

        return Retrofit.Builder()
            .baseUrl("https://pingza.xyz/")
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(PingzaApiService::class.java)
    }
}
