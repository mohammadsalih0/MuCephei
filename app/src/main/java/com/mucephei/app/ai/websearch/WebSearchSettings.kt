package com.mucephei.app.ai.websearch

import android.content.Context

/**
 * The user's choices about web search. Off by default, with one switch per place it can be used.
 * The caller reads the switch at the moment it sends a question, so the UI needs no shared state.
 */
object WebSearchSettings {
    const val SCOPE_HAVEN = "haven"
    const val SCOPE_ASK_AI = "ask_ai"
    const val SCOPE_NOTE_ACTIONS = "note_actions"

    private const val PREFS = "web_search_prefs"
    private const val KEY_CONSENT = "consent_v1"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context, scope: String): Boolean =
        prefs(context).getBoolean("enabled_$scope", false)

    fun setEnabled(context: Context, scope: String, enabled: Boolean) {
        prefs(context).edit().putBoolean("enabled_$scope", enabled).apply()
    }

    /** True once the user has accepted that questions are sent to a search service. */
    fun hasConsent(context: Context): Boolean = prefs(context).getBoolean(KEY_CONSENT, false)

    fun giveConsent(context: Context) {
        prefs(context).edit().putBoolean(KEY_CONSENT, true).apply()
    }
}
