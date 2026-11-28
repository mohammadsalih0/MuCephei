package com.mucephei.app.safety

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Host-level block for adult websites, used by the Oasis browser (every request, including images, scripts,
 * frames and redirects) and by the AI web-search fetcher.
 *
 * Three sources are combined:
 *  1. a small built-in list and adult-only top-level domains, so something works on the very first launch, offline;
 *  2. a hosts-format list downloaded in the background (default: StevenBlack "porn-only", MIT licence) and
 *     refreshed weekly. It is kept in the app's private storage and replaced atomically;
 *  3. domains you add yourself with [setCustomDomains].
 *
 * A host is blocked when it, or any parent domain of it, is on a list (so `cdn.example.com` is blocked when
 * `example.com` is). Blocked requests are answered locally by [blockedResponse]; nothing is sent to the network,
 * not even a DNS lookup.
 */
object AdultHostFilter {
    /** Hosts-format or one-domain-per-line list. Change this to use a different source. */
    const val LIST_URL = "https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/porn-only/hosts"

    private const val FILE_NAME = "adult_hosts.txt"
    private const val PREFS = "safety_prefs"
    private const val KEY_LAST_ATTEMPT = "adult_hosts_last_attempt"
    private const val KEY_CUSTOM = "adult_hosts_custom"
    private const val REFRESH_AFTER_MS = 7L * 24 * 60 * 60 * 1000
    private const val RETRY_AFTER_MS = 6L * 60 * 60 * 1000
    private const val MAX_BYTES = 40 * 1024 * 1024
    private const val MIN_PLAUSIBLE_ENTRIES = 1_000

    private val BUILT_IN_TLDS = setOf("xxx", "porn", "adult", "sex", "sexy")

    private val BUILT_IN_HOSTS = setOf(
        "pornhub.com", "xvideos.com", "xnxx.com", "xhamster.com", "redtube.com", "youporn.com", "spankbang.com",
        "eporner.com", "tube8.com", "tnaflix.com", "beeg.com", "porn.com", "brazzers.com", "motherless.com",
        "chaturbate.com", "stripchat.com", "cam4.com", "livejasmin.com", "bongacams.com", "nhentai.net",
        "e-hentai.org", "hentaihaven.xxx", "thumbzilla.com", "xtube.com", "youjizz.com", "sex.com", "fapello.com",
    )

    @Volatile private var downloaded: Set<String> = emptySet()
    @Volatile private var custom: Set<String> = emptySet()
    @Volatile private var started = false
    private val loaded = CountDownLatch(1)

