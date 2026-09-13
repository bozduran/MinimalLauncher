package com.example.minimallauncher.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.minimallauncher.ui.theme.DEFAULT_FONT_KEY
import com.example.minimallauncher.ui.theme.DEFAULT_THEME_KEY
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import java.io.IOException

/** The application-wide preferences store. Wired into [DataStoreSettingsRepository] by the factory. */
val Context.dataStore by preferencesDataStore(name = "launcher_settings")

/**
 * [SettingsRepository] persisted in a [DataStore].
 *
 * Takes the `DataStore` rather than a `Context` so tests can supply one backed by
 * a temporary file, and so the storage layer has no Android framework dependency
 * beyond the store itself.
 */
class DataStoreSettingsRepository(
    private val dataStore: DataStore<Preferences>,
    /**
     * Optional synchronous mirror of the theme key.
     *
     * DataStore is the source of truth, but it cannot be read during
     * `Activity.onCreate`, which is exactly when the launch window needs to know
     * whether to be light or dark.
     */
    private val launchThemeMirror: ((String) -> Unit)? = null,
    private val logger: AppLogger = NoOpAppLogger,
) : SettingsRepository {

    private object Keys {
        // Ordered list of favorite package names, newline-separated.
        val FAVORITES = stringPreferencesKey("favorites")
        val HIDDEN = stringSetPreferencesKey("hidden")
        val USE_24H = booleanPreferencesKey("use_24h")
        val THEME = stringPreferencesKey("theme")
        val FONT = stringPreferencesKey("font")
    }

    private val _readError = MutableStateFlow<Throwable?>(null)

    /**
     * Single source of truth for every preference flow.
     *
     * Without the `catch`, an IOException from a corrupt or unreadable store
     * cancels the `stateIn` upstream in the ViewModel, and the exposed StateFlow
     * keeps its initial value forever: the user silently sees (and writes to)
     * defaults, with no crash and no indication that anything is wrong.
     */
    private val preferences: Flow<Preferences> = dataStore.data
        .onEach {
            // Only worth a line when there was something to recover from; this runs
            // on every emission, i.e. after every settings write.
            if (_readError.value != null) logger.info(TAG, "settings store readable again")
            _readError.value = null
        }
        .catch { error ->
            if (error is IOException) {
                // Logged here as well as surfaced through `readError`, because this
                // is the only place that knows the store itself failed rather than a
                // single write.
                logger.record(TAG, error, "settings store unreadable; falling back to defaults")
                _readError.value = error
                emit(emptyPreferences())
            } else {
                throw error
            }
        }

    override val readError: Flow<Throwable?> = _readError.asStateFlow()

    override val favorites: Flow<List<String>> = preferences.map { prefs ->
        prefs[Keys.FAVORITES]?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
    }

    override val hidden: Flow<Set<String>> = preferences.map { it[Keys.HIDDEN] ?: emptySet() }

    override val use24h: Flow<Boolean> = preferences.map { it[Keys.USE_24H] ?: true }

    override val themeKey: Flow<String> =
        preferences.map { it[Keys.THEME] ?: DEFAULT_THEME_KEY }

    override val fontKey: Flow<String> =
        preferences.map { it[Keys.FONT] ?: DEFAULT_FONT_KEY }

    override suspend fun toggleFavorite(pkg: String) {
        dataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITES]
                ?.split("\n")?.filter { it.isNotBlank() }?.toMutableList()
                ?: mutableListOf()
            if (!current.remove(pkg)) current.add(pkg)
            prefs[Keys.FAVORITES] = current.joinToString("\n")
        }
    }

    override suspend fun toggleHidden(pkg: String) {
        dataStore.edit { prefs ->
            val current = (prefs[Keys.HIDDEN] ?: emptySet()).toMutableSet()
            if (!current.add(pkg)) current.remove(pkg)
            prefs[Keys.HIDDEN] = current
        }
    }

    override suspend fun setUse24h(value: Boolean) {
        dataStore.edit { it[Keys.USE_24H] = value }
    }

    override suspend fun setTheme(key: String) {
        dataStore.edit { it[Keys.THEME] = key }
        launchThemeMirror?.invoke(key)
    }

    override suspend fun setFont(key: String) {
        dataStore.edit { it[Keys.FONT] = key }
    }

    override suspend fun pruneMissing(installed: Set<String>) {
        require(installed.isNotEmpty()) {
            "refusing to prune every stored package against an empty installed set"
        }
        dataStore.edit { prefs ->
            val favorites = prefs[Keys.FAVORITES]
                ?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
            val hidden = prefs[Keys.HIDDEN] ?: emptySet()

            val keptFavorites = favorites.filter { it in installed }
            val keptHidden = hidden.filterTo(mutableSetOf()) { it in installed }

            if (keptFavorites.size != favorites.size) {
                prefs[Keys.FAVORITES] = keptFavorites.joinToString("\n")
            }
            if (keptHidden.size != hidden.size) {
                prefs[Keys.HIDDEN] = keptHidden
            }
        }
    }

    private companion object {
        const val TAG = "settings-store"
    }
}
