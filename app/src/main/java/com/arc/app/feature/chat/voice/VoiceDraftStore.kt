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
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import dagger.hilt.android.qualifiers.ApplicationContext

private val Context.voiceDraftPreferences by preferencesDataStore(name = "voice_drafts")

/** ViewModel-facing subset of the account-scoped local draft store. */
interface VoiceDraftRepository {
    fun createRecordingFile(accountId: String, conversationId: String, messageId: String): File
    suspend fun save(draft: VoiceDraftMetadata)
    suspend fun restore(accountId: String, conversationId: String): VoiceDraftMetadata?
    suspend fun clear(accountId: String, conversationId: String)
}

/** Persisted local recovery metadata; this is not the C1 queue handoff type. */
enum class VoiceDraftPhase { FINALIZED, ENQUEUE_PENDING, OUTCOME_UNCERTAIN }

data class VoiceDraftMetadata(
    val schemaVersion: Int = 1,
    val accountId: String,
    val conversationId: String,
    val messageId: String,
    val localPath: File,
    val startedAtMs: Long,
    val durationMs: Int,
    val peaks: List<Int>,
    val phase: VoiceDraftPhase = VoiceDraftPhase.FINALIZED,
)

/** Stores only finalized local metadata; queue integration is owned by C3. */
@Singleton
class VoiceDraftStore internal constructor(
    private val preferences: DataStore<Preferences>,
    private val draftDirectory: File,
    private val keyValidator: VoiceKeyValidator,
    private val measureDuration: (File) -> Long?,
) : VoiceDraftRepository {
    @Inject constructor(@ApplicationContext context: Context, keyValidator: VoiceKeyValidator) : this(
        context.applicationContext.voiceDraftPreferences,
        File(context.applicationContext.cacheDir, "voice-drafts"),
        keyValidator,
        ::mediaDuration,
    )

    private fun canonicalUuid(value: String): Boolean =
        try { UUID.fromString(value).toString() == value } catch (_: IllegalArgumentException) { false }

    private fun encodeKeyPart(value: String): String = Base64.encodeToString(
        value.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
    )

    private fun accountKeyPrefix(accountId: String): String {
        require(canonicalUuid(accountId))
        val account = encodeKeyPart(accountId)
        return "voice_${account.length}_${account}_"
    }

    private fun key(accountId: String, conversationId: String): Preferences.Key<String> {
        require(canonicalUuid(conversationId))
        return stringPreferencesKey(accountKeyPrefix(accountId) + encodeKeyPart(conversationId))
    }

    /** Allocate the stable local recording path; the message ID is chosen before capture starts. */
    override fun createRecordingFile(accountId: String, conversationId: String, messageId: String): File {
        require(canonicalUuid(accountId) && canonicalUuid(conversationId) && canonicalUuid(messageId))
        require(keyValidator.isValid("$conversationId/$messageId.m4a"))
        val parent = checkNotNull(draftDirectory.parentFile).canonicalFile
        val expectedRoot = File(parent, draftDirectory.name)
        if (draftDirectory.canonicalFile != expectedRoot) throw IOException("Voice drafts root is outside its expected directory")
        fun ensureDirectory(directory: File) {
            val expected = File(checkNotNull(directory.parentFile).canonicalFile, directory.name)
            if (!directory.exists() && !directory.mkdirs() && !directory.isDirectory) {
                throw IOException("Could not create voice draft directory")
            }
            if (directory.canonicalFile != expected || !directory.isDirectory) {
                throw IOException("Voice draft path is not a private directory")
            }
        }
        ensureDirectory(draftDirectory)
        val accountDirectory = File(draftDirectory, accountId)
        ensureDirectory(accountDirectory)
        val conversationDirectory = File(accountDirectory, conversationId)
        ensureDirectory(conversationDirectory)
        val file = File(conversationDirectory, "$messageId.m4a")
        if (file.exists() || file.canonicalFile != File(conversationDirectory.canonicalFile, file.name)) {
            throw IOException("Voice draft path already exists or is unsafe")
        }
        return file
    }

    private fun valid(draft: VoiceDraftMetadata): Boolean = try {
        val root = draftDirectory.canonicalFile
        val expected = File(File(File(root, draft.accountId), draft.conversationId), "${draft.messageId}.m4a")
        val file = draft.localPath.canonicalFile
        draft.schemaVersion == 1 && canonicalUuid(draft.accountId) &&
            canonicalUuid(draft.conversationId) && canonicalUuid(draft.messageId) &&
            keyValidator.isValid("${draft.conversationId}/${draft.messageId}.m4a") &&
            // No path segment may redirect out of the expected private tree.
            expected.canonicalFile == expected && file == expected &&
            file.isFile && file.length() in 1L..1_048_576L && draft.startedAtMs > 0 &&
            draft.durationMs in 1_000..60_000 && draft.peaks.size in 1..120 &&
            draft.peaks.all { it in 0..1000 } &&
            (measureDuration(file)?.let { it in 1_000..60_000 && kotlin.math.abs(it - draft.durationMs) <= 1_000 } == true)
    } catch (_: Exception) { false }

    private fun encode(draft: VoiceDraftMetadata): String = JSONObject()
        .put("schemaVersion", draft.schemaVersion).put("accountId", draft.accountId)
        .put("conversationId", draft.conversationId).put("messageId", draft.messageId)
        .put("localPath", draft.localPath.canonicalPath).put("startedAtMs", draft.startedAtMs)
        .put("durationMs", draft.durationMs).put("peaks", JSONArray(draft.peaks))
        .put("phase", draft.phase.name).toString()

    private fun decode(raw: String): VoiceDraftMetadata = JSONObject(raw).let { json ->
        val array = json.getJSONArray("peaks")
        require(array.length() in 1..120)
        VoiceDraftMetadata(
            schemaVersion = json.getInt("schemaVersion"), accountId = json.getString("accountId"),
            conversationId = json.getString("conversationId"), messageId = json.getString("messageId"),
            localPath = File(json.getString("localPath")), startedAtMs = json.getLong("startedAtMs"),
            durationMs = json.getInt("durationMs"), peaks = List(array.length()) { array.getInt(it) },
            phase = VoiceDraftPhase.valueOf(json.getString("phase")),
        )
    }

    override suspend fun save(draft: VoiceDraftMetadata) {
        require(withContext(Dispatchers.IO) { valid(draft) }) { "Invalid finalized recording" }
        val encoded = encode(draft)
        val key = key(draft.accountId, draft.conversationId)
        preferences.edit { prefs ->
            val old = prefs[key]?.let(::decode)
            // Exactly one draft per account/conversation. A phase transition may
            // not mutate the stable ID, path, timestamps, duration or peaks.
            require(old == null || old.copy(phase = draft.phase) == draft) { "Draft identity or content changed" }
            prefs[key] = encoded
        }
    }

    override suspend fun restore(accountId: String, conversationId: String): VoiceDraftMetadata? {
        val key = key(accountId, conversationId)
        val raw = preferences.data.first()[key] ?: return null
        val draft = runCatching { decode(raw) }.getOrNull()
        if (draft != null && draft.accountId == accountId && draft.conversationId == conversationId &&
            withContext(Dispatchers.IO) { valid(draft) }) return draft
        // Metadata may be legacy/corrupt. Never follow its path for deletion.
        preferences.edit { if (it[key] == raw) it.remove(key) }
        return null
    }

    override suspend fun clear(accountId: String, conversationId: String) {
        preferences.edit { it.remove(key(accountId, conversationId)) }
    }

    /**
     * Account-scoped deletion for the lifecycle coordinator, after its writer/media
     * barrier has drained. This method does not itself provide that barrier.
     * Failures retain metadata and must leave the coordinator's marker in place.
     */
    internal suspend fun clearAccountAfterDrain(accountId: String) {
        val prefix = accountKeyPrefix(accountId)
        withContext(Dispatchers.IO) {
            val root = checkNotNull(draftDirectory.parentFile).canonicalFile
            val expectedDraftRoot = File(root, draftDirectory.name)
            if (draftDirectory.canonicalFile != expectedDraftRoot) {
                throw IOException("Voice drafts root is outside its expected directory")
            }
            val accountDir = File(expectedDraftRoot, accountId)
            fun removeTree(file: File) {
                val expected = File(checkNotNull(file.parentFile).canonicalFile, file.name)
                if (file.canonicalFile != expected) throw IOException("Voice drafts contain a symbolic link")
                if (!file.exists()) return
                if (file.isDirectory) {
                    val children = file.listFiles() ?: throw IOException("Could not read voice drafts")
                    children.forEach(::removeTree)
                }
                if (!file.delete() && file.exists()) throw IOException("Could not remove voice draft")
            }
            removeTree(accountDir)
        }
        preferences.edit { prefs ->
            prefs.asMap().keys.filter { it.name.startsWith(prefix) }
                .forEach { prefs.remove(it) }
        }
    }

    /**
     * Startup recovery for an unreadable journal. Called only before any voice
     * session is admitted, so no in-process recorder or download can own these
     * files. The cache tree is cleaned by VoicePlaybackCache separately.
     */
    internal suspend fun clearAllAfterStartup() {
        withContext(Dispatchers.IO) {
            val parent = checkNotNull(draftDirectory.parentFile).canonicalFile
            val expectedRoot = File(parent, draftDirectory.name)
            if (draftDirectory.canonicalFile != expectedRoot) {
                throw IOException("Voice drafts root is outside its expected directory")
            }
            fun removeTree(file: File) {
                val expected = File(checkNotNull(file.parentFile).canonicalFile, file.name)
                if (file.canonicalFile != expected) throw IOException("Voice drafts contain a symbolic link")
                if (!file.exists()) return
                if (file.isDirectory) {
                    val children = file.listFiles() ?: throw IOException("Could not read voice drafts")
                    children.forEach(::removeTree)
                }
                if (!file.delete() && file.exists()) throw IOException("Could not remove voice draft")
            }
            removeTree(draftDirectory)
        }
        preferences.edit { it.clear() }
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
