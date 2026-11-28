package com.mucephei.app.ui.screens.oasis

import android.content.Context
import android.net.Uri
import android.webkit.URLUtil
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.URL

val extractTextJs: String = """
    (function() {
        var selText = '';
        var sel = window.getSelection();
        if (sel && sel.rangeCount > 0) {
            selText = sel.getRangeAt(0).toString().trim();
        }
        if (!selText) {
            selText = sel ? sel.toString().trim() : '';
        }
        if (selText && selText.length > 0) {
            return JSON.stringify(selText);
        }
        return JSON.stringify("");
    })();
""".trimIndent()

/**
 * The readable text of the page for "Ask AI": the main article only (no menus, sidebars, footers, edit links or
 * citation markers), as "## Heading" lines and one line per paragraph / list item / table row, so the retriever can
 * work with whole paragraphs and know which section each belongs to. Pages without article markup fall back to the
 * plain body text.
 */
val readablePageTextJs: String = """
    (function() {
        var MAX = 150000;
        function plain() {
            var t = document.body ? document.body.innerText : '';
            return t.length > MAX ? t.substring(0, MAX) : t;
        }
        try {
            var BLOCKED = 'nav,header,footer,aside,form,script,style,noscript,template,button,select,dialog,' +
                '[role=navigation],[role=banner],[role=contentinfo],[role=complementary],[aria-hidden=true],' +
                '.navbox,.navbar,.sidebar,.reflist,.references,.reference,.mw-editsection,.mw-references-wrap,.toc,#toc,' +
                '.vector-toc,.catlinks,.printfooter,.hatnote,.metadata,.noprint,.thumbcaption,.sistersitebox,' +
                '[class*=cookie],[class*=consent],[id*=cookie],[class*=advert],[class*=newsletter]';
            var SKIP_HEADINGS = /^(contents|references|external links|see also|notes|footnotes|further reading|navigation menu)${'$'}/i;
            var roots = ['#mw-content-text', 'article', 'main', '[role=main]', '#content', '.article-body', '.post-content', '.entry-content', '#main'];
            var root = null;
            for (var r = 0; r < roots.length && !root; r++) {
                var nodes = document.querySelectorAll(roots[r]);
                var bestLen = 0;
                for (var n = 0; n < nodes.length; n++) {
                    var l = (nodes[n].innerText || '').length;
                    if (l > bestLen) { bestLen = l; if (l >= 800) root = nodes[n]; }
                }
            }
            if (!root) root = document.body;
            if (!root) return plain();

            function clean(t) {
                return (t || '')
                    .replace(/\[\s*(?:\d+|[a-z]|edit|citation needed|note \d+)\s*\]/gi, '')
                    .replace(/[\u00a0\s]+/g, ' ')
                    .trim();
            }
            var NESTED = 'li,p,ul,ol,blockquote,pre,table,h1,h2,h3,h4,h5,h6';
            function ownText(el) {
                var t = '';
                for (var c = el.firstChild; c; c = c.nextSibling) {
                    if (c.nodeType === 3) t += c.textContent;
                    else if (c.nodeType === 1 && !c.matches(NESTED)) t += ' ' + c.textContent;
                }
                return t;
            }
            function linkOnly(li) {
                return li.children.length === 1 && li.children[0].tagName === 'A' &&
                    (li.innerText || '').trim() === (li.children[0].innerText || '').trim();
            }
            var els = root.querySelectorAll('h1,h2,h3,h4,h5,h6,p,li,blockquote,pre,dd,dt,figcaption,summary,tr');
            var out = [], total = 0, last = '', skipSection = false, rows = new Map();
            for (var i = 0; i < els.length && total < MAX; i++) {
                var el = els[i], tag = el.tagName, text = '';
                if (el.closest(BLOCKED) || el.getClientRects().length === 0) continue;
                if (/^H[1-6]${'$'}/.test(tag)) {
                    text = clean(el.innerText);
                    if (!text) continue;
                    skipSection = SKIP_HEADINGS.test(text);
                    if (skipSection) continue;
                    text = '## ' + text;
                } else if (skipSection) {
                    continue;
                } else if (tag === 'TR') {
                    if (el.querySelector('p,li,h1,h2,h3,h4,h5,h6,table')) continue;
                    var tbl = el.closest('table');
                    var count = (rows.get(tbl) || 0) + 1;
                    rows.set(tbl, count);
                    if (count > 60) continue;
                    var cells = [];
                    for (var k = 0; k < el.cells.length; k++) {
                        var ct = clean(el.cells[k].innerText);
                        if (ct) cells.push(ct);
                    }
                    if (cells.length === 0) continue;
                    text = cells.length === 2 ? cells[0] + ': ' + cells[1] : cells.join(' | ');
                    if (text.length < 4) continue;
                } else {
                    if (tag === 'LI' && linkOnly(el)) continue;
                    var nested = el.querySelector(NESTED);
                    text = clean(nested ? ownText(el) : el.innerText);
                    if (text.length < 2) continue;
                    if (tag === 'LI') text = '- ' + text;
                }
                if (text === last) continue;
                last = text;
                out.push(text);
                total += text.length + 1;
            }
            var result = out.join('\n');
            if (result.length < 400) return plain();
            return result.length > MAX ? result.substring(0, MAX) : result;
        } catch (e) {
            return plain();
        }
    })();
""".trimIndent()

