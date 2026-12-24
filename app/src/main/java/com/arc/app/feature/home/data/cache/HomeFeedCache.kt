package com.arc.app.feature.home.data.cache

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.arc.app.feature.home.domain.model.HomeFeed
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject

private val Context.homeFeedDataStore by preferencesDataStore(name = "arc_home_cache")

/**
 * Last-known home feed snapshot, keyed by `auth.uid()` so one account's feed
 * can never be shown to another. Only caller-safe domain fields are stored —
 * the same projections the `home_*` RPCs return. Evict on sign-out via
 * [evictAll] (or per-user via [evict]).
 */
interface HomeFeedCache {
    suspend fun read(userId: String): HomeFeed?
    suspend fun write(userId: String, feed: HomeFeed)
    suspend fun evict(userId: String)
    suspend fun evictAll()
}

class DataStoreHomeFeedCache @Inject constructor(
    @ApplicationContext private val context: Context,
) : HomeFeedCache {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun read(userId: String): HomeFeed? {
        val stored = context.homeFeedDataStore.data.first()[keyFor(userId)] as? String ?: return null
        return runCatching { json.decodeFromString<HomeFeed>(stored) }.getOrNull()
    }

    override suspend fun write(userId: String, feed: HomeFeed) {
        context.homeFeedDataStore.edit { preferences ->
            preferences[keyFor(userId)] = json.encodeToString(feed)
        }
    }

    override suspend fun evict(userId: String) {
        context.homeFeedDataStore.edit { preferences ->
            preferences.remove(keyFor(userId))
        }
    }

    override suspend fun evictAll() {
        context.homeFeedDataStore.edit { preferences ->
            preferences.keys.filter { it.name.startsWith(KEY_PREFIX) }.forEach { preferences.remove(it) }
        }
    }

    private fun keyFor(userId: String): Preferences.Key<String> =
        stringPreferencesKey("$KEY_PREFIX$userId")

    companion object {
        private const val KEY_PREFIX = "home_feed_"
    }
}
