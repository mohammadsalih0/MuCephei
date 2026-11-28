package com.mucephei.app.ai.websearch

import android.content.Context
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/** A source of search results. Implementations throw [SearchProviderException] when they can't deliver. */
interface SearchProvider {
    val name: String

    /** How long the whole provider (including its own retries) may take. */
    val budgetMs: Long get() = 8_000

    suspend fun search(query: String, limit: Int, preferNews: Boolean): List<SearchResult>
}

// ---------------------------------------------------------------------------------------------
// DuckDuckGo Lite
// ---------------------------------------------------------------------------------------------

/** Parses the static HTML of https://lite.duckduckgo.com/lite/ (pure function, unit-testable). */
object DuckDuckGoLiteParser {
    fun parse(html: String, limit: Int): List<SearchResult> {
        val doc = Jsoup.parse(html, "https://lite.duckduckgo.com/")
        val results = ArrayList<SearchResult>()
        var pending: SearchResult? = null
        // In document order the page is: link, snippet, link, snippet, ...
        for (el in doc.select("a.result-link, td.result-snippet")) {
            if (el.tagName() == "a") {
                pending?.let { results += it } // the previous link never got a snippet
                val url = resolveHref(el.attr("href"))
                val title = WebText.clean(el.text())
                pending = if (url == null || title.isEmpty()) null else SearchResult(title = title, url = url)
            } else {
                pending?.let { results += it.copy(snippet = WebText.clean(el.text())) }
                pending = null
            }
        }
        pending?.let { results += it }
        return results.distinctBy { WebText.urlKey(it.url) }.take(limit)
    }

    /** Organic links are DDG redirects (`//duckduckgo.com/l/?uddg=<real url>`); ads and internal links yield null. */
    fun resolveHref(href: String): String? {
        val h = href.trim()
        if (h.isEmpty()) return null
        val absolute = if (h.startsWith("//")) "https:$h" else h
        if (!absolute.startsWith("http")) return null
        Regex("[?&]uddg=([^&]+)").find(absolute)?.groupValues?.get(1)?.let { encoded ->
            val decoded = try { URLDecoder.decode(encoded, "UTF-8") } catch (e: Exception) { return null }
            return decoded.takeIf { it.startsWith("http") }
        }
        if (WebText.host(absolute).endsWith("duckduckgo.com")) return null // ads (y.js) and internal pages
        return absolute
    }
}

class DuckDuckGoLiteProvider : SearchProvider {
    override val name = "DuckDuckGo Lite"
    override val budgetMs = 9_000L

    override suspend fun search(query: String, limit: Int, preferNews: Boolean): List<SearchResult> =
        withContext(Dispatchers.IO) {
            val res = WebHttp.postForm("https://lite.duckduckgo.com/lite/", mapOf("q" to query, "kl" to "wt-wt"))
            if (res.code != 200) throw SearchProviderException("DuckDuckGo Lite answered HTTP ${res.code}")
            val results = DuckDuckGoLiteParser.parse(res.text(), limit)
            if (results.isEmpty()) {
                // HTTP 200 with nothing parsable = a bot check or a changed layout. Treat it as a failure.
                throw SearchProviderException("DuckDuckGo Lite returned no parsable results")
            }
            results
        }
}

// ---------------------------------------------------------------------------------------------
// SearXNG (public instances, JSON API)
// ---------------------------------------------------------------------------------------------

object SearxJsonParser {
    fun parse(json: String, limit: Int): List<SearchResult> {
        val root = JsonParser.parseString(json).asJsonObject
        val array = root.getAsJsonArray("results") ?: return emptyList()
        val out = ArrayList<SearchResult>()
        for (element in array) {
            val o = element.asJsonObject
            val url = o.str("url")
            val title = WebText.clean(o.str("title"))
            if (title.isEmpty() || !url.startsWith("http")) continue
            out += SearchResult(
                title = title,
                url = url,
                snippet = WebText.clean(o.str("content")),
                publishedAt = WebDates.parse(o.str("publishedDate").ifEmpty { o.str("pubdate") })
            )
        }
        return out.distinctBy { WebText.urlKey(it.url) }.take(limit)
    }

    private fun JsonObject.str(name: String): String =
        get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
}

