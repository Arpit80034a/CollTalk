package com.example.ui.theme

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.appearanceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "colltalk_appearance_prefs"
)

object ThemePreferences {
    private val KEY_THEME_MODE = stringPreferencesKey("app_theme_mode")

    fun observeThemeMode(context: Context): Flow<ThemeMode> {
        return context.applicationContext.appearanceDataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .map { prefs ->
                ThemeMode.fromStorageKey(prefs[KEY_THEME_MODE])
            }
    }

    suspend fun setThemeMode(context: Context, mode: ThemeMode) {
        context.applicationContext.appearanceDataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.storageKey
        }
    }
}