    /** Call once at app start. Loads the saved list on a background thread and refreshes it when it is old. */
    fun init(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        thread(name = "adult-host-filter", isDaemon = true, priority = Thread.MIN_PRIORITY) {
            try {
                custom = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY_CUSTOM, emptySet())
                    .orEmpty().mapNotNull { normalizeHost(it) }.toSet()
                val file = listFile(app)
                if (file.exists()) downloaded = parse(file.readText())
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                loaded.countDown()
            }
            refreshIfStale(app)
        }
    }

    /** Replaces the user's own blocked domains (e.g. "example.com"). */
    fun setCustomDomains(context: Context, domains: Collection<String>) {
        val clean = domains.mapNotNull { normalizeHost(it) }.toSet()
        custom = clean
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY_CUSTOM, clean).apply()
    }

    /** Downloads the list now (blocking; call off the main thread). Returns the number of domains, or -1 on failure. */
    fun refreshNow(context: Context): Int = download(context.applicationContext)

    fun isBlockedUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return try {
            val uri = Uri.parse(url.trim())
            isBlocked(uri)
        } catch (_: Exception) {
            false
        }
    }

    fun isBlocked(uri: Uri?): Boolean {
        val scheme = uri?.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https" && scheme != "ws" && scheme != "wss") return false
        return isBlockedHost(uri.host)
    }

    fun isBlockedHost(rawHost: String?): Boolean {
        val host = normalizeHost(rawHost) ?: return false
        // Requests can arrive while the saved list is still being read at startup. They run on WebView's own
        // threads, so waiting a moment here is safe and means nothing slips through in that first instant.
        if (started && loaded.count > 0) loaded.await(3, TimeUnit.SECONDS)

        if (host.substringAfterLast('.') in BUILT_IN_TLDS) return true
        val list = downloaded
        val mine = custom
        var candidate = host
        while (true) {
            if (candidate in BUILT_IN_HOSTS || candidate in list || candidate in mine) return true
            val dot = candidate.indexOf('.')
            if (dot < 0) return false
            candidate = candidate.substring(dot + 1)
            if (!candidate.contains('.')) return false // never match a bare top-level domain from the downloaded list
        }
    }

    /** What the WebView shows instead of the page (main frame), or an empty 403 for everything else on the page. */
    fun blockedResponse(isMainFrame: Boolean): WebResourceResponse {
        val headers = mapOf("Cache-Control" to "no-store")
        return if (isMainFrame) {
            WebResourceResponse("text/html", "UTF-8", 403, "Blocked", headers, ByteArrayInputStream(BLOCK_PAGE.toByteArray(Charsets.UTF_8)))
        } else {
            WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", headers, ByteArrayInputStream(ByteArray(0)))
        }
    }

    // ---- internals ----

    private fun listFile(context: Context) = File(File(context.filesDir, "safety").apply { mkdirs() }, FILE_NAME)

    private fun refreshIfStale(context: Context) {
        try {
            val file = listFile(context)
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val stale = !file.exists() || now - file.lastModified() > REFRESH_AFTER_MS
            val recentlyTried = now - prefs.getLong(KEY_LAST_ATTEMPT, 0L) < RETRY_AFTER_MS
            if (stale && !recentlyTried) {
                prefs.edit().putLong(KEY_LAST_ATTEMPT, now).apply()
                download(context)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun download(context: Context): Int {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(LIST_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 45_000
                setRequestProperty("User-Agent", "MuCephei-SafetyList/1.0")
            }
            if (conn.responseCode != 200) return -1
            // Size the server promised, when it says (unknown, -1, if the response was compressed or chunked).
            val promised = conn.contentLengthLong
            val buffer = java.io.ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val chunk = ByteArray(32 * 1024)
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    buffer.write(chunk, 0, n)
                    if (buffer.size() > MAX_BYTES) return -1
                }
            }
            // A connection that closed early can end "cleanly" with only part of the file.
            if (promised > 0 && buffer.size().toLong() != promised) return -1
            val text = buffer.toString(Charsets.UTF_8.name())
            val parsed = parse(text)
            // An error page or a cut-off download must never replace a good list: it has to be plausible on its own
            // and not dramatically smaller than the list already in use. If a source really does shrink by half or
            // more, the old list simply stays (safe, if slightly stale) until you change LIST_URL or clear app data.
            val current = downloaded.size
            if (parsed.size < MIN_PLAUSIBLE_ENTRIES || (current > 0 && parsed.size < current / 2)) return -1
            val target = listFile(context)
            val temp = File(target.parentFile, "$FILE_NAME.tmp")
            temp.writeText(text)
            if (!temp.renameTo(target)) {
                target.delete()
                if (!temp.renameTo(target)) return -1
            }
            downloaded = parsed
            parsed.size
        } catch (e: Exception) {
            e.printStackTrace()
            -1
        } finally {
            conn?.disconnect()
        }
    }

    /** Accepts hosts-file lines ("0.0.0.0 example.com") and plain one-domain-per-line lists. */
    private fun parse(text: String): Set<String> {
        val out = HashSet<String>(1 shl 16)
        text.lineSequence().forEach { raw ->
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) return@forEach
            val parts = line.split(Regex("\\s+"))
            val domains = if (parts.size >= 2 && looksLikeIp(parts[0])) parts.drop(1) else if (parts.size == 1) parts else emptyList()
            for (d in domains) normalizeHost(d)?.let { if (it.contains('.')) out.add(it) }
        }
        return out
    }

    private fun looksLikeIp(s: String) = s == "::1" || s.all { it.isDigit() || it == '.' || it == ':' }

    private fun normalizeHost(raw: String?): String? {
        var h = raw?.trim()?.lowercase()?.trimEnd('.') ?: return null
        if (h.isEmpty()) return null
        h = h.removePrefix("*.")
        if (h == "localhost" || h == "localhost.localdomain" || h == "broadcasthost" || h.startsWith("ip6-")) return null
        if (looksLikeIp(h) || h.startsWith("[")) return null
        return h
    }

    private const val BLOCK_PAGE = """<!doctype html><html lang="en"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1"><title>Blocked</title>
<style>
:root{color-scheme:light dark;--bg:#f6f4f1;--fg:#1d1b1a;--muted:#6b6663}
@media (prefers-color-scheme:dark){:root{--bg:#161418;--fg:#f1eeee;--muted:#a39d9d}}
html,body{height:100%;margin:0}
body{display:flex;align-items:center;justify-content:center;background:var(--bg);color:var(--fg);font:16px/1.5 system-ui,sans-serif;text-align:center;padding:24px;box-sizing:border-box}
h1{font-size:22px;margin:0 0 8px}p{margin:0;color:var(--muted);max-width:28em}
</style></head><body><div><h1>This site is blocked</h1>
<p>It is on the adult-content block list, so no request was sent to it.</p></div></body></html>"""
}