private val ipv4Regex = Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$")

/** True for addresses on this device or LAN, which are normally served over plain http. */
private fun isLocalHost(t: String): Boolean {
    val host = t.substringBefore('/').substringBefore(':').lowercase()
    return host == "localhost" || host.endsWith(".local") || ipv4Regex.matches(t)
}

fun isUrlInput(input: String): Boolean {
    val t = input.trim()
    if (t.isEmpty() || t.any { it.isWhitespace() }) return false
    val lower = t.lowercase()
    if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("about:") || lower.startsWith("file://")) return true
    if (isLocalHost(t)) return true
    // "example.com", "sub.example.co.uk/path": a dot between letters/digits, and a last part that looks like a domain.
    val host = t.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
    val tld = host.substringAfterLast('.', "")
    return host.contains('.') && !host.startsWith(".") && !host.endsWith(".") && tld.length >= 2 && tld.all { it.isLetter() || it == '-' }
}

/** The address to load for what was typed in the address bar: a web address as is, or a search. Null for blank input. */
fun toNavigableUrl(input: String, searchUrlFor: (String) -> String): String? {
    val t = input.trim()
    if (t.isEmpty()) return null
    if (!isUrlInput(t)) return searchUrlFor(t)
    val lower = t.lowercase()
    return when {
        lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("about:") || lower.startsWith("file://") -> t
        isLocalHost(t) -> "http://$t"
        else -> "https://$t"
    }
}

/** A file name that is safe on every file system: no path separators or control characters, at most 120 characters. */
fun sanitizeFileName(raw: String, fallback: String = "download"): String {
    var n = raw.substringAfterLast('/').substringAfterLast('\\')
        .map { if (it.isISOControl() || it in "<>:\"|?*") '_' else it }.joinToString("")
        .trim().trim('.')
    if (n.isEmpty()) n = fallback
    if (n.length > 120) {
        val dot = n.lastIndexOf('.')
        val ext = if (dot > 0 && n.length - dot <= 12) n.substring(dot) else ""
        n = n.take(120 - ext.length) + ext
    }
    return n
}

/** A folder the app can really write to: creating a file is the only reliable test (canWrite() lies on scoped storage). */
fun isReallyWritable(dir: File): Boolean {
    return try {
        if (!dir.exists() && !dir.mkdirs()) return false
        val probe = File(dir, ".oasis_probe_${System.nanoTime()}")
        val ok = probe.createNewFile()
        probe.delete()
        ok
    } catch (_: Exception) {
        false
    }
}

fun getFaviconUrl(url: String, customFaviconUrl: String? = null): String {
    if (!customFaviconUrl.isNullOrBlank()) return customFaviconUrl
    if (url.isBlank()) return ""
    val cleanUrl = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
    val domain = try {
        val uri = Uri.parse(cleanUrl)
        uri.host?.takeIf { it.isNotBlank() } ?: cleanUrl
    } catch (_: Exception) {
        cleanUrl
    }
    return "https://www.google.com/s2/favicons?domain=$domain&sz=128"
}

