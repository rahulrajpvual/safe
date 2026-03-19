package com.safepocket

import kotlin.random.Random
import java.util.Locale

/**
 * Shared keys and helpers for trusted contact alert settings.
 */
object AlertPreferences {
    const val PREFS_NAME = "safepocket_prefs"

    const val KEY_OWNER_NAME = "owner_name"
    const val KEY_RELATION = "owner_relation"
    const val KEY_CONTACTS = "trusted_contacts"
    const val KEY_CONTACT1_NAME = "trusted_contact_1_name"
    const val KEY_CONTACT1_RELATION = "trusted_contact_1_relation"
    const val KEY_CONTACT1_NUMBER = "trusted_contact_1_number"
    const val KEY_CONTACT2_NAME = "trusted_contact_2_name"
    const val KEY_CONTACT2_RELATION = "trusted_contact_2_relation"
    const val KEY_CONTACT2_NUMBER = "trusted_contact_2_number"
    const val KEY_ACCESS_CODE = "trusted_access_code"
    const val KEY_COMMANDER_STATUS = "commander_status"
    const val KEY_TWILIO_SID = "twilio_account_sid"
    const val KEY_TWILIO_AUTH_TOKEN = "twilio_auth_token"
    const val KEY_TWILIO_FROM = "twilio_from_number"
    const val KEY_LANGUAGE_TAG = "language_tag"

    // Twilio server-side style configuration (not exposed in app UI).
    const val TWILIO_ACCOUNT_NAME = "your_twilio_account_name"
    const val TWILIO_ACCOUNT_SID_FIXED = "ACXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX"
    const val TWILIO_MESSAGES_URL = "https://api.twilio.com/2010-04-01/Accounts/$TWILIO_ACCOUNT_SID_FIXED/Messages.json"
    const val TWILIO_API_KEY_SID = "SKXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX"
    const val TWILIO_API_KEY_SECRET = "YOUR_TWILIO_API_KEY_SECRET"
    const val TWILIO_WHATSAPP_FROM_NUMBER = "+14155238886"
    const val TWILIO_WHATSAPP_TEMPLATE_SID = "HXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXXX"
    const val TWILIO_WHATSAPP_FALLBACK_TO = "+14155238886"

    // Groq LLM configuration for friendly intelligent alert narration.
    const val GROQ_API_URL = "https://api.groq.com/openai/v1/chat/completions"
    const val GROQ_API_KEY = "YOUR_GROQ_API_KEY"
    const val GROQ_MODEL_ID = "openai/gpt-oss-20b"

    // Supabase community safety broadcasting.
    const val SUPABASE_PROJECT_URL = "https://rbecntrptxdhukzqzttw.supabase.co"
    const val SUPABASE_ANON_KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InJiZWNudHJwdHhkaHVrenF6dHR3Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3NzM5NDkxNzcsImV4cCI6MjA4OTUyNTE3N30.Us_NYtjBTSZ65PQrt7_T4TI4motHlh9o3F0xmUM94WY"
    const val SUPABASE_COMMUNITY_TABLE = "community_incidents"
    const val SUPABASE_MOTION_SIGNATURE_TABLE = "motion_signatures"

    fun parseContactNumbers(raw: String): List<String> {
        return raw
            .split(',', ';', '\n')
            .map { sanitizeNumber(it) }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    fun sanitizeNumber(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) {
            return ""
        }

        val compact = trimmed.replace(Regex("[^0-9+]"), "")
        return when {
            compact.startsWith("00") -> "+" + compact.drop(2).filter { it.isDigit() }
            compact.startsWith("+") -> "+" + compact.drop(1).filter { it.isDigit() }
            else -> compact.filter { it.isDigit() }
        }
    }

    fun normalizeToE164(raw: String, countryIso: String = Locale.getDefault().country): String? {
        val clean = sanitizeNumber(raw)
        if (clean.isBlank()) {
            return null
        }

        if (clean.startsWith("+")) {
            val digits = clean.drop(1)
            return if (digits.length in 8..15 && !digits.startsWith("0")) {
                "+$digits"
            } else {
                null
            }
        }

        val digits = clean.filter { it.isDigit() }
        if (digits.length in 11..15) {
            return "+$digits"
        }

        if (digits.length == 10) {
            val dial = countryDialPrefix(countryIso)
            return if (dial.isNotBlank()) "$dial$digits" else null
        }

        return null
    }

    private fun countryDialPrefix(countryIso: String): String {
        return when (countryIso.uppercase(Locale.US)) {
            "US", "CA" -> "+1"
            "GB" -> "+44"
            "IN" -> "+91"
            "AU" -> "+61"
            "NZ" -> "+64"
            "DE" -> "+49"
            "FR" -> "+33"
            "ES" -> "+34"
            "IT" -> "+39"
            "IE" -> "+353"
            else -> ""
        }
    }

    fun normalizeAccessCode(raw: String): String? {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length == 7) digits else null
    }

    fun generateAccessCode(): String {
        return Random.nextInt(1_000_000, 10_000_000).toString()
    }
}
