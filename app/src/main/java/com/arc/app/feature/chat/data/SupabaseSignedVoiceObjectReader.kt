package com.arc.app.feature.chat.data

import com.arc.app.BuildConfig
import com.arc.app.feature.chat.voice.VoiceObjectReadException
import com.arc.app.feature.chat.voice.VoiceObjectReadFailure
import com.arc.app.feature.chat.voice.VoiceObjectReader
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.io.IOException

/** Downloads voice objects only through an authenticated short-lived signed URL. */
class SupabaseSignedVoiceObjectReader(
    private val accessTokenProvider: suspend () -> String?,
    private val http: HttpClient,
    private val supabaseUrl: String = BuildConfig.SUPABASE_URL,
    private val anonKey: String = BuildConfig.SUPABASE_ANON_KEY,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : VoiceObjectReader {
    constructor(
        supabase: SupabaseClient,
        http: HttpClient,
    ) : this({ supabase.auth.currentSessionOrNull()?.accessToken }, http)

    override suspend fun download(path: String): ByteArray {
        val accessToken = accessTokenProvider()
            ?: throw VoiceObjectReadException(VoiceObjectReadFailure.UNAUTHENTICATED)
        val endpoint = "${supabaseUrl.trimEnd('/')}/functions/v1/chat-audio-signed-url"
        val signedUrl = requestSignedUrl(endpoint, path, accessToken)
        return downloadWithSingleRefresh(endpoint, path, accessToken, signedUrl)
    }

    private suspend fun requestSignedUrl(endpoint: String, path: String, token: String): String {
        val response = try {
            http.post(endpoint) {
                header(HttpHeaders.Authorization, "Bearer $token")
                header("apikey", anonKey)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(SignedUrlRequest.serializer(), SignedUrlRequest(path)))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            throw VoiceObjectReadException(VoiceObjectReadFailure.NETWORK_FAILURE, cause = e)
        }
        if (response.status.value != 200) {
            val reason = when (response.status.value) {
                401 -> VoiceObjectReadFailure.UNAUTHENTICATED
                404 -> VoiceObjectReadFailure.NOT_FOUND
                in 500..599 -> VoiceObjectReadFailure.NETWORK_FAILURE
                else -> VoiceObjectReadFailure.SIGNED_URL_FAILED
            }
            throw VoiceObjectReadException(reason, response.status.value, response.bodyAsText())
        }
        val payload = try {
            json.decodeFromString(SignedUrlResponse.serializer(), response.bodyAsText())
        } catch (e: Exception) {
            throw VoiceObjectReadException(VoiceObjectReadFailure.SIGNED_URL_FAILED, cause = e)
        }
        return payload.signedUrl.takeIf(String::isNotBlank)
            ?: throw VoiceObjectReadException(VoiceObjectReadFailure.SIGNED_URL_FAILED)
    }

    private suspend fun downloadWithSingleRefresh(
        endpoint: String,
        path: String,
        token: String,
        firstUrl: String,
    ): ByteArray {
        val first = fetch(firstUrl)
        if (first is FetchResult.Bytes) return first.value
        val failure = (first as FetchResult.Failed).value
        if (failure.reason != VoiceObjectReadFailure.SIGNED_URL_EXPIRED) {
            throw failure
        }
        val refreshed = requestSignedUrl(endpoint, path, token)
        return when (val retry = fetch(refreshed)) {
            is FetchResult.Bytes -> retry.value
            is FetchResult.Failed -> throw retry.value
        }
    }

    private suspend fun fetch(url: String): FetchResult = try {
        val response = http.get(url)
        val status = response.status.value
        if (status in 200..299) {
            FetchResult.Bytes(response.bodyAsBytes())
        } else {
            val detail = response.bodyAsText()
            val expired = status in setOf(401, 403, 410) ||
                (status == 400 && detail.contains("expired", ignoreCase = true))
            val reason = when {
                status == 404 -> VoiceObjectReadFailure.NOT_FOUND
                expired -> VoiceObjectReadFailure.SIGNED_URL_EXPIRED
                status in 500..599 -> VoiceObjectReadFailure.NETWORK_FAILURE
                else -> VoiceObjectReadFailure.DOWNLOAD_FAILED
            }
            FetchResult.Failed(VoiceObjectReadException(reason, status, detail))
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: IOException) {
        FetchResult.Failed(VoiceObjectReadException(VoiceObjectReadFailure.NETWORK_FAILURE, cause = e))
    } catch (e: Exception) {
        FetchResult.Failed(VoiceObjectReadException(VoiceObjectReadFailure.NETWORK_FAILURE, cause = e))
    }

    private sealed interface FetchResult {
        data class Bytes(val value: ByteArray) : FetchResult
        data class Failed(val value: VoiceObjectReadException) : FetchResult
    }

    @Serializable private data class SignedUrlRequest(val path: String)
    @Serializable private data class SignedUrlResponse(val signedUrl: String)
}

/** Singleton engine shared by the signed URL client. */
fun createVoiceHttpClient(): HttpClient = HttpClient(OkHttp)
