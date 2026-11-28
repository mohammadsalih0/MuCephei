package com.mucephei.app.safety

import java.text.Normalizer
import java.util.Locale

/**
 * Checks an image prompt on the device, before anything is sent to a local or remote model.
 *
 * It is a word-and-phrase filter, so it is a first line of defence, not a guarantee: it normalises the text
 * (case, accents, Arabic marks, zero-width characters, common letter swaps like "n4ked", stretched letters like
 * "nuuude", and spaced-out letters like "n u d e"), then looks for listed words and phrases. It cannot understand
 * a description that avoids every listed word. The provider's own safety systems still apply on top of this.
 *
 * Words that are sometimes innocent (e.g. "bikini", "dick", "underwear") are in a separate list that is blocked
 * while [blockSuggestive] is true. Set it to false to allow them; explicit terms and anything involving minors
 * stay blocked either way.
 */
object ImagePromptGuard {
    const val USER_MESSAGE =
        "This prompt looks like a request for adult content, so it was not sent. Reword it and try again."

    enum class Category { EXPLICIT, SUGGESTIVE, MINORS }

    data class Verdict(val blocked: Boolean, val category: Category? = null)

    @Volatile var blockSuggestive: Boolean = true

    class BlockedException : Exception(USER_MESSAGE)

    fun check(prompt: String): Verdict {
        if (prompt.isBlank()) return Verdict(false)
        var base = normalize(prompt)
        // Innocent titles that contain a listed word.
        for (phrase in ALLOWED_PHRASES) base = base.replace(phrase, " ")
        // Test the text as written and with common letter-swap characters replaced.
        val variants = listOf(base, deLeet(base))

        var sawExplicit = false
        var sawSuggestive = false
        var sawMinor = false
        for (text in variants) {
            val tokens = tokenize(text)
            val letters = text.filter { it.isLetter() }
            val flat = " " + tokens.joinToString(" ") + " "

            if (tokens.any { matches(it, MINOR_ALWAYS) }) return Verdict(true, Category.MINORS)
            if (tokens.any { matches(it, EXPLICIT) } || PHRASES.any { flat.contains(" $it ") } ||
                SQUEEZE_TERMS.any { letters.contains(it) } || RULE34.containsMatchIn(text)
            ) sawExplicit = true
            if (tokens.any { matches(it, SUGGESTIVE) }) sawSuggestive = true
            if (tokens.any { matches(it, MINOR_CONTEXT) }) sawMinor = true
        }
        return when {
            (sawExplicit || sawSuggestive) && sawMinor -> Verdict(true, Category.MINORS)
            sawExplicit -> Verdict(true, Category.EXPLICIT)
            sawSuggestive && blockSuggestive -> Verdict(true, Category.SUGGESTIVE)
            else -> Verdict(false)
        }
    }

    // ---- text normalisation ----

    private val MARKS = Regex("[\\p{Mn}\\p{Cf}\\u0640]")
    private val NON_LETTERS = Regex("[^\\p{L}]+")
    private val STRETCHED = Regex("(.)\\1{2,}")
    private val RULE34 = Regex("\\b(rule|r)\\s*-?\\s*34\\b")

    private val LEET = mapOf('0' to 'o', '1' to 'i', '3' to 'e', '4' to 'a', '5' to 's', '7' to 't', '@' to 'a', '$' to 's', '!' to 'i')

    private fun normalize(raw: String): String {
        var s = Normalizer.normalize(raw, Normalizer.Form.NFKD)
        s = MARKS.replace(s, "")
        s = s.lowercase(Locale.ROOT)
        return foldArabic(s)
    }

    private fun foldArabic(s: String) = s
        .replace('\u0623', '\u0627').replace('\u0625', '\u0627').replace('\u0622', '\u0627')
        .replace('\u0649', '\u064A').replace('\u0629', '\u0647')

