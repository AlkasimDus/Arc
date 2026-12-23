package com.arc.app.feature.chat.data

import com.arc.app.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.storage.StorageRestException
import io.github.jan.supabase.storage.storage
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

/**
 * Production [VoiceStorageGateway] over supabase-kt 3.9.0 (pinned API facts,
 * A1 §3): `exists` (:292), plain `upload` with default `upsert = false`
 * (`UploadOptionBuilder.upsert` default false — `x-upsert` is never sent),
 * `downloadAuthenticated` (:228). HTTP 409 / `ResourceAlreadyExists` is
 * mapped to [VoiceUploadConflict] for the design §5 re-check path.
 *
 * No UPDATE/DELETE/overwrite call exists in this adapter — governance rules
 * 2–3 hold by construction.
 */
class SupabaseVoiceStorage(private val supabase: SupabaseClient) : VoiceStorageGateway {

    private val bucket get() = supabase.storage.from(BUCKET)

    override suspend fun exists(path: String): Boolean = bucket.exists(path)

    override suspend fun upload(path: String, bytes: ByteArray) {
        try {
            bucket.upload(path, bytes) {
                contentType = ContentType.Audio.MP4
                upsert = false
            }
        } catch (e: StorageRestException) {
            if (e.statusCode == 409 || e.code == "ResourceAlreadyExists") {
                throw VoiceUploadConflict()
            }
            throw e
        }
    }

    override suspend fun download(path: String): ByteArray = bucket.downloadAuthenticated(path)

    override suspend fun cleanupUncommitted(path: String) {
        val token = supabase.auth.currentSessionOrNull()?.accessToken
            ?: throw IOException("No authenticated session for orphan cleanup")
        val client = HttpClient(OkHttp)
        try {
            val response = client.post("${BuildConfig.SUPABASE_URL.trimEnd('/')}/functions/v1/chat-audio-cleanup") {
                header(HttpHeaders.Authorization, "Bearer $token")
                header("apikey", BuildConfig.SUPABASE_ANON_KEY)
                contentType(ContentType.Application.Json)
                setBody(Json.encodeToString(CleanupRequest.serializer(), CleanupRequest(path)))
            }
            if (!response.status.value.let { it in 200..299 }) {
                throw IOException("Authorized audio cleanup failed (${response.status.value}): ${response.bodyAsText()}")
            }
        } finally {
            client.close()
        }
    }

    @Serializable
    private data class CleanupRequest(val path: String)

    companion object {
        const val BUCKET = "chat-audio"
    }
}
