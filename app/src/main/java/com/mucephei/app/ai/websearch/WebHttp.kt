package com.mucephei.app.ai.websearch

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset

class WebResponse(
    val code: Int,
    val contentType: String,
    val bytes: ByteArray,
    val finalUrl: String
) {
    private val charset: Charset? by lazy {
        Regex("charset=([\\w-]+)", RegexOption.IGNORE_CASE).find(contentType)?.groupValues?.get(1)?.let {
            try { Charset.forName(it) } catch (e: Exception) { null }
        }
    }

    val isHtml: Boolean
        get() = contentType.isBlank() || contentType.contains("html", ignoreCase = true) ||
            contentType.contains("xml", ignoreCase = true)

    fun text(): String = String(bytes, charset ?: Charsets.UTF_8)

    /** Parses as HTML; Jsoup sniffs the encoding from a BOM or <meta> when the header doesn't say. */
    fun parseHtml(): Document = Jsoup.parse(ByteArrayInputStream(bytes), charset?.name(), finalUrl)
}

/**
 * Minimal, dependency-free HTTP client for the search pipeline (blocking: call on Dispatchers.IO).
 * Redirects are followed by hand so every hop can be checked to stay on the public internet.
 */
object WebHttp {
    // A browser-like agent (some endpoints refuse anything else) that still names the app.
    private const val USER_AGENT =
        "Mozilla/5.0 (Android 14; Mobile; rv:128.0) Gecko/128.0 Firefox/128.0 MuCephei/1.0"
    private const val MAX_REDIRECTS = 5

    fun get(
        url: String,
        timeoutMs: Int = 5_000,
        maxBytes: Int = 1_500_000,
        accept: String = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.5"
    ): WebResponse = execute(url, "GET", null, accept, timeoutMs, maxBytes)

    fun postForm(
        url: String,
        fields: Map<String, String>,
        timeoutMs: Int = 6_000,
        maxBytes: Int = 1_500_000
    ): WebResponse {
        val body = fields.entries.joinToString("&") { (k, v) ->
            URLEncoder.encode(k, "UTF-8") + "=" + URLEncoder.encode(v, "UTF-8")
        }
        return execute(url, "POST", body, "text/html,application/xhtml+xml", timeoutMs, maxBytes)
    }

    private fun execute(
        startUrl: String,
        startMethod: String,
        startBody: String?,
        accept: String,
        timeoutMs: Int,
        maxBytes: Int
    ): WebResponse {
        var url = startUrl
        var method = startMethod
        var body = startBody
        var hops = 0
        while (true) {
            if (!isPublicHttpUrl(url)) throw IOException("Refusing to open $url")
            if (com.mucephei.app.safety.AdultHostFilter.isBlockedUrl(url)) throw IOException("This site is on the adult-content block list")
            val conn = URL(url).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = timeoutMs
                conn.readTimeout = timeoutMs
                conn.instanceFollowRedirects = false
                conn.requestMethod = method
                conn.setRequestProperty("User-Agent", USER_AGENT)
                conn.setRequestProperty("Accept", accept)
                conn.setRequestProperty("Accept-Language", "en-US,en;q=0.9,ar;q=0.6")
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    conn.outputStream.use { it.write(body!!.toByteArray(Charsets.UTF_8)) }
                }
                val code = conn.responseCode
                if (code in 300..399 && code != 304) {
                    val location = conn.getHeaderField("Location")
                    if (location.isNullOrBlank() || ++hops > MAX_REDIRECTS) throw IOException("Too many redirects")
                    url = URL(URL(url), location).toString()
                    method = "GET"
                    body = null
                    continue
                }
                val stream = if (code >= 400) conn.errorStream else conn.inputStream
                val bytes = stream?.use { readCapped(it, maxBytes) } ?: ByteArray(0)
                return WebResponse(code, conn.contentType.orEmpty(), bytes, url)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun readCapped(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (out.size() < maxBytes) {
            val n = input.read(buffer, 0, minOf(buffer.size, maxBytes - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    /** http(s) only, and nothing that points at the user's own device or home network. */
    fun isPublicHttpUrl(url: String): Boolean {
        return try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase()
            if (scheme != "http" && scheme != "https") return false
            val host = uri.host?.lowercase() ?: return false
            if (host == "localhost" || host.endsWith(".local") || host.endsWith(".internal") || host.endsWith(".lan")) {
                return false
            }
            if (host.contains(':')) return false // IPv6 literals: not worth the risk
            val ip = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").find(host)
            if (ip != null) {
                val a = ip.groupValues[1].toInt()
                val b = ip.groupValues[2].toInt()
                val private = a == 0 || a == 10 || a == 127 ||
                    (a == 169 && b == 254) || (a == 172 && b in 16..31) ||
                    (a == 192 && b == 168) || (a == 100 && b in 64..127)
                if (private) return false
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
