package com.mucephei.app.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import kotlinx.coroutines.withTimeoutOrNull

/**
 * App-wide "open this link" hook. MainActivity provides one that opens the link in Oasis (the
 * built-in browser); anything rendered without a provider falls back to the system browser.
 */
val LocalLinkOpener = staticCompositionLocalOf<((String) -> Unit)?> { null }

/** Opens [url] in Oasis when an opener is installed, otherwise in whatever browser the system picks. */
fun openLink(context: Context, opener: ((String) -> Unit)?, url: String) {
    // A link into the sky atlas is not a web page. Hand it to Cosmoscope (addressed to it alone); never to a browser.
    if (url.startsWith("cosmoscope://", ignoreCase = true)) {
        // Android matches the scheme case-sensitively, so rebuild it in lower case.
        com.mucephei.app.link.CosmoscopeLinks.openSky(context, Uri.parse("cosmoscope://" + url.substring("cosmoscope://".length)))
        return
    }
    if (opener != null) {
        opener(url)
        return
    }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        e.printStackTrace()
    }
}

// Links count with or without a scheme: https://x.y, www.x.y, or a bare domain such as example.com/page.
// Bare domains must end in a real top-level domain (so "node.js" or "notes.txt" are left alone) and must not
// be part of an e-mail address or a longer word.
private const val TLDS = "com|org|net|io|ai|app|dev|co|me|tv|edu|gov|info|xyz|sa|qa|ae|uk|de|fr|es|it|nl|ru|cn|jp|in|us|ca|au|cc|ly|gl|be|ch|se|no|fi|dk|pl|br|mx|ar|tr|kr|id|sg|eg|ma|kw|bh|om|jo|lb|site|online|store|tech|blog|news|live|shop|page|link|wiki|cloud|pro|biz|fm|gg|sh|so|to|vc|ws|ee|is|ie|nz|za|ng|ke|dz|tn|ps|iq|ye|sy|sd|ly|mil|int|name|mobi|club|top|vip|art|design|studio|agency|network|digital|world|today|email|games|video|music|photo|ink|gift|fun|lol|zip"
private val URL_REGEX = Regex(
    "(?i)(?<![\\w@/.:-])((?:https?://|www\\.)[^\\s<>\"']+|(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+(?:$TLDS)(?![\\w-])(?::\\d+)?(?:/[^\\s<>\"']*)?)"
)
private const val URL_TAG = "URL"

/** Trailing punctuation that belongs to the sentence, not the link. */
private fun trimUrl(raw: String): String = raw.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '\u2019', '\u201D')

private fun normalizeUrl(raw: String): String =
    if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) raw else "https://$raw"

/** Every web link in [text], in order and without duplicates. */
fun extractUrls(text: String): List<String> =
    URL_REGEX.findAll(text).map { normalizeUrl(trimUrl(it.value)) }.distinct().toList()

/** [text] with each web link underlined and tagged, so a tap can be mapped back to its URL. */
fun linkifyText(text: String, linkColor: Color): AnnotatedString {
    val matches = URL_REGEX.findAll(text).toList()
    if (matches.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        var cursor = 0
        for (m in matches) {
            val clean = trimUrl(m.value)
            val start = m.range.first
            val end = start + clean.length
            if (start > cursor) append(text.substring(cursor, start))
            val at = length
            append(clean)
            addStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline), at, length)
            addStringAnnotation(URL_TAG, normalizeUrl(clean), at, length)
            cursor = end
        }
        if (cursor < text.length) append(text.substring(cursor))
    }
}

/**
 * Makes the links of an [AnnotatedString] tappable without swallowing other taps: a tap that
 * misses every link (or a long press) passes through, so a note card still opens, selects or drags.
 */
@Composable
fun Modifier.linkTapDetector(
    text: AnnotatedString,
    layout: () -> TextLayoutResult?
): Modifier {
    if (text.getStringAnnotations(URL_TAG, 0, text.length).isEmpty()) return this
    val context = LocalContext.current
    val opener = LocalLinkOpener.current
    val longPress = LocalViewConfiguration.current.longPressTimeoutMillis
    return this.pointerInput(text) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val up = withTimeoutOrNull(longPress) { waitForUpOrCancellation() } ?: return@awaitEachGesture
            val result = layout() ?: return@awaitEachGesture
            val offset = result.getOffsetForPosition(down.position)
            val hit = text.getStringAnnotations(URL_TAG, offset, offset).firstOrNull() ?: return@awaitEachGesture
            up.consume()
            openLink(context, opener, hit.item)
        }
    }
}

/** A [Text] whose http(s) links open in Oasis. Used for note previews in Capsule. */
@Composable
fun LinkifiedText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    linkColor: Color = MaterialTheme.colorScheme.primary
) {
    val annotated = remember(text, linkColor) { linkifyText(text, linkColor) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = annotated,
        style = style,
        color = color,
        onTextLayout = { layout = it },
        modifier = modifier.linkTapDetector(annotated) { layout }
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun LinkifiedTextPreview() {
    LinkifiedText(
        text = "Preview",
        style = androidx.compose.ui.text.TextStyle.Default,
        color = androidx.compose.ui.graphics.Color(0xFFE8A25C)
    )
}