fun parseContentDispositionFileName(header: String?): String? {
    if (header.isNullOrBlank()) return null
    try {
        if (header.contains("filename*=", ignoreCase = true)) {
            val raw = header.substringAfter("filename*=", "").substringBefore(";").trim()
            val clean = raw.removePrefix("UTF-8''").removePrefix("utf-8''").removeSurrounding("\"").removeSurrounding("'")
            val decoded = Uri.decode(clean)
            if (decoded.isNotBlank()) return File(decoded).name
        }
        if (header.contains("filename=", ignoreCase = true)) {
            val raw = header.substringAfter("filename=", "").substringBefore(";").trim()
            val clean = raw.removeSurrounding("\"").removeSurrounding("'")
            val decoded = Uri.decode(clean)
            if (decoded.isNotBlank()) return File(decoded).name
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
    return null
}

fun extractFileNameFromUrlPath(urlStr: String?): String? {
    if (urlStr.isNullOrBlank()) return null
    try {
        val uri = Uri.parse(urlStr)
        val path = uri.path ?: return null
        val segment = path.substringAfterLast('/')
        if (segment.isNotBlank() && segment.contains('.')) {
            val decoded = Uri.decode(segment)
            val ext = decoded.substringAfterLast('.', "").lowercase()
            if (ext.length in 1..8 && ext !in setOf("php", "html", "htm", "jsp", "asp", "aspx")) {
                return File(decoded).name
            }
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
    return null
}

fun resolveBestFileName(
    url: String,
    contentDisposition: String?,
    headerContentDisposition: String?,
    redirectedUrl: String?,
    mimeType: String?
): String {
    val cdHeaderName = parseContentDispositionFileName(headerContentDisposition)
    if (!cdHeaderName.isNullOrBlank() && cdHeaderName.contains('.')) return cdHeaderName

    val listenerCdName = parseContentDispositionFileName(contentDisposition)
    if (!listenerCdName.isNullOrBlank() && listenerCdName.contains('.')) return listenerCdName

    val urlPathName = extractFileNameFromUrlPath(url)
    if (!urlPathName.isNullOrBlank()) return urlPathName

    val redirectPathName = extractFileNameFromUrlPath(redirectedUrl)
    if (!redirectPathName.isNullOrBlank()) return redirectPathName

    return URLUtil.guessFileName(redirectedUrl ?: url, headerContentDisposition ?: contentDisposition, mimeType)
}

fun parseJsString(gson: Gson, result: String?): String {
    if (result == null || result == "null") return ""
    return try {
        gson.fromJson(result, String::class.java) ?: ""
    } catch (e: Exception) {
        e.printStackTrace()
        result.removeSurrounding("\"")
            .replace("\\n", "\n")
            .replace("\\t", "\t")
            .replace("\\r", "\r")
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
            .trim()
    }
}

private const val MAX_IMAGE_BYTES = 40L * 1024 * 1024

private fun imageExtension(mime: String?, bytes: ByteArray?): String {
    when (mime?.substringBefore(';')?.trim()?.lowercase()) {
        "image/png" -> return "png"
        "image/webp" -> return "webp"
        "image/gif" -> return "gif"
        "image/jpeg", "image/jpg" -> return "jpg"
        "image/svg+xml" -> return "svg"
    }
    if (bytes != null && bytes.size > 12) {
        if (bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte()) return "png"
        if (bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte()) return "gif"
        if (bytes[0] == 'R'.code.toByte() && bytes[8] == 'W'.code.toByte()) return "webp"
    }
    return "jpg"
}

/**
 * Saves an image the browser is showing. Only web (http/https) and data: addresses are accepted: a page controls the
 * address of its own images, so file: and content: ones must never be read on its behalf.
 */
suspend fun saveImageFromUrl(
    context: Context,
    imageUrl: String,
    targetDir: File,
    /** The page the image came from, and the browser identity it was loaded with: image hosts often refuse a bare request. */
    referer: String? = null,
    userAgent: String? = null
): File? = withContext(Dispatchers.IO) {
    var connection: java.net.HttpURLConnection? = null
    var tmp: File? = null
    try {
        targetDir.mkdirs()
        val stamp = System.currentTimeMillis()
        val tmpFile = File(targetDir, "img_$stamp.tmp")
        tmp = tmpFile
        var mime: String? = null
        var head: ByteArray? = null
        if (imageUrl.startsWith("data:image/")) {
            val decoded = decodeDataUrl(imageUrl) ?: return@withContext null
            if (decoded.first.size > MAX_IMAGE_BYTES) return@withContext null
            mime = decoded.second
            head = decoded.first.copyOf(minOf(16, decoded.first.size))
            tmpFile.writeBytes(decoded.first)
        } else if (imageUrl.startsWith("http://") || imageUrl.startsWith("https://")) {
            var current = imageUrl
            var hops = 0
            while (true) {
                val conn = (URL(current).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 15000
                    instanceFollowRedirects = false
                    if (!userAgent.isNullOrBlank()) setRequestProperty("User-Agent", userAgent)
                    if (referer != null && (referer.startsWith("https://") || referer.startsWith("http://"))) setRequestProperty("Referer", referer)
                    setRequestProperty("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                    // Cookies are looked up for every hop, so they never travel to another host.
                    android.webkit.CookieManager.getInstance().getCookie(current)?.let { setRequestProperty("Cookie", it) }
                }
                connection = conn
                val code = conn.responseCode
                if (code in 300..399 && hops < 5) {
                    val next = conn.getHeaderField("Location") ?: return@withContext null
                    current = URL(URL(current), next).toString()
                    conn.disconnect()
                    hops++
                    if (!(current.startsWith("http://") || current.startsWith("https://"))) return@withContext null
                    continue
                }
                if (code !in 200..299) return@withContext null
                break
            }
            val finalConn = connection ?: return@withContext null
            if (finalConn.contentLengthLong > MAX_IMAGE_BYTES) return@withContext null
            mime = finalConn.contentType
            finalConn.inputStream.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    val buf = ByteArray(32 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (head == null) head = buf.copyOf(minOf(16, n))
                        total += n
                        if (total > MAX_IMAGE_BYTES) throw java.io.IOException("Image too large")
                        output.write(buf, 0, n)
                    }
                }
            }
        } else {
            return@withContext null
        }
        if (!tmpFile.exists() || tmpFile.length() == 0L) return@withContext null
        val dest = File(targetDir, "img_$stamp.${imageExtension(mime, head)}")
        if (!tmpFile.renameTo(dest)) return@withContext null
        dest
    } catch (e: Exception) {
        null
    } finally {
        try { connection?.disconnect() } catch (_: Exception) { }
        tmp?.let { if (it.exists()) it.delete() }
    }
}

/**
 * Files an image that was read out of a page (a blob: address) into [targetDir]. The file must really be an image:
 * a page controls what its blobs contain, and this is where it would become a file the user trusts.
 */
suspend fun moveBlobImage(source: File, targetDir: File, mime: String?): File? = withContext(Dispatchers.IO) {
    try {
        if (!source.exists() || source.length() == 0L || source.length() > MAX_IMAGE_BYTES) return@withContext null
        val head = ByteArray(16)
        val n = source.inputStream().use { it.read(head) }
        if (n < 4) return@withContext null
        val looksLikeImage = (head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte()) || // jpeg
            (head[0] == 0x89.toByte() && head[1] == 'P'.code.toByte()) ||                // png
            (head[0] == 'G'.code.toByte() && head[1] == 'I'.code.toByte()) ||            // gif
            (head[0] == 'R'.code.toByte() && head[1] == 'I'.code.toByte()) ||            // webp (RIFF)
            (head[4].toInt() == 'f'.code && head[5].toInt() == 't'.code)                 // heic / avif
        if (!looksLikeImage) return@withContext null
        targetDir.mkdirs()
        val dest = File(targetDir, "img_${System.currentTimeMillis()}.${imageExtension(mime, head.copyOf(n))}")
        source.copyTo(dest, overwrite = true)
        dest
    } catch (_: Exception) {
        null
    } finally {
        try { source.delete() } catch (_: Exception) { }
    }
}
