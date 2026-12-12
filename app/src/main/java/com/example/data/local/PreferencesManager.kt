package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studyPrefsDataStore by preferencesDataStore(name = "studysathi_prefs")

enum class AppLanguage(val shortLabel: String) {
    ENGLISH("EN"),
    HINGLISH("Hinglish"),
    HINDI("हिंदी")
}

enum class PreferredStudyTime(val apiValue: String) {
    MORNING("Morning"),
    AFTERNOON("Afternoon"),
    EVENING("Evening"),
    NIGHT("Night")
}

data class UserStudyPreferences(
    val language: AppLanguage = AppLanguage.HINGLISH,
    val dailyHours: Int = 4,
    val preferredTime: PreferredStudyTime = PreferredStudyTime.MORNING,
    val examDate: String = "",
    val isDarkMode: Boolean = false
)

class PreferencesManager(private val context: Context) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("language_mode")
        val DAILY_HOURS = intPreferencesKey("daily_hours")
        val PREFERRED_TIME = stringPreferencesKey("preferred_time")
        val EXAM_DATE = stringPreferencesKey("exam_date")
        val IS_DARK_MODE = booleanPreferencesKey("is_dark_mode")
    }

    val preferencesFlow: Flow<UserStudyPreferences> = context.studyPrefsDataStore.data.map { prefs ->
        val lang = prefs[Keys.LANGUAGE]?.let { name ->
            AppLanguage.entries.firstOrNull { it.name == name }
        } ?: AppLanguage.HINGLISH

        val time = prefs[Keys.PREFERRED_TIME]?.let { name ->
            PreferredStudyTime.entries.firstOrNull { it.name == name }
        } ?: PreferredStudyTime.MORNING

        UserStudyPreferences(
            language = lang,
            dailyHours = prefs[Keys.DAILY_HOURS] ?: 4,
            preferredTime = time,
            examDate = prefs[Keys.EXAM_DATE] ?: "",
            isDarkMode = prefs[Keys.IS_DARK_MODE] ?: false
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.studyPrefsDataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.studyPrefsDataStore.edit { it[Keys.IS_DARK_MODE] = enabled }
    }

    suspend fun updatePlanInputs(
        dailyHours: Int,
        preferredTime: PreferredStudyTime,
        examDate: String
    ) {
        context.studyPrefsDataStore.edit { prefs ->
            prefs[Keys.DAILY_HOURS] = dailyHours
            prefs[Keys.PREFERRED_TIME] = preferredTime.name
            prefs[Keys.EXAM_DATE] = examDate.trim()
        }
    }
}
