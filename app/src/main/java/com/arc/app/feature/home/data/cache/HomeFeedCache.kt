package com.arc.app.feature.home.data.cache

import com.arc.app.feature.home.domain.model.HomeFeed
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
class DataStoreHomeFeedCache @Inject constructor() : HomeFeedCache {

    private val store = mutableMapOf<String, HomeFeed>()

    override suspend fun read(userId: String): HomeFeed? = store[userId]

    override suspend fun write(userId: String, feed: HomeFeed) {
        store[userId] = feed
    }

    override suspend fun evict(userId: String) {
        store.remove(userId)
    }

    override suspend fun evictAll() {
        store.clear()
    }
}
