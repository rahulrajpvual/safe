package com.safepocket

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

/**
 * Handles app language selection and persistence.
 */
object AppLanguageManager {

    data class LanguageOption(val label: String, val tag: String)

    val options = listOf(
        LanguageOption("English", "en"),
        LanguageOption("Hindi", "hi"),
        LanguageOption("Chinese (Simplified)", "zh-CN"),
        LanguageOption("Spanish", "es"),
        LanguageOption("Arabic", "ar"),
        LanguageOption("French", "fr")
    )

    fun applySavedLanguage(context: Context) {
        val prefs = context.getSharedPreferences(AlertPreferences.PREFS_NAME, Context.MODE_PRIVATE)
        val savedTag = prefs.getString(AlertPreferences.KEY_LANGUAGE_TAG, "en") ?: "en"
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(savedTag))
    }

    fun updateLanguage(context: Context, tag: String) {
        val prefs = context.getSharedPreferences(AlertPreferences.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(AlertPreferences.KEY_LANGUAGE_TAG, tag).apply()
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
    }

    fun selectedIndex(context: Context): Int {
        val prefs = context.getSharedPreferences(AlertPreferences.PREFS_NAME, Context.MODE_PRIVATE)
        val savedTag = prefs.getString(AlertPreferences.KEY_LANGUAGE_TAG, "en") ?: "en"
        val idx = options.indexOfFirst { it.tag == savedTag }
        return if (idx >= 0) idx else 0
    }
}
