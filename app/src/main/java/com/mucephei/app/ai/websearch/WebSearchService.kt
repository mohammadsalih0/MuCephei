package com.mucephei.app.ai.websearch

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Finds current information on the web for the on-device model, without any API key.
 *
 *   question -> search query -> providers (first one that answers wins) -> top pages read ->
 *   relevant sentences picked ([com.mucephei.app.ai.ContextRetriever]) -> a size-limited context block.
 *
 * It never throws: when the web can't be used it returns [WebSearchOutcome.Unavailable] and the caller
 * simply answers from the model's own knowledge.
 */
class WebSearchService private constructor(private val appContext: Context) {

    private val config = WebSearchConfig(appContext)
    private val bingNews = RssNewsProvider(RssKind.BING)
    private val googleNews = RssNewsProvider(RssKind.GOOGLE)
    private val duckDuckGo = DuckDuckGoLiteProvider()
    private val searx = SearxProvider(config)

    private class CacheEntry(val at: Long, val context: WebContext)

    // Small LRU: asking a follow-up about the same thing shouldn't hit the network again.
    private val cache = object : LinkedHashMap<String, CacheEntry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?) = size > CACHE_SIZE
    }

    suspend fun search(question: String, options: WebSearchOptions = WebSearchOptions()): WebSearchOutcome {
        val query = WebQueryBuilder.build(question)
            ?: return WebSearchOutcome.Unavailable(WebSearchOutcome.Reason.NO_QUERY)
        if (!isOnline()) return WebSearchOutcome.Unavailable(WebSearchOutcome.Reason.OFFLINE)

        val key = "${query.lowercase()}|${options.maxContextChars}|${options.pagesToRead}"
        val now = System.currentTimeMillis()
        synchronized(cache) { cache[key] }
            ?.takeIf { now - it.at < CACHE_TTL_MS }
            ?.let { return WebSearchOutcome.Success(it.context, fromCache = true) }

        return try {
            val (provider, rawResults) = runProviders(query, options)
                ?: return WebSearchOutcome.Unavailable(WebSearchOutcome.Reason.FAILED)
            val results = selectResults(rawResults, options.maxResults)
            if (results.isEmpty()) return WebSearchOutcome.Unavailable(WebSearchOutcome.Reason.NO_RESULTS)

            val pages = readPages(results, options)
            val context = WebContextFormatter.format(
                query = query,
                provider = provider,
                results = results,
                pages = pages,
                retrievedAt = System.currentTimeMillis(),
                maxChars = options.maxContextChars
            )
            synchronized(cache) { cache[key] = CacheEntry(System.currentTimeMillis(), context) }
            WebSearchOutcome.Success(context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Web search failed", e)
            WebSearchOutcome.Unavailable(WebSearchOutcome.Reason.FAILED)
        }
    }

    // ---- providers --------------------------------------------------------------------------------

    private suspend fun runProviders(query: String, options: WebSearchOptions): Pair<String, List<SearchResult>>? {
        val news = WebQueryBuilder.looksLikeNews(query)
        // News-looking questions try the news feeds first; everything else tries a real web search first.
        val order = if (news) listOf(bingNews, duckDuckGo, searx, googleNews)
        else listOf(duckDuckGo, searx, bingNews, googleNews)

        for (provider in order) {
            val results = try {
                withTimeoutOrNull(provider.budgetMs) { provider.search(query, options.maxResults * 2, news) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "${provider.name} failed: ${e.message}")
                null
            }
            if (!results.isNullOrEmpty()) return provider.name to results
            Log.w(TAG, "${provider.name} gave nothing, trying the next provider")
        }
        return null
    }

    /** Valid links only, no duplicates, and at most two results per site so one outlet can't fill the list. */
    private fun selectResults(raw: List<SearchResult>, max: Int): List<SearchResult> {
        val perHost = HashMap<String, Int>()
        val seen = HashSet<String>()
        val out = ArrayList<SearchResult>()
        for (r in raw) {
            if (r.title.isBlank() || !r.url.startsWith("http")) continue
            if (!seen.add(WebText.urlKey(r.url))) continue
            val host = WebText.host(r.url)
            val count = perHost.getOrDefault(host, 0)
            if (count >= 2) continue
            perHost[host] = count + 1
            out += r
            if (out.size >= max) break
        }
        return out
    }

    // ---- pages ------------------------------------------------------------------------------------

    /** Downloads the best few readable results in parallel; any that fail are simply skipped. */
    private suspend fun readPages(
        results: List<SearchResult>,
        options: WebSearchOptions
    ): List<Pair<Int, ArticleExtractor.Article>> {
        if (options.pagesToRead <= 0) return emptyList()
        val candidates = results.withIndex()
            .filter { (_, r) -> r.fetchable && isReadable(r.url) }
            .take(options.pagesToRead + 1) // one spare in case a page is a paywall or login wall
        if (candidates.isEmpty()) return emptyList()

        return coroutineScope {
            candidates.map { (index, result) ->
                async(Dispatchers.IO) {
                    val article = withTimeoutOrNull(options.pageTimeoutMs) { fetchArticle(result.url) }
                    if (article != null) index to article else null
                }
            }.awaitAll().filterNotNull().take(options.pagesToRead)
        }
    }

    private fun fetchArticle(url: String): ArticleExtractor.Article? = try {
        val res = WebHttp.get(url, timeoutMs = 5_000, maxBytes = 1_500_000)
        if (res.code != 200 || !res.isHtml) null else ArticleExtractor.extract(res.parseHtml())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't read $url: ${e.message}")
        null
    }

    private fun isReadable(url: String): Boolean {
        if (!WebHttp.isPublicHttpUrl(url)) return false
        val host = WebText.host(url).lowercase()
        if (UNREADABLE_HOSTS.any { host == it || host.endsWith(".$it") }) return false
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return UNREADABLE_EXTENSIONS.none { path.endsWith(it) }
    }

    private fun isOnline(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
            val network = cm.activeNetwork ?: return false
            cm.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ?: false
        } catch (e: Exception) {
            true // can't tell (e.g. permission missing): let the request itself decide
        }
    }

    companion object {
        private const val TAG = "WebSearch"
        private const val CACHE_SIZE = 20
        private const val CACHE_TTL_MS = 10L * 60 * 1000

        // Pages that need a login, a player or an app, or aren't text.
        private val UNREADABLE_HOSTS = setOf(
            "youtube.com", "youtu.be", "facebook.com", "instagram.com", "tiktok.com",
            "x.com", "twitter.com", "linkedin.com", "reddit.com", "pinterest.com"
        )
        private val UNREADABLE_EXTENSIONS = listOf(
            ".pdf", ".zip", ".apk", ".mp4", ".mp3", ".jpg", ".jpeg", ".png", ".gif", ".webp", ".docx", ".xlsx"
        )

        @Volatile
        private var instance: WebSearchService? = null

        fun get(context: Context): WebSearchService =
            instance ?: synchronized(this) {
                instance ?: WebSearchService(context.applicationContext).also { instance = it }
            }
    }
}
