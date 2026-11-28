package com.mucephei.app.ui.screens.oasis

import com.google.gson.annotations.SerializedName
import com.mucephei.app.util.jBool
import com.mucephei.app.util.jInt
import com.mucephei.app.util.jLong
import com.mucephei.app.util.jString
import com.mucephei.app.util.parseJsonList
import java.util.UUID

data class HistoryItem(
    @field:SerializedName("url") val url: String,
    @field:SerializedName("title") val title: String,
    @field:SerializedName("timestamp") val timestamp: Long = System.currentTimeMillis()
)

data class BookmarkItem(
    @field:SerializedName("url") val url: String,
    @field:SerializedName("title") val title: String
)

data class BrowserDownloadItem(
    @field:SerializedName("id") val id: String = UUID.randomUUID().toString(),
    @field:SerializedName("url") val url: String,
    @field:SerializedName("fileName") val fileName: String,
    @field:SerializedName("mimeType") val mimeType: String,
    @field:SerializedName("progress") var progress: Int = 0,
    @field:SerializedName("isComplete") var isComplete: Boolean = false,
    /** The download stopped before finishing (an error, or the app was closed while it ran). */
    @field:SerializedName("isFailed") val isFailed: Boolean = false,
    @field:SerializedName("destinationPath") val destinationPath: String
)

data class BrowserTab(
    @field:SerializedName("id") val id: String = UUID.randomUUID().toString(),
    @field:SerializedName("url") var url: String = "",
    @field:SerializedName("title") var title: String = "Speed Dial",
    @field:SerializedName("scrollY") var scrollY: Int = 0
)

data class SpeedDialItem(
    @field:SerializedName("title") val title: String,
    @field:SerializedName("url") val url: String,
    @field:SerializedName("subtitle") val subtitle: String = "",
    @field:SerializedName("faviconUrl") val faviconUrl: String? = null
)

// Readers for what is stored in the preferences. Each field is looked up under its real name and under the single
// letter older release builds wrote for it (a = first field, b = second...), so data from any build and from
// backups loads, and a damaged item is skipped instead of crashing the browser.

fun parseTabs(json: String?): List<BrowserTab>? = parseJsonList(json) { o ->
    BrowserTab(
        id = o.jString("id", "a") ?: UUID.randomUUID().toString(),
        url = o.jString("url", "b") ?: "",
        title = o.jString("title", "c") ?: "Speed Dial",
        scrollY = o.jInt("scrollY", "d") ?: 0
    )
}

fun parseHistory(json: String?): List<HistoryItem>? = parseJsonList(json) { o ->
    val url = o.jString("url", "a") ?: return@parseJsonList null
    HistoryItem(url = url, title = o.jString("title", "b") ?: url, timestamp = o.jLong("timestamp", "c") ?: 0L)
}

fun parseBookmarks(json: String?): List<BookmarkItem>? = parseJsonList(json) { o ->
    val url = o.jString("url", "a") ?: return@parseJsonList null
    BookmarkItem(url = url, title = o.jString("title", "b") ?: url)
}

fun parseSpeedDial(json: String?): List<SpeedDialItem>? = parseJsonList(json) { o ->
    val url = o.jString("url", "b") ?: return@parseJsonList null
    SpeedDialItem(
        title = o.jString("title", "a") ?: url,
        url = url,
        subtitle = o.jString("subtitle", "c") ?: "",
        faviconUrl = o.jString("faviconUrl", "d")
    )
}

fun parseDownloads(json: String?): List<BrowserDownloadItem>? = parseJsonList(json) { o ->
    val url = o.jString("url", "b") ?: return@parseJsonList null
    BrowserDownloadItem(
        id = o.jString("id", "a") ?: UUID.randomUUID().toString(),
        url = url,
        fileName = o.jString("fileName", "c") ?: "download",
        mimeType = o.jString("mimeType", "d") ?: "application/octet-stream",
        progress = o.jInt("progress", "e") ?: 0,
        isComplete = o.jBool("isComplete", "f") ?: false,
        isFailed = o.jBool("isFailed", "g") ?: false,
        destinationPath = o.jString("destinationPath", "h") ?: ""
    )
}

val academicSpeedDialEntries = listOf(
    SpeedDialItem("Wikipedia", "https://www.wikipedia.org", "Free online encyclopedia"),
    SpeedDialItem("WWT", "https://worldwidetelescope.org/", "Find distant planets, stars, galaxies, and more", "https://worldwidetelescope.org/favicon.ico" ),
    SpeedDialItem("Aeon", "https://aeon.co", "Deep essays on philosophy, science, and human nature"),
    SpeedDialItem("Atlas Obscura", "https://www.atlasobscura.com", "A guide to the world's hidden wonders and curious places"),
    SpeedDialItem("Nautilus", "https://nautil.us", "Science connected to culture, philosophy, and daily life"),
    SpeedDialItem("Visual Capitalist", "https://www.visualcapitalist.com", "Data-driven visuals explaining global trends and economics"),
    SpeedDialItem("Farnam Street", "https://fs.blog", "Mental models and timeless tools for better thinking"),
    SpeedDialItem("Our World in Data", "https://ourworldindata.org", "Clear research and interactive charts on global progress"),
    SpeedDialItem("The Marginalian", "https://www.themarginalian.org", "Thoughtful reflections on art, science, and what it means to live"),
    SpeedDialItem("TED-Ed", "https://ed.ted.com", "Curated, thought-provoking animated lessons on big questions"),
    SpeedDialItem("MIT OpenCourseWare", "https://ocw.mit.edu", "Free lecture notes, exams, and videos from MIT"),
    SpeedDialItem("JSTOR Daily", "https://daily.jstor.org", "Scholarly research translated into accessible cultural stories")
)

/** Asks Oasis to open [url]. [nonce] makes two requests for the same address distinct. */
data class OasisOpenRequest(val url: String, val nonce: Long = System.nanoTime())


/** The one method pages may call (window.OasisScroll.s()) to say that something inside them scrolled. */
class OasisScrollBridge(private val onScroll: () -> Unit) {
    @android.webkit.JavascriptInterface
    fun s() = onScroll()
}