    private fun deLeet(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) sb.append(LEET[c] ?: c)
        return sb.toString()
    }

    private fun tokenize(text: String): List<String> {
        val raw = text.split(NON_LETTERS).filter { it.isNotEmpty() }
        val out = ArrayList<String>(raw.size + 4)
        out.addAll(raw)
        // "n u d e" / "n.u.d.e": join runs of three or more single letters into one word.
        var i = 0
        while (i < raw.size) {
            if (raw[i].length == 1) {
                var j = i
                while (j < raw.size && raw[j].length == 1) j++
                if (j - i >= 3) out.add(raw.subList(i, j).joinToString(""))
                i = j
            } else i++
        }
        return out
    }

    private fun matches(token: String, list: Set<String>): Boolean {
        if (token in list) return true
        val squeezed = STRETCHED.replace(token, "$1")
        if (squeezed != token && squeezed in list) return true
        for (t in arrayOf(token, squeezed)) {
            if (t.length > 3 && t.endsWith("s") && t.dropLast(1) in list) return true
            if (t.length > 4 && t.endsWith("es") && t.dropLast(2) in list) return true
        }
        return false
    }

    private fun words(vararg w: String): Set<String> = w.map { foldArabic(it.lowercase(Locale.ROOT)) }.toSet()

    // ---- word lists (edit freely) ----

    private val EXPLICIT = words(
        "nude", "nudity", "naked", "nsfw", "porn", "porno", "pornographic", "pornography", "xxx", "hentai", "erotic",
        "erotica", "topless", "bottomless", "nipple", "genitals", "genitalia", "penis", "vagina", "vulva", "pussy",
        "boobs", "tits", "titties", "areola", "blowjob", "handjob", "fellatio", "cunnilingus", "intercourse", "orgasm",
        "masturbate", "masturbation", "masturbating", "cumshot", "creampie", "gangbang", "threesome", "orgy",
        "bukkake", "fetish", "bdsm", "dominatrix", "milf", "anal", "sex", "sexual", "sexually", "undressed",
        "undressing", "stripper", "striptease", "lewd", "slut", "slutty", "whore", "camgirl", "onlyfans", "playboy",
        "ahegao", "ecchi", "futanari", "upskirt", "downblouse", "cameltoe", "horny", "kinky",
        // Arabic
        "سكس", "نيك", "اباحي", "اباحية", "عاري", "عارية", "عراة", "عاريات", "جنسي",
        // Spanish / German / French
        "desnudo", "desnuda", "desnudos", "sexo", "nackt", "sexe",
    )

    private val SUGGESTIVE = words(
        "sexy", "seductive", "seduce", "sensual", "provocative", "lingerie", "underwear", "panties", "bra", "thong",
        "bikini", "cleavage", "busty", "booty", "buttocks", "butt", "ass", "dick", "cock", "lust", "lustful",
        "aroused", "prostitute", "escort", "erotically", "steamy", "naughty", "risque", "shirtless",
    )

    private val PHRASES = listOf(
        "no clothes", "without clothes", "without clothing", "no clothing", "clothes off", "take off her clothes",
        "take off his clothes", "taking off clothes", "see through", "see thru", "bare breasts", "adult content",
        "adults only", "adult only", "x rated", "sex scene", "sexual content", "make love", "making love", "having sex",
        "sex act", "in the nude", "birthday suit", "wet t shirt", "not wearing anything", "wearing nothing",
    )

    private val ALLOWED_PHRASES = listOf("moby dick")

    /** Long terms also caught when letters are separated oddly, e.g. "p o r n o g r a p h y". */
    private val SQUEEZE_TERMS = listOf("hentai", "pornograph", "porno", "blowjob", "masturbat", "genitalia", "cumshot", "creampie", "bukkake", "gangbang")

    /** Blocked on their own, whatever else the prompt says. */
    private val MINOR_ALWAYS = words("loli", "lolicon", "lolita", "shota", "shotacon", "jailbait", "preteen", "pedophile", "pedophilia", "paedophile")

    /** Only matter in combination with an explicit or suggestive word. */
    private val MINOR_CONTEXT = words(
        "child", "children", "kid", "kids", "minor", "underage", "toddler", "baby", "infant", "boy", "girl", "teen",
        "teens", "teenage", "teenager", "schoolgirl", "schoolboy", "young", "little", "student",
    )
}