/** Where the SearXNG instance list comes from: user override, then remote config, then built-in defaults. */
class WebSearchConfig(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("web_search_prefs", Context.MODE_PRIVATE)

    companion object {
        /**
         * Optional URL of a small JSON file `{"searx": ["https://instance.example", ...]}` that you host
         * (a GitHub raw file is enough). When set, the app refreshes the instance list from it once a
         * day, so dead instances can be replaced without shipping an update.
         */
        val REMOTE_CONFIG_URL: String? = null

        /** Best-effort defaults: public instances come and go, which is why the list is overridable. */
        val DEFAULT_SEARX = listOf(
            "https://searx.be",
            "https://search.indie.host",
            "https://priv.au",
            "https://paulgo.io",
            "https://searx.tiekoetter.com"
        )

        private const val KEY_OVERRIDE = "searx_instances_override"
        private const val KEY_REMOTE = "searx_instances_remote"
        private const val KEY_REMOTE_AT = "searx_instances_remote_at"
        private const val REFRESH_EVERY_MS = 24L * 60 * 60 * 1000
    }

    fun searxInstances(): List<String> {
        val override = normalize((prefs.getString(KEY_OVERRIDE, "") ?: "").split(Regex("[\\s,;]+")))
        if (override.isNotEmpty()) return override
        val remote = normalize((prefs.getString(KEY_REMOTE, "") ?: "").split(Regex("[\\s,;]+")))
        if (remote.isNotEmpty()) return remote
        return DEFAULT_SEARX
    }

    /** Blocking; call from Dispatchers.IO. Silent on any failure. */
    fun refreshRemoteIfStale() {
        val url = REMOTE_CONFIG_URL ?: return
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(KEY_REMOTE_AT, 0L) < REFRESH_EVERY_MS) return
        try {
            val res = WebHttp.get(url, timeoutMs = 4_000, maxBytes = 64_000, accept = "application/json")
            if (res.code != 200) return
            val list = JsonParser.parseString(res.text()).asJsonObject.getAsJsonArray("searx")
                ?.mapNotNull { runCatching { it.asString }.getOrNull() }.orEmpty()
            val cleaned = normalize(list)
            if (cleaned.isNotEmpty()) {
                prefs.edit()
                    .putString(KEY_REMOTE, cleaned.joinToString(","))
                    .putLong(KEY_REMOTE_AT, now)
                    .apply()
            }
        } catch (e: Exception) {
            // keep whatever list we had
        }
    }

    private fun normalize(items: List<String>): List<String> =
        items.map { it.trim().trimEnd('/') }.filter { it.startsWith("https://") && it.length > 10 }.distinct()
}

class SearxProvider(private val config: WebSearchConfig) : SearchProvider {
    override val name = "SearXNG"
    override val budgetMs = 14_000L

    private val cooldownUntil = ConcurrentHashMap<String, Long>()

    override suspend fun search(query: String, limit: Int, preferNews: Boolean): List<SearchResult> =
        withContext(Dispatchers.IO) {
            config.refreshRemoteIfStale()
            val now = System.currentTimeMillis()
            // Random start so no single volunteer-run instance carries every user's traffic.
            val all = config.searxInstances().shuffled()
            val ready = all.filter { (cooldownUntil[it] ?: 0L) <= now }.ifEmpty { all }
            var lastError: Exception? = null

            for (instance in ready.take(MAX_ATTEMPTS)) {
                ensureActive()
                try {
                    val url = buildString {
                        append(instance).append("/search?q=").append(URLEncoder.encode(query, "UTF-8"))
                        append("&format=json&language=auto&safesearch=1")
                        append(if (preferNews) "&categories=news&time_range=month" else "&categories=general")
                    }
                    val res = WebHttp.get(url, timeoutMs = 4_000, maxBytes = 800_000, accept = "application/json")
                    if (res.code != 200) {
                        // 403/429 usually mean "JSON disabled" or "rate limited": leave it alone for a while.
                        val pause = if (res.code == 403 || res.code == 429) LONG_PAUSE_MS else SHORT_PAUSE_MS
                        cooldownUntil[instance] = System.currentTimeMillis() + pause
                        throw SearchProviderException("$instance answered HTTP ${res.code}")
                    }
                    val results = SearxJsonParser.parse(res.text(), limit)
                    if (results.isEmpty()) {
                        cooldownUntil[instance] = System.currentTimeMillis() + SHORT_PAUSE_MS
                        throw SearchProviderException("$instance returned no results")
                    }
                    return@withContext results
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    cooldownUntil.putIfAbsent(instance, System.currentTimeMillis() + SHORT_PAUSE_MS)
                }
            }
            throw SearchProviderException("No SearXNG instance answered", lastError)
        }

