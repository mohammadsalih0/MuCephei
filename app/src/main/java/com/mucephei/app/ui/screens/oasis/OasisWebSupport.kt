package com.mucephei.app.ui.screens.oasis

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.HttpAuthHandler
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.ui.components.GlassButton
import com.mucephei.app.ui.components.GlassConfirmDialog
import com.mucephei.app.ui.components.GlassDialog
import com.mucephei.app.ui.components.GlassTextField
import com.mucephei.app.ui.components.glassAccent
import java.util.concurrent.ConcurrentHashMap

/** Search engines the address bar can use, and the user's choice (kept with the other Oasis preferences). */
object OasisSearch {
    enum class Engine(val label: String, val template: String) {
        GOOGLE("Google", "https://www.google.com/search?q=%s"),
        DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
        BING("Bing", "https://www.bing.com/search?q=%s"),
        BRAVE("Brave", "https://search.brave.com/search?q=%s"),
        ECOSIA("Ecosia", "https://www.ecosia.org/search?q=%s"),
        STARTPAGE("Startpage", "https://www.startpage.com/do/search?q=%s")
    }

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("oasis_browser_prefs", Context.MODE_PRIVATE)

    fun engine(c: Context): Engine =
        Engine.values().firstOrNull { it.name == prefs(c).getString("search_engine", null) } ?: Engine.GOOGLE

    fun setEngine(c: Context, e: Engine) = prefs(c).edit().putString("search_engine", e.name).apply()

    fun urlFor(c: Context, query: String): String = engine(c).template.replace("%s", Uri.encode(query))

    fun blockPopups(c: Context) = prefs(c).getBoolean("block_popups", true)
    fun setBlockPopups(c: Context, on: Boolean) = prefs(c).edit().putBoolean("block_popups", on).apply()
}

/**
 * Called by pages to hand over a blob in pieces, so a big file never has to fit in one string. Only answers to
 * one-time tokens that Oasis issued itself.
 */
class OasisBlobBridge(
    private val onChunk: (token: String, index: Int, base64: String, last: Boolean, mime: String) -> Unit,
    private val onFail: (token: String) -> Unit
) {
    @JavascriptInterface
    fun chunk(token: String, index: Int, base64: String, last: Boolean, mime: String) = onChunk(token, index, base64, last, mime)

    @JavascriptInterface
    fun fail(token: String) = onFail(token)
}

