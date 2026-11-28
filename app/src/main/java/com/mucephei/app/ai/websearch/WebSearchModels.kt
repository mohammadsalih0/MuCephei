package com.mucephei.app.ai.websearch

/** One hit from a search provider. */
data class SearchResult(
    val title: String,
    val url: String,
    val snippet: String = "",
    /** Publisher / site name when the provider knows it. */
    val source: String = "",
    /** Publication time (epoch millis) when the provider reports one. */
    val publishedAt: Long? = null,
    /** False when [url] is a redirector that can't be read as an article (e.g. Google News links). */
    val fetchable: Boolean = true
)

/** The relevant sentences picked from one downloaded page. [resultIndex] points into [WebContext.results]. */
data class WebPageExcerpt(val resultIndex: Int, val text: String)

/** Everything the local model needs to know about what the web said. */
data class WebContext(
    val query: String,
    val provider: String,
    val results: List<SearchResult>,
    val excerpts: List<WebPageExcerpt>,
    val retrievedAt: Long,
    /** The context alone, for callers that write their own instructions around it. */
    val contextText: String,
    /** [contextText] followed by the standard "answer from this context" instruction. */
    val promptBlock: String,
    /** "Sources:" list to append to the displayed answer. */
    val sourcesFooter: String
)

sealed interface WebSearchOutcome {
    data class Success(val context: WebContext, val fromCache: Boolean = false) : WebSearchOutcome

    /** The web couldn't be used; the caller simply answers from the model's own knowledge. */
    data class Unavailable(val reason: Reason) : WebSearchOutcome {
        /** A short, honest note to show before the answer ("" = say nothing). */
        val userMessage: String
            get() = when (reason) {
                Reason.NO_QUERY -> ""
                Reason.OFFLINE ->
                    "You seem to be offline, so I couldn't check the web. This answer comes from my built-in knowledge and may be out of date."
                Reason.NO_RESULTS ->
                    "The web search found nothing useful, so this answer comes from my built-in knowledge and may be out of date."
                Reason.FAILED ->
                    "Web search isn't responding right now, so this answer comes from my built-in knowledge and may be out of date."
            }
    }

    enum class Reason { NO_QUERY, OFFLINE, NO_RESULTS, FAILED }
}

/** Limits for one search. [maxContextChars] is the size of the text handed to the model. */
data class WebSearchOptions(
    val maxResults: Int = 5,
    val pagesToRead: Int = 2,
    val maxContextChars: Int = 3000,
    val pageTimeoutMs: Long = 6_000
)

/** A provider could not deliver usable results (HTTP error, bot check, changed layout, empty answer...). */
class SearchProviderException(message: String, cause: Throwable? = null) : Exception(message, cause)
