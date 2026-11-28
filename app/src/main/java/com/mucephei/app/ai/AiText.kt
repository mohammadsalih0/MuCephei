package com.mucephei.app.ai

/** Small helpers for cleaning what a model returns. */
object AiText {
    private val THINK = Regex("(?s)<think>.*?</think>")

    /**
     * Removes a reasoning model's <think> section. While [streaming], an unfinished section is hidden too, so the
     * reader never sees the model's scratch work scroll by.
     */
    fun stripThink(text: String, streaming: Boolean = false): String {
        var t = text
        // Some templates only emit the closing tag.
        if (t.contains("</think>") && !t.contains("<think>")) t = t.substringAfterLast("</think>")
        t = THINK.replace(t, "")
        val open = t.indexOf("<think>")
        if (open >= 0) t = t.substring(0, open)
        return if (streaming) t.trimStart() else t.trim()
    }

    /** Engines report failures as a normal answer that starts with one of these. */
    fun isError(text: String): Boolean =
        text.startsWith("Error:") || text.startsWith("Error while generating") || text.startsWith("خطأ")
}
