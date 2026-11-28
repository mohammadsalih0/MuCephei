package com.mucephei.app.ai

import android.content.Context

/**
 * The "answer length" and "tone of speech" prompts used by Haven's settings and by the first-run introduction.
 * Both write to the same preferences, so a choice made in the introduction shows up in Haven's settings.
 *
 * The keyword of each option (see Haven.kt) must appear in its prompt, and must not appear in any other
 * Haven style prompt, because Haven uses it to recognise a hand-edited guideline.
 */
object HavenStyle {
    const val LENGTH_CONCISE = "Keep answers concise and to the point."
    const val LENGTH_BALANCED = "Answer with moderate detail: the key points plus short explanations."
    const val LENGTH_COMPREHENSIVE = "Give comprehensive, thorough answers that cover the topic in depth."

    const val TONE_SCIENTIFIC = "Use a rigorous scientific, objective, and empirical tone."
    const val TONE_EMOTIONAL = "Use an empathetic, warm, and emotional tone."
    const val TONE_REFLECTIONAL = "Use a deep, thoughtful, and reflectional tone."

    private const val PREFS = "haven_ai_prefs"

    /** Saves the length and tone ("" clears one) and rebuilds the combined guideline exactly like Haven's settings do. */
    fun apply(context: Context, lengthPrompt: String, tonePrompt: String) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val format = p.getString("tweak_format", "") ?: ""
        val audience = p.getString("tweak_audience", "") ?: ""
        val focus = p.getString("tweak_focus", "") ?: ""
        val combined = listOf(lengthPrompt, tonePrompt, format, audience, focus)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        p.edit()
            .putString("tweak_word_count", lengthPrompt)
            .putString("tweak_tone", tonePrompt)
            .putString("guideline_prompt", combined)
            .apply()
    }
}
