package com.arc.app.feature.chat.voice

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private val Context.voiceCleanupPreferences by preferencesDataStore(name = "voice_cleanup_journal")

/**
 * Durable pending-cleanup markers. Corrupt data is never interpreted as an empty
 * journal. The coordinator must keep voice admission closed until cleanup has
 * been verified and the corresponding marker is removed.
 */
@Singleton
class VoiceCleanupJournal internal constructor(private val preferences: DataStore<Preferences>) {
    @Inject constructor(@ApplicationContext context: Context) :
        this(context.applicationContext.voiceCleanupPreferences)

    suspend fun pendingAccounts(): Set<String> = decode(preferences.data.first()[KEY])

    suspend fun markPending(accountId: String) {
        require(isCanonicalUuid(accountId))
        preferences.edit { prefs ->
            val accounts = decode(prefs[KEY]) + accountId
            prefs[KEY] = encode(accounts)
        }
    }

    /** Only call after all local cleanup for this account has been verified. */
    suspend fun clearPending(accountId: String) {
        require(isCanonicalUuid(accountId))
        preferences.edit { prefs ->
            val accounts = decode(prefs[KEY]) - accountId
            // Keep a versioned record even when empty: an absent record means a
            // first run, not an unreadable or partially written record.
            prefs[KEY] = encode(accounts)
        }
    }

    private fun encode(accounts: Set<String>): String =
        (listOf(VERSION) + accounts.sorted()).joinToString("\n")

    private fun decode(raw: String?): Set<String> {
        if (raw == null) return emptySet()
        val lines = raw.split('\n')
        if (lines.firstOrNull() != VERSION) throw IOException("Invalid voice cleanup journal version")
        val accounts = lines.drop(1)
        if (accounts.any { !isCanonicalUuid(it) } || accounts.distinct().size != accounts.size ||
            accounts != accounts.sorted()) throw IOException("Invalid voice cleanup journal entries")
        return accounts.toSet()
    }

    private fun isCanonicalUuid(value: String): Boolean = try {
        UUID.fromString(value).toString() == value
    } catch (_: IllegalArgumentException) { false }

    internal companion object {
        val KEY = stringPreferencesKey("pending_accounts")
        private const val VERSION = "voice-cleanup-v1"
    }
}
