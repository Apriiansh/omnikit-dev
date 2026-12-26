package dev.omnikit.feature.search.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.searchIndexDataStore: DataStore<Preferences> by preferencesDataStore(name = "omnikit_search_index")

interface SearchIndexMetadataStore {
    val metadata: Flow<SearchIndexMetadata>

    suspend fun current(): SearchIndexMetadata

    suspend fun update(transform: (SearchIndexMetadata) -> SearchIndexMetadata): SearchIndexMetadata
}

@Singleton
class DataStoreSearchIndexMetadataStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : SearchIndexMetadataStore {
        private val json = Json { ignoreUnknownKeys = true }

        override val metadata: Flow<SearchIndexMetadata> =
            context.searchIndexDataStore.data.map { prefs ->
                val raw = prefs[KEY_METADATA] ?: return@map SearchIndexMetadata()
                runCatching { json.decodeFromString<SearchIndexMetadata>(raw) }
                    .getOrDefault(SearchIndexMetadata())
            }

        override suspend fun current(): SearchIndexMetadata = metadata.first()

        override suspend fun update(transform: (SearchIndexMetadata) -> SearchIndexMetadata): SearchIndexMetadata {
            var updated = SearchIndexMetadata()
            context.searchIndexDataStore.edit { prefs ->
                val existing =
                    prefs[KEY_METADATA]?.let { raw ->
                        runCatching { json.decodeFromString<SearchIndexMetadata>(raw) }.getOrNull()
                    } ?: SearchIndexMetadata()
                updated = transform(existing)
                prefs[KEY_METADATA] = json.encodeToString(updated)
            }
            return updated
        }

        private companion object {
            val KEY_METADATA = stringPreferencesKey("search_index_metadata_v1")
        }
    }
