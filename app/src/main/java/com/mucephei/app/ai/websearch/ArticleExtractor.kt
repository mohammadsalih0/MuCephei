package com.mucephei.app.ai.websearch

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * Pulls the readable article text out of a downloaded page: strips scripts, navigation, footers and
 * other chrome, prefers the <article>/<main> block, and keeps only real paragraphs. Pure JVM.
 */
object ArticleExtractor {
    data class Article(val title: String, val text: String)

    private const val MAX_CHARS = 30_000
    private const val MIN_USEFUL_CHARS = 250
    private const val GOOD_ENOUGH_CHARS = 800

    private const val CHROME =
        "script, style, noscript, template, iframe, svg, canvas, form, nav, footer, header, aside, " +
            "button, select, dialog, [role=navigation], [role=banner], [role=complementary], " +
            "[aria-hidden=true], .cookie, .cookies, .consent, .advert, .ads, .promo, .newsletter, " +
            ".share, .social, .comments, #comments, #cookie-banner"

    /** Null when the page has no usable text (JS-only shell, paywall, login wall...). */
    fun extract(doc: Document): Article? {
        val title = WebText.clean(
            doc.selectFirst("meta[property=og:title]")?.attr("content").orEmpty().ifBlank { doc.title() }
        )
        val description = WebText.clean(
            doc.selectFirst("meta[property=og:description], meta[name=description]")?.attr("content")
        )

        doc.select(CHROME).remove()

        var best = ""
        for (candidate in listOfNotNull(doc.selectFirst("article"), doc.selectFirst("main, [role=main]"), doc.body())) {
            val text = blocksOf(candidate)
            if (text.length >= GOOD_ENOUGH_CHARS) {
                best = text
                break
            }
            if (text.length > best.length) best = text
        }

        val withDescription =
            if (description.length > 40 && !best.contains(description.take(40))) "$description\n$best" else best
        if (withDescription.length < MIN_USEFUL_CHARS) return null
        return Article(title, WebText.truncateAtSentence(withDescription, MAX_CHARS))
    }

    private fun blocksOf(root: Element): String {
        val seen = HashSet<String>()
        val lines = ArrayList<String>()
        for (el in root.select("p, li, h2, h3")) {
            val t = WebText.clean(el.text())
            val minimum = if (el.tagName() == "h2" || el.tagName() == "h3") 15 else 40
            if (t.length >= minimum && seen.add(t)) lines += t
        }
        return lines.joinToString("\n")
    }
}
