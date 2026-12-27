package com.arc.app.feature.home.data.cache

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arc.app.feature.home.domain.model.HomeFeed
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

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

@Singleton
class DataStoreHomeFeedCache @Inject constructor(
    private val preferences: DataStore<Preferences>,
) : HomeFeedCache {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun read(userId: String): HomeFeed? {
        val stored = preferences.data.first()[keyFor(userId)] as? String ?: return null
        return runCatching {
            json.decodeFromString(HomeFeed.serializer(), stored)
        }.getOrNull()
    }

    override suspend fun write(userId: String, feed: HomeFeed) {
        preferences.edit { prefs ->
            prefs[keyFor(userId)] = json.encodeToString(HomeFeed.serializer(), feed)
            val index = readIndex(prefs)
            if (userId !in index) {
                prefs[INDEX_KEY] = (index + userId).joinToString(INDEX_SEPARATOR)
            }
        }
    }

    override suspend fun evict(userId: String) {
        preferences.edit { prefs ->
            prefs.remove(keyFor(userId))
            val index = readIndex(prefs)
            if (userId in index) {
                prefs[INDEX_KEY] = (index - userId).joinToString(INDEX_SEPARATOR)
            }
        }
    }

    override suspend fun evictAll() {
        preferences.edit { prefs ->
            readIndex(prefs).forEach { prefs.remove(keyFor(it)) }
            prefs.remove(INDEX_KEY)
        }
    }

    private fun keyFor(userId: String): Preferences.Key<String> =
        stringPreferencesKey("$KEY_PREFIX$userId")

    /** User ids with a cached snapshot, stored as one comma-joined value. */
    private fun readIndex(prefs: Preferences): Set<String> =
        (prefs[INDEX_KEY] as? String)
            ?.split(INDEX_SEPARATOR)
            ?.filter { it.isNotBlank() }
            ?.toSet()
            .orEmpty()

    companion object {
        private const val KEY_PREFIX = "home_feed_"
        private const val INDEX_SEPARATOR = ","
        private val INDEX_KEY: Preferences.Key<String> = stringPreferencesKey("home_feed_index")
    }
}
