package com.mucephei.app.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Works out which app a shared item came from, so Capsule can sort shared notes by app.
 *
 * The app is identified by its package name:
 *  1. the sender reported by Android (Activity.referrer), which is the app the user pressed "Share" in;
 *  2. otherwise, the website in a shared link (a TikTok link means TikTok).
 *
 * Icons are never bundled (they are the apps' trademarks). The icon shown is the one of the app as it is installed on
 * this phone, read from the system and cached as a small file when the share arrives. If it is not available (for
 * example a note synced from another phone), a letter badge is shown instead.
 */
object ShareSource {
    private class Known(val pkg: String, val label: String, val hosts: List<String>)

    private val KNOWN = listOf(
        Known("com.zhiliaoapp.musically", "TikTok", listOf("tiktok.com")),
        Known("com.google.android.youtube", "YouTube", listOf("youtube.com", "youtu.be")),
        Known("com.instagram.android", "Instagram", listOf("instagram.com")),
        Known("com.instagram.barcelona", "Threads", listOf("threads.net", "threads.com")),
        Known("com.facebook.katana", "Facebook", listOf("facebook.com", "fb.watch", "fb.me")),
        Known("com.twitter.android", "X", listOf("x.com", "twitter.com", "t.co")),
        Known("com.reddit.frontpage", "Reddit", listOf("reddit.com", "redd.it")),
        Known("org.telegram.messenger", "Telegram", listOf("t.me", "telegram.me")),
        Known("com.whatsapp", "WhatsApp", listOf("wa.me", "whatsapp.com")),
        Known("com.pinterest", "Pinterest", listOf("pinterest.com", "pin.it")),
        Known("com.linkedin.android", "LinkedIn", listOf("linkedin.com", "lnkd.in")),
        Known("com.snapchat.android", "Snapchat", listOf("snapchat.com")),
        Known("com.spotify.music", "Spotify", listOf("spotify.com", "spoti.fi")),
        Known("tv.twitch.android.app", "Twitch", listOf("twitch.tv")),
        Known("xyz.blueskyweb.app", "Bluesky", listOf("bsky.app"))
    )

    /** Package names that are only a go-between (system share sheet, launcher), never a real source. */
    private fun isGoBetween(pkg: String): Boolean =
        pkg == "android" || pkg == "com.android.systemui" || pkg == "com.android.intentresolver" ||
            pkg.startsWith("com.android.launcher") || pkg.contains("nexuslauncher") ||
            pkg == "com.google.android.permissioncontroller"

    private val URL_REGEX = Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE)

    /** The package of the app that shared [intent] into this one, or null if it cannot be told. */
    fun detect(activity: Activity, intent: Intent, sharedText: String?): String? {
        val ref: Uri? = try { activity.referrer } catch (_: Throwable) { null }
        val refPkg = ref?.takeIf { it.scheme == "android-app" }?.host?.takeIf { it.isNotBlank() }
        if (refPkg == activity.packageName) return null          // shared from inside this app: no source
        if (refPkg != null && !isGoBetween(refPkg)) return refPkg
        return fromText(sharedText ?: intent.getStringExtra(Intent.EXTRA_TEXT))
    }

    private fun fromText(text: String?): String? {
        if (text.isNullOrBlank()) return null
        for (m in URL_REGEX.findAll(text)) {
            val host = try { Uri.parse(m.value.trimEnd('.', ',', ')', ']')).host?.lowercase() } catch (_: Exception) { null } ?: continue
            for (k in KNOWN) if (k.hosts.any { host == it || host.endsWith(".$it") }) return k.pkg
        }
        return null
    }

    // ── Labels and icons ──────────────────────────────────────────────────────────────────

    /** Whether the app icons are shown next to the Capsule filter (Settings > Capsule). On by default. */
    var showIcons by androidx.compose.runtime.mutableStateOf(true)
        private set

    fun loadSettings(context: Context) { showIcons = prefs(context).getBoolean("show_icons", true) }

    fun setShowIcons(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("show_icons", on).apply()
        showIcons = on
    }

    private val iconMemory = ConcurrentHashMap<String, ImageBitmap>()
    private val labelMemory = ConcurrentHashMap<String, String>()

    private fun iconFile(context: Context, pkg: String) =
        File(File(context.filesDir, "share_source_icons").apply { mkdirs() }, pkg.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".png")

    private fun prefs(context: Context) = context.getSharedPreferences("share_sources", Context.MODE_PRIVATE)

    /** Called when a share arrives: stores the app's name and icon while the system can still tell them to us. */
    fun capture(context: Context, pkg: String) {
        val pm = context.packageManager
        try {
            val label = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            prefs(context).edit().putString("label:$pkg", label).apply()
            labelMemory[pkg] = label
            val bmp = pm.getApplicationIcon(pkg).toBitmap(128, 128)
            iconFile(context, pkg).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            iconMemory[pkg] = bmp.asImageBitmap()
        } catch (_: Exception) {
            // Not visible to us: the letter badge will be used.
        }
    }

    fun label(context: Context, pkg: String): String {
        labelMemory[pkg]?.let { return it }
        val l = prefs(context).getString("label:$pkg", null)
            ?: KNOWN.firstOrNull { it.pkg == pkg }?.label
            ?: try {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (_: Exception) { null }
            ?: pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        labelMemory[pkg] = l
        return l
    }

    /** The app's icon, or null when none can be had (call off the main thread). */
    fun loadIcon(context: Context, pkg: String): ImageBitmap? {
        iconMemory[pkg]?.let { return it }
        try {
            val f = iconFile(context, pkg)
            if (f.exists()) {
                android.graphics.BitmapFactory.decodeFile(f.absolutePath)?.let {
                    return it.asImageBitmap().also { b -> iconMemory[pkg] = b }
                }
            }
        } catch (_: Exception) { }
        capture(context, pkg)
        return iconMemory[pkg]
    }
}
