package com.arc.app.feature.chat.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.storage.StorageRestException
import io.github.jan.supabase.storage.storage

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
            bucket.upload(path, bytes) // options default → upsert = false
        } catch (e: StorageRestException) {
            if (e.statusCode == 409 || e.code == "ResourceAlreadyExists") {
                throw VoiceUploadConflict()
            }
            throw e
        }
    }

    override suspend fun download(path: String): ByteArray = bucket.downloadAuthenticated(path)

    companion object {
        const val BUCKET = "chat-audio"
    }
}
