package com.cyzer.cyzerpass

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "language_prefs")

object LanguageManager {
    private val LANGUAGE_KEY = stringPreferencesKey("app_language")

    const val LANGUAGE_DEFAULT = "en"
    const val LANGUAGE_PORTUGUESE = "pt"

    private const val CACHE_PREFS = "language_cache"
    private const val CACHE_KEY = "app_language"

    fun getLanguageFlow(context: Context): Flow<String> {
        return context.dataStore.data.map { preferences ->
            preferences[LANGUAGE_KEY] ?: LANGUAGE_DEFAULT
        }
    }

    /** Last applied language, readable without suspending on DataStore at cold start. */
    fun cachedLanguage(context: Context): String? =
        context.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE).getString(CACHE_KEY, null)

    fun cacheLanguage(context: Context, languageCode: String) {
        context.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(CACHE_KEY, languageCode)
            .apply()
    }

    suspend fun setLanguage(context: Context, languageCode: String) {
        context.dataStore.edit { preferences ->
            preferences[LANGUAGE_KEY] = languageCode
        }
        cacheLanguage(context, languageCode)
        // Apply the locale change
        val appLocale: LocaleListCompat = LocaleListCompat.forLanguageTags(languageCode)
        AppCompatDelegate.setApplicationLocales(appLocale)
    }

    fun applyLanguage(languageCode: String) {
        val appLocale: LocaleListCompat = LocaleListCompat.forLanguageTags(languageCode)
        AppCompatDelegate.setApplicationLocales(appLocale)
    }
}
