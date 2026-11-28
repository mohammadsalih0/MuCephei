package com.mucephei.app.ai

import com.mucephei.app.ai.websearch.WebHttp
import com.mucephei.app.data.model.MediaItem
import com.mucephei.app.data.model.MediaItemType
import com.mucephei.app.data.model.MediaMetadata
import com.mucephei.app.util.inlineImageToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import kotlin.coroutines.coroutineContext

/** A brainstorming session built from the user's interest tags: AI-written ideas plus free-to-use pictures. */
object Brainstorm {

    class FetchedImage(val item: MediaItem, val credit: String)

    fun prompt(tags: List<String>, focus: String): String = buildString {
        append("You are a creative brainstorming partner. The person is interested in: ")
        append(tags.joinToString("; ")).append(".\n")
        if (focus.isNotBlank()) append("Today they want to think about: ").append(focus.trim()).append(".\n")
        append(
            "Write a brainstorming session in Markdown. Start with one title line beginning with \"# \". Then write 3 sections, " +
                "each starting with \"## \" and a short heading, each with 3 or 4 bullet ideas (\"- \"). An idea is one or two " +
                "sentences, concrete and practical, that combines two of the interests or takes one in a surprising direction. " +
                "Finish with a section \"## Questions to explore\" holding 3 questions. No introduction and no closing remarks.\n\nAssistant:"
        )
    }

    fun titleOf(markdown: String): String =
        markdown.lineSequence().firstOrNull { it.trimStart().startsWith("# ") }
            ?.trim()?.removePrefix("# ")?.trim('*', ' ', '"')?.take(80).orEmpty()

    /**
     * Up to [max] pictures for the [queries], one per query. Only files that Wikimedia Commons marks as not
     * copyrighted (public domain / CC0) are kept. Saved into [mediaDir]; each comes with a credit line.
     */
    suspend fun fetchImages(queries: List<String>, mediaDir: File, max: Int, onStatus: (String) -> Unit): List<FetchedImage> =
        withContext(Dispatchers.IO) {
            val out = ArrayList<FetchedImage>()
            val usedTitles = HashSet<String>()
            for (q in queries) {
                if (out.size >= max) break
                coroutineContext.ensureActive()
                onStatus("Finding a picture for \u201C$q\u201D\u2026")
                try {
                    findOne(q, usedTitles, mediaDir, out.size)?.let { out += it }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // One failed search must not lose the whole session.
                }
            }
            out
        }

    private fun findOne(query: String, used: MutableSet<String>, dir: File, index: Int): FetchedImage? {
        val url = "https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6" +
            "&gsrlimit=12&gsrsearch=" + URLEncoder.encode("$query filetype:bitmap", "UTF-8") +
            "&prop=imageinfo&iiprop=url%7Cmime%7Cextmetadata&iiurlwidth=1024" +
            "&iiextmetadatafilter=LicenseShortName%7CArtist%7CCopyrighted"
        val res = WebHttp.get(url, timeoutMs = 10_000, accept = "application/json")
        if (res.code !in 200..299) return null
        val pages = JSONObject(res.text()).optJSONObject("query")?.optJSONObject("pages") ?: return null
        val keys = pages.keys()
        while (keys.hasNext()) {
            val page = pages.optJSONObject(keys.next()) ?: continue
            val title = page.optString("title")
            if (title.isBlank() || title in used) continue
            val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
            val mime = info.optString("mime")
            if (mime != "image/jpeg" && mime != "image/png") continue
            val meta = info.optJSONObject("extmetadata")
            val license = meta?.optJSONObject("LicenseShortName")?.optString("value").orEmpty()
            val copyrighted = meta?.optJSONObject("Copyrighted")?.optString("value").orEmpty()
            val free = copyrighted.equals("False", true) ||
                license.startsWith("Public domain", true) || license.startsWith("CC0", true) || license.startsWith("PD", true)
            if (!free) continue
            val thumb = info.optString("thumburl").ifBlank { info.optString("url") }
            if (thumb.isBlank()) continue
            val img = WebHttp.get(thumb, timeoutMs = 15_000, maxBytes = 6_000_000, accept = "image/*")
            if (img.code !in 200..299 || img.bytes.size < 2_000) continue
            val ext = if (mime == "image/png") "png" else "jpg"
            val file = File(dir, "brainstorm_${System.currentTimeMillis()}_$index.$ext")
            file.writeBytes(img.bytes)
            used += title
            val artist = meta?.optJSONObject("Artist")?.optString("value").orEmpty().replace(Regex("<[^>]*>"), "").trim()
            val shown = title.removePrefix("File:")
            val credit = "$shown \u2013 ${artist.ifBlank { "unknown author" }} \u2013 ${license.ifBlank { "public domain" }} \u2013 " +
                "https://commons.wikimedia.org/wiki/" + URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("%3A", ":")
            val item = MediaItem(
                type = MediaItemType.PHOTO,
                uri = file.absolutePath,
                metadata = MediaMetadata(title = shown.take(60), fileName = file.name, mimeType = mime)
            )
            return FetchedImage(item, credit)
        }
        return null
    }

    /** Puts one image line under each "## " heading, in order, and lists the credits at the end. */
    fun assemble(markdown: String, images: List<FetchedImage>): String {
        if (images.isEmpty()) return markdown.trim()
        val queue = ArrayDeque(images)
        val sb = StringBuilder()
        var placed = false
        for (line in markdown.trim().lines()) {
            sb.append(line).append('\n')
            if (line.startsWith("## ") && queue.isNotEmpty()) {
                sb.append(inlineImageToken(queue.removeFirst().item.id)).append('\n')
                placed = true
            }
        }
        if (!placed) {
            // No headings to hang pictures on: put them after the opening lines.
            val head = markdown.trim().lines()
            sb.clear()
            sb.append(head.first()).append('\n')
            queue.clear(); queue.addAll(images)
            while (queue.isNotEmpty()) sb.append(inlineImageToken(queue.removeFirst().item.id)).append('\n')
            head.drop(1).forEach { sb.append(it).append('\n') }
        } else if (queue.isNotEmpty()) {
            while (queue.isNotEmpty()) sb.append(inlineImageToken(queue.removeFirst().item.id)).append('\n')
        }
        sb.append("\n## Image credits\n")
        images.forEach { sb.append("- ").append(it.credit).append('\n') }
        return sb.toString().trimEnd()
    }
}