/** A blob being received: the file it is written to, and either a name for it or someone waiting for the file. */
class BlobSession(
    val file: java.io.File,
    val suggestedName: String?,
    val waiter: kotlinx.coroutines.CompletableDeferred<java.io.File?>?,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Runs in every page before its own scripts. Pages build a file in memory, point a hidden link at it
 * (URL.createObjectURL) and revoke the address almost at once; by the time the browser reports the download and
 * we ask for the bytes, the address is gone. This keeps the most recent blobs reachable, and delays revoking.
 */
const val BLOB_HOOK_JS = """(function(){if(window.__oasisBlobHook)return;window.__oasisBlobHook=true;
var store=window.__oasisBlobStore={},keys=[];
var oc=URL.createObjectURL,orv=URL.revokeObjectURL;
URL.createObjectURL=function(o){var u=oc.apply(URL,arguments);
try{if(o instanceof Blob&&o.size<=67108864){store[u]=o;keys.push(u);while(keys.length>8){delete store[keys.shift()];}}}catch(e){}
return u;};
URL.revokeObjectURL=function(u){var a=arguments;setTimeout(function(){try{orv.apply(URL,a);}catch(e){}},20000);};
})();"""

/**
 * Runs in every page before its own scripts. Passkeys are switched off in this browser (see the WebView settings in
 * Oasis.kt), so pages are told no platform authenticator exists. Sites such as Facebook then skip the
 * "Use face scan, fingerprint or screen lock" step and offer a password instead of starting a WebAuthn request.
 */
const val PASSKEY_OFF_JS = """(function(){try{var P=window.PublicKeyCredential;if(!P)return;
var no=function(){return Promise.resolve(false);};
try{P.isUserVerifyingPlatformAuthenticatorAvailable=no;}catch(e){}
try{P.isConditionalMediationAvailable=no;}catch(e){}
})();"""

/**
 * Reads the blob at [url] inside the page and sends it back through OasisBlob in pieces of 768 KB (a multiple of
 * three bytes, so the base64 of each piece stands alone). [url], [token] and [mime] are cleaned first: they are
 * placed inside quotes in a script.
 */
fun blobReadJs(url: String, token: String, mime: String): String {
    fun clean(v: String) = v.replace("\\", "").replace("'", "").replace("\n", "").replace("\r", "")
    return "(function(u,t,m){function fail(){try{OasisBlob.fail(t);}catch(e){}}" +
        "function go(b){var size=b.size,CH=786432,i=0,idx=0;" +
        "if(size===0){try{OasisBlob.chunk(t,0,'',true,m||b.type||'');}catch(e){}return;}" +
        "function next(){var end=Math.min(i+CH,size),r=new FileReader();" +
        "r.onloadend=function(){var s=String(r.result),c=s.indexOf(','),last=end>=size;" +
        "try{OasisBlob.chunk(t,idx,s.substring(c+1),last,m||b.type||'');}catch(e){return;}" +
        "idx++;i=end;if(!last)setTimeout(next,0);};" +
        "r.onerror=fail;r.readAsDataURL(b.slice(i,end));}next();}" +
        "var st=(window.__oasisBlobStore||{})[u];if(st){go(st);return;}" +
        "try{var x=new XMLHttpRequest();x.open('GET',u,true);x.responseType='blob';" +
        "x.onload=function(){if(x.status===0||(x.status>=200&&x.status<300)){go(x.response);}else{fail();}};x.onerror=fail;x.send();}catch(e){fail();}" +
        "})('${clean(url)}','${clean(token)}','${clean(mime)}');"
}

/**
 * Turns a link that is not a web address (tg://, fb://, intent://, market://) into something another app may
 * open, or null when it is not acceptable. A page may only ask to *show something* in another app: the target
 * component, selector, extras and any permission-granting flags the link carries are all dropped.
 */
fun buildExternalIntent(url: String): android.content.Intent? {
    val intent = try {
        if (url.startsWith("intent:", ignoreCase = true)) {
            android.content.Intent.parseUri(url, android.content.Intent.URI_INTENT_SCHEME)
        } else {
            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
        }
    } catch (_: Exception) {
        return null
    }
    if (intent.action != null && intent.action != android.content.Intent.ACTION_VIEW) return null
    val scheme = intent.data?.scheme?.lowercase()
    if (scheme == null || scheme in setOf("file", "content", "javascript", "data", "blob", "about", "android-app")) return null
    intent.action = android.content.Intent.ACTION_VIEW
    intent.component = null
    intent.selector = null
    intent.sourceBounds = null
    intent.replaceExtras(null as android.os.Bundle?)
    intent.flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK
    intent.addCategory(android.content.Intent.CATEGORY_BROWSABLE)
    return intent
}

/** The page-supplied web address to use when the app is not installed (intent:// links carry one), if any. */
fun externalFallbackUrl(url: String): String? {
    if (!url.startsWith("intent:", ignoreCase = true)) return null
    return try {
        android.content.Intent.parseUri(url, android.content.Intent.URI_INTENT_SCHEME)
            .getStringExtra("browser_fallback_url")?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    } catch (_: Exception) { null }
}

/** What the browser shows on top of the page: dialogs and bars driven by the WebView's callbacks. */
class OasisHost {
    // Fullscreen video
    var customView by mutableStateOf<View?>(null)
    var customViewCallback: WebChromeClient.CustomViewCallback? = null

    fun exitFullscreen() {
        val cb = customViewCallback
        customViewCallback = null
        customView = null
        try { cb?.onCustomViewHidden() } catch (_: Exception) { }
    }

    // <input type=file>
    var fileCallback: ValueCallback<Array<Uri>>? = null
    var launchChooser: (Intent) -> Unit = {}

    // Camera / microphone / location asked by a site
    class SiteRequest(val origin: String, val what: String, val allow: () -> Unit, val deny: () -> Unit)
    var siteRequest by mutableStateOf<SiteRequest?>(null)
    val siteGrants = HashSet<String>() // "origin|what", for this session only

    // alert() / confirm() / prompt()
    enum class JsKind { ALERT, CONFIRM, PROMPT }
    class JsDialogRequest(
        val kind: JsKind, val origin: String, val message: String, val default: String?,
        val ok: (String?) -> Unit, val cancel: () -> Unit
    )
    var jsDialog by mutableStateOf<JsDialogRequest?>(null)

    // HTTP sign-in (basic / digest)
    class AuthRequest(val host: String, val realm: String?, val handler: HttpAuthHandler)
    var auth by mutableStateOf<AuthRequest?>(null)

    // Long press on a link
    var linkUrl by mutableStateOf<String?>(null)

    // Find in page
    var findOpen by mutableStateOf(false)
    var findQuery by mutableStateOf("")
    var findIndex by mutableIntStateOf(0)
    var findTotal by mutableIntStateOf(0)

    // Tabs shown as a desktop site, and the two user agents
    val desktopTabs = mutableStateListOf<String>()
    var mobileUa: String = ""
    var desktopUa: String = ""

    // Blob downloads waiting for the page's answer
    val blobTokens = ConcurrentHashMap<String, Long>()

    // One-time offer to turn on an autofill service (fingerprint / face sign-in through the system)
    var autofillHint by mutableStateOf(false)

    /** Leaves nothing hanging when the browser goes away: pending pickers, prompts and fullscreen video. */
    fun release() {
        try { fileCallback?.onReceiveValue(null) } catch (_: Exception) { }
        fileCallback = null
        siteRequest?.deny?.invoke(); siteRequest = null
        jsDialog?.cancel?.invoke(); jsDialog = null
        auth?.handler?.cancel(); auth = null
        exitFullscreen()
        linkUrl = null
        findOpen = false
        autofillHint = false
    }
}

fun Context.findActivity(): android.app.Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return null
}