    private companion object {
        const val MAX_ATTEMPTS = 3
        const val SHORT_PAUSE_MS = 10L * 60 * 1000
        const val LONG_PAUSE_MS = 60L * 60 * 1000
    }
}

// ---------------------------------------------------------------------------------------------
// News RSS (Bing News, Google News)
// ---------------------------------------------------------------------------------------------

enum class RssKind { BING, GOOGLE }

object RssParser {
    fun parse(xml: String, kind: RssKind, limit: Int): List<SearchResult> {
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        val out = ArrayList<SearchResult>()
        for (item in doc.select("item")) {
            var title = WebText.clean(item.selectFirst("title")?.text())
            val link = item.selectFirst("link")?.text()?.trim().orEmpty()
            if (title.isEmpty() || link.isEmpty()) continue
            val source = WebText.clean(sourceOf(item))
            val published = WebDates.parse(item.selectFirst("pubDate")?.text())
            val description = WebText.clean(Jsoup.parse(item.selectFirst("description")?.text().orEmpty()).text())

            when (kind) {
                RssKind.BING -> {
                    // Bing wraps the real article in a click-tracking URL: ...apiclick.aspx?...&url=<article>
                    val real = Regex("[?&]url=([^&]+)").find(link)?.groupValues?.get(1)?.let {
                        try { URLDecoder.decode(it, "UTF-8") } catch (e: Exception) { null }
                    }?.takeIf { it.startsWith("http") }
                    out += SearchResult(
                        title = title,
                        url = real ?: link,
                        snippet = description,
                        source = source,
                        publishedAt = published,
                        fetchable = real != null
                    )
                }
                RssKind.GOOGLE -> {
                    // Titles read "Headline - Publisher"; links are redirector pages, so only the headline is usable.
                    if (source.isNotEmpty() && title.endsWith(" - $source")) title = title.removeSuffix(" - $source")
                    out += SearchResult(
                        title = title,
                        url = link,
                        snippet = if (source.isNotEmpty()) "Reported by $source." else "",
                        source = source,
                        publishedAt = published,
                        fetchable = false
                    )
                }
            }
        }
        return out.distinctBy { WebText.urlKey(it.url) }.take(limit)
    }

    // <source url="...">Reuters</source> (Google) or <News:Source>Reuters</News:Source> (Bing)
    private fun sourceOf(item: Element): String =
        item.children().firstOrNull { it.tagName().endsWith("source", ignoreCase = true) }?.text().orEmpty()
}

class RssNewsProvider(private val kind: RssKind) : SearchProvider {
    override val name = if (kind == RssKind.BING) "Bing News" else "Google News"

    override suspend fun search(query: String, limit: Int, preferNews: Boolean): List<SearchResult> =
        withContext(Dispatchers.IO) {
            val q = URLEncoder.encode(query, "UTF-8")
            val arabic = WebQueryBuilder.isArabic(query)
            val url = when (kind) {
                RssKind.BING ->
                    "https://www.bing.com/news/search?q=$q&format=rss&setlang=${if (arabic) "ar" else "en-US"}"
                RssKind.GOOGLE ->
                    if (arabic) "https://news.google.com/rss/search?q=$q&hl=ar&gl=SA&ceid=SA:ar"
                    else "https://news.google.com/rss/search?q=$q&hl=en-US&gl=US&ceid=US:en"
            }
            val res = WebHttp.get(url, timeoutMs = 5_000, maxBytes = 600_000, accept = "application/rss+xml,application/xml,text/xml;q=0.9,*/*;q=0.5")
            if (res.code != 200) throw SearchProviderException("$name answered HTTP ${res.code}")
            val results = RssParser.parse(res.text(), kind, limit)
            if (results.isEmpty()) throw SearchProviderException("$name returned no items")
            results
        }
}
