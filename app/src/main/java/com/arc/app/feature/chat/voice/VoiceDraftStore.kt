package com.arc.app.feature.chat.voice

import android.content.Context
import android.media.MediaMetadataRetriever
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

private val Context.voiceDraftPreferences by preferencesDataStore(name = "voice_drafts")

/** Local persistence metadata, not the C1 send/domain contract. */
data class LocalVoiceDraft(val file: File, val durationMs: Long, val peaks: List<Int>)

/** Save only finalized recordings. Unfinished recordings are never persisted as recoverable. */
class VoiceDraftStore internal constructor(
    private val preferences: DataStore<Preferences>,
    private val draftDirectory: File,
    private val measureDuration: (File) -> Long?,
) {
    constructor(context: Context) : this(
        context.applicationContext.voiceDraftPreferences,
        File(context.applicationContext.cacheDir, "voice-drafts"),
        ::mediaDuration,
    )

    private fun key(accountId: String, conversationId: String): Preferences.Key<String> {
        require(accountId.isNotBlank() && conversationId.isNotBlank())
        fun encode(s: String) = Base64.encodeToString(s.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val account = encode(accountId)
        return stringPreferencesKey("voice_${account.length}_${account}_${encode(conversationId)}")
    }

    private fun valid(draft: LocalVoiceDraft): Boolean = try {
        val file = draft.file.canonicalFile
        file.parentFile == draftDirectory.canonicalFile && file.extension == "m4a" &&
            file.isFile && file.length() in 1L..1_048_576L &&
            draft.durationMs in 1_000..60_000 && draft.peaks.size in 1..120 &&
            draft.peaks.all { it in 0..1000 } &&
            (measureDuration(file)?.let { it in 1_000..60_000 && kotlin.math.abs(it - draft.durationMs) <= 1_000 } == true)
    } catch (_: Exception) { false }

    suspend fun save(accountId: String, conversationId: String, draft: LocalVoiceDraft) {
        require(withContext(Dispatchers.IO) { valid(draft) }) { "Invalid finalized recording" }
        val json = JSONObject().put("file", draft.file.canonicalPath)
            .put("duration", draft.durationMs).put("peaks", JSONArray(draft.peaks)).toString()
        preferences.edit { it[key(accountId, conversationId)] = json }
    }

    suspend fun restore(accountId: String, conversationId: String): LocalVoiceDraft? {
        val key = key(accountId, conversationId)
        val raw = preferences.data.first()[key] ?: return null
        val draft = runCatching {
            val json = JSONObject(raw)
            val array = json.getJSONArray("peaks")
            require(array.length() in 1..120)
            LocalVoiceDraft(File(json.getString("file")), json.getLong("duration"),
                List(array.length()) { array.getInt(it) })
        }.getOrNull()
        if (draft != null && withContext(Dispatchers.IO) { valid(draft) }) return draft
        // Do not delete arbitrary paths from untrusted or corrupt metadata.
        preferences.edit { if (it[key] == raw) it.remove(key) }
        return null
    }

    suspend fun clear(accountId: String, conversationId: String) {
        preferences.edit { it.remove(key(accountId, conversationId)) }
    }

    /** Remove local draft metadata and both voice-only cache trees during sign-out.
     * This does not touch server objects or unrelated application cache entries.
     */
    suspend fun clearForLogout() {
        preferences.edit { it.clear() }
        withContext(Dispatchers.IO) {
            val root = checkNotNull(draftDirectory.parentFile).canonicalFile
            for (directory in listOf(draftDirectory, File(root, "chat-audio"))) {
                if (!directory.exists()) continue
                // Do not follow a replaced cache root to a location outside the app cache.
                if (directory.canonicalFile.parentFile != root) {
                    throw IOException("Voice cache is outside its expected directory")
                }
                fun removeTree(file: File) {
                    val expected = File(checkNotNull(file.parentFile).canonicalFile, file.name)
                    if (file.canonicalFile != expected) throw IOException("Voice cache contains a symbolic link")
                    if (file.isDirectory) {
                        val children = file.listFiles() ?: throw IOException("Could not read voice cache")
                        children.forEach(::removeTree)
                    }
                    if (!file.delete() && file.exists()) throw IOException("Could not remove voice cache")
                }
                removeTree(directory)
            }
        }
    }

    companion object {
        private fun mediaDuration(file: File): Long? {
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(file.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            } catch (_: Exception) { null }
            finally { retriever.release() }
        }
    }
}