private fun String.htmlEscaped() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** A readable page for a load that failed, with a button that tries the address again. */
fun oasisErrorHtml(url: String, headline: String, detail: String): String {
    val u = url.htmlEscaped()
    return """
<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<style>
:root{color-scheme:light dark}
body{font-family:sans-serif;margin:0;padding:48px 28px;line-height:1.5;background:#fff;color:#222}
@media (prefers-color-scheme:dark){body{background:#121212;color:#e6e6e6}a.b{background:#8ab4f8;color:#111}}
h1{font-size:22px;margin:0 0 8px}p{margin:6px 0;opacity:.8;word-break:break-word}
a.b{display:inline-block;margin-top:22px;padding:12px 22px;border-radius:24px;background:#1a73e8;color:#fff;text-decoration:none}
</style></head><body>
<h1>${headline.htmlEscaped()}</h1><p>${detail.htmlEscaped()}</p><p>$u</p>
<a class="b" href="$u">Try again</a>
</body></html>
""".trimIndent()
}

/** Dialogs, the fullscreen player and the link menu. Put it last inside Oasis's root layout so it sits on top. */
@Composable
fun OasisHostOverlays(
    host: OasisHost,
    onOpenLinkHere: (String) -> Unit,
    onOpenLinkInNewTab: (String) -> Unit,
    onSaveLinkToNote: (String) -> Unit
) {
    val context = LocalContext.current

    // ---- Fullscreen video ----
    host.customView?.let { v ->
        val activity = context.findActivity()
        DisposableEffect(v) {
            val controller = activity?.window?.let { WindowCompat.getInsetsController(it, it.decorView) }
            val previousOrientation = activity?.requestedOrientation
            controller?.hide(WindowInsetsCompat.Type.systemBars())
            // Video is watched sideways; the phone's own orientation setting comes back when it ends.
            try { activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE } catch (_: Exception) { }
            onDispose {
                controller?.show(WindowInsetsCompat.Type.navigationBars())
                try { if (previousOrientation != null) activity?.requestedOrientation = previousOrientation } catch (_: Exception) { }
            }
        }
        BackHandler { host.exitFullscreen() }
        AndroidView(
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    (v.parent as? ViewGroup)?.removeView(v)
                    addView(v, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                }
            },
            onRelease = { (it as? ViewGroup)?.removeAllViews() },
            modifier = Modifier.fillMaxSize().zIndex(20f)
        )
    }

    // ---- Camera / microphone / location ----
    host.siteRequest?.let { req ->
        GlassConfirmDialog(
            title = "Allow ${req.origin}?",
            message = "This site wants to use ${req.what}. You can change your mind at any time by closing the tab.",
            confirmLabel = "Allow",
            destructive = false,
            onConfirm = { host.siteRequest = null; host.siteGrants.add("${req.origin}|${req.what}"); req.allow() },
            onDismiss = { host.siteRequest = null; req.deny() }
        )
    }

    // ---- alert / confirm / prompt ----
    host.jsDialog?.let { d ->
        var text by remember(d) { mutableStateOf(d.default ?: "") }
        GlassDialog(
            title = d.origin.ifBlank { "This page says" },
            onDismiss = { host.jsDialog = null; d.cancel() },
            footer = {
                if (d.kind != OasisHost.JsKind.ALERT) {
                    GlassButton(text = "Cancel", onClick = { host.jsDialog = null; d.cancel() }, modifier = Modifier.weight(1f))
                }
                GlassButton(
                    text = "OK",
                    onClick = { host.jsDialog = null; d.ok(if (d.kind == OasisHost.JsKind.PROMPT) text else null) },
                    modifier = Modifier.weight(1f),
                    filled = true
                )
            }
        ) {
            Text(d.message, style = HandwritingTypography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            if (d.kind == OasisHost.JsKind.PROMPT) {
                GlassTextField(value = text, onValueChange = { text = it }, label = "")
            }
        }
    }

    // ---- HTTP sign-in ----
    host.auth?.let { a ->
        var user by remember(a) { mutableStateOf("") }
        var pass by remember(a) { mutableStateOf("") }
        GlassDialog(
            title = "Sign in to ${a.host}",
            subtitle = a.realm?.takeIf { it.isNotBlank() },
            onDismiss = { host.auth = null; a.handler.cancel() },
            footer = {
                GlassButton(text = "Cancel", onClick = { host.auth = null; a.handler.cancel() }, modifier = Modifier.weight(1f))
                GlassButton(
                    text = "Sign in",
                    onClick = { host.auth = null; a.handler.proceed(user, pass) },
                    modifier = Modifier.weight(1f),
                    filled = true
                )
            }
        ) {
            GlassTextField(value = user, onValueChange = { user = it }, label = "User name")
            GlassTextField(
                value = pass,
                onValueChange = { pass = it },
                label = "Password",
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Password
            )
        }
    }

    // ---- Offer to turn on autofill (one time) ----
    if (host.autofillHint) {
        GlassConfirmDialog(
            title = "Sign in faster with fingerprint or face",
            message = "Turn on an autofill service (for example Google) and Android will fill saved passwords into " +
                "sign-in pages after a fingerprint or face check. Passkeys are not available in this browser.",
            confirmLabel = "Open settings",
            destructive = false,
            onConfirm = { host.autofillHint = false; OasisAutofill.openSettings(context) },
            onDismiss = { host.autofillHint = false }
        )
    }

    // ---- Link menu ----
    host.linkUrl?.let { url ->
        fun close() { host.linkUrl = null }
        GlassDialog(
            title = "Link",
            subtitle = url.take(120),
            onDismiss = ::close,
            footer = { GlassButton(text = "Close", onClick = ::close, modifier = Modifier.weight(1f)) }
        ) {
            GlassButton(text = "Open", onClick = { close(); onOpenLinkHere(url) }, modifier = Modifier.fillMaxWidth())
            GlassButton(text = "Open in new tab", onClick = { close(); onOpenLinkInNewTab(url) }, modifier = Modifier.fillMaxWidth())
            GlassButton(
                text = "Copy link",
                onClick = {
                    close()
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Link", url))
                    Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            )
            GlassButton(
                text = "Share link",
                onClick = { close(); shareText(context, url) },
                modifier = Modifier.fillMaxWidth()
            )
            GlassButton(text = "Save link to a note", onClick = { close(); onSaveLinkToNote(url) }, modifier = Modifier.fillMaxWidth())
            GlassButton(
                text = "Open in another app",
                onClick = { close(); openExternally(context, url) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

fun shareText(context: Context, text: String) {
    try {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
    }
}

/** Hands [url] to another app (any browser but this one, ideally). */
fun openExternally(context: Context, url: String) {
    val scheme = Uri.parse(url).scheme?.lowercase()
    if (scheme != "http" && scheme != "https") {
        Toast.makeText(context, "No app can open this", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        val chooser = Intent.createChooser(view, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    } catch (_: Exception) {
        Toast.makeText(context, "No app can open this", Toast.LENGTH_SHORT).show()
    }
}

/**
 * Biometric sign-in for websites goes through the system autofill service (for example Google Password Manager,
 * which can require fingerprint / face before it fills a saved password). Passkeys are not available in this
 * browser, so this is the way a fingerprint or face check reaches a login form.
 */
object OasisAutofill {
    private const val PREFS = "oasis_browser_prefs"
    private const val KEY_HINT_SHOWN = "autofill_hint_shown"

    /** True when the phone supports autofill and the user has an autofill service switched on. */
    fun serviceEnabled(c: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 26) return true // nothing we could offer; stay quiet
        return try {
            val m = c.getSystemService(android.view.autofill.AutofillManager::class.java)
            m == null || !m.isAutofillSupported || m.hasEnabledAutofillServices()
        } catch (_: Throwable) { true }
    }

    fun hintAlreadyShown(c: Context) =
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_HINT_SHOWN, false)

    fun markHintShown(c: Context) =
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_HINT_SHOWN, true).apply()

    /** Opens the system screen where the autofill service is chosen. */
    fun openSettings(c: Context) {
        try {
            c.startActivity(
                Intent(android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:" + c.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            Toast.makeText(c, "Open Settings \u203a Passwords & accounts \u203a Autofill service", Toast.LENGTH_LONG).show()
        }
    }
}

/** JS: does the page currently show a password field? (answers "true" or "false") */
const val HAS_PASSWORD_FIELD_JS = "(function(){try{return !!document.querySelector('input[type=password]');}catch(e){return false;}})()"

/** The find-in-page bar: search box, match counter, previous / next / close. */
@Composable
fun OasisFindBar(
    host: OasisHost,
    onQueryChange: (String) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = glassAccent()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
            .padding(start = 12.dp, end = 4.dp)
    ) {
        androidx.compose.foundation.text.BasicTextField(
            value = host.findQuery,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = HandwritingTypography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(accent),
            modifier = Modifier.weight(1f).padding(vertical = 10.dp),
            decorationBox = { inner ->
                if (host.findQuery.isEmpty()) {
                    Text("Find in page", style = HandwritingTypography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                }
                inner()
            }
        )
        if (host.findQuery.isNotEmpty()) {
            Text(
                text = if (host.findTotal == 0) "0/0" else "${host.findIndex + 1}/${host.findTotal}",
                style = HandwritingTypography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }
        IconButton(onClick = onPrevious) { Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match", tint = accent) }
        IconButton(onClick = onNext) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match", tint = accent) }
        IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Close", tint = accent) }
    }
}

/** A desktop Chrome user agent that keeps the engine version of the real one. */
fun desktopUserAgent(mobile: String): String {
    val chrome = Regex("Chrome/[\\d.]+").find(mobile)?.value ?: "Chrome/120.0.0.0"
    return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Safari/537.36"
}

/** Reads a data: address into its bytes and mime type, or null when it is malformed. */
fun decodeDataUrl(url: String): Pair<ByteArray, String?>? = try {
    val comma = url.indexOf(',')
    if (!url.startsWith("data:") || comma < 0) null
    else {
        val meta = url.substring(5, comma)
        val body = url.substring(comma + 1)
        val mime = meta.substringBefore(';').ifBlank { null }
        val bytes = if (meta.contains(";base64")) android.util.Base64.decode(body, android.util.Base64.DEFAULT)
        else Uri.decode(body).toByteArray()
        bytes to mime
    }
} catch (_: Exception) {
    null
}

/**
 * Finds the picture under a long press. Many sites (Facebook among them) draw photos as backgrounds, or put an
 * invisible layer over the <img>, so the browser's own hit test does not see an image there. [x] and [y] are in
 * CSS pixels. Answers with an address, or an empty string. Small pictures (icons, avatars) are ignored.
 */
fun imageUnderFingerJs(x: Float, y: Float): String =
    "(function(x,y){try{var els=document.elementsFromPoint(x,y)||[];" +
        "for(var i=0;i<els.length;i++){var e=els[i],r=e.getBoundingClientRect();" +
        "if(r.width<96||r.height<96)continue;" +
        "if(e.tagName==='IMG'){var s=e.currentSrc||e.src;if(s)return s;}" +
        "if(e.tagName==='VIDEO'&&e.poster)return e.poster;" +
        "var bg=getComputedStyle(e).backgroundImage;" +
        "if(bg&&bg!=='none'){var m=/url\\([\"']?([^\"')]+)[\"']?\\)/.exec(bg);if(m)return new URL(m[1],document.baseURI).href;}" +
        "}}catch(err){}return '';})(" + x + "," + y + ")"

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisHostOverlaysPreview() {
    OasisHostOverlays(
        host = OasisHost(),
        onOpenLinkHere = {},
        onOpenLinkInNewTab = {},
        onSaveLinkToNote = {}
    )
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun OasisFindBarPreview() {
    OasisFindBar(
        host = OasisHost(),
        onQueryChange = {},
        onNext = {},
        onPrevious = {},
        onClose = {}
    )
}
