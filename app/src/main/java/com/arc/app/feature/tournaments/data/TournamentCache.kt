package com.arc.app.feature.tournaments.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import javax.inject.Qualifier

/** Account-scoped snapshots; tournament and season ids are never shared across users. */
interface TournamentCache {
    suspend fun read(key: String): String?
    suspend fun write(key: String, value: String)
    suspend fun remove(key: String)
    suspend fun clear(owner: String? = null)
}

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class TournamentPreferences

class DataStoreTournamentCache(private val store: DataStore<Preferences>) : TournamentCache {
    override suspend fun read(key: String): String? = store.data.first()[key(key)]
    override suspend fun write(key: String, value: String) { store.edit { it[key(key)] = value } }
    override suspend fun remove(key: String) { store.edit { it.remove(key(key)) } }
    override suspend fun clear(owner: String?) {
        store.edit { prefs ->
            val prefix = if (owner == null) PREFIX else "$PREFIX$owner:"
            prefs.asMap().keys.filter { it.name.startsWith(prefix) }.forEach { prefs.remove(it) }
        }
    }
    private fun key(key: String) = stringPreferencesKey("$PREFIX$key")
    private companion object { const val PREFIX = "tournaments:" }
}
