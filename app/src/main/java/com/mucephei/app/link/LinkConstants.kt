package com.mucephei.app.link

/** Names shared by every part of the Link API (see INTEGRATION.md). */
object LinkConstants {
    const val API = 1

    const val MUCEPHEI_PKG = "com.mucephei.app"
    const val COSMOSCOPE_PKG = "app.cosmoscope"
    const val CHARTED_PKG = "app.charted"
    /** Charted's share provider: the only place a picture from Charted may be read from. */
    const val CHARTED_SHARE_AUTHORITY = "app.charted.files"

    /** Provider authorities. Each app serves its own; the other calls it. */
    const val MUCEPHEI_AUTHORITY = "com.mucephei.app.link"
    const val COSMOSCOPE_AUTHORITY = "app.cosmoscope.link"

    /** Activity actions. PAIR is started for a result by the app that wants to link. */
    const val ACTION_PAIR = "app.link.v1.PAIR"
    const val ACTION_SET_WALLPAPER = "app.link.v1.SET_WALLPAPER"

    /** Bound service for answers that arrive in pieces. Messages (Messenger): the client sends ASK or CANCEL; the service replies PARTIAL then DONE. */
    const val ACTION_BIND = "app.link.v1.BIND"
    const val MSG_ASK = 1        // client -> service: Bundle "request" = the ai.ask request JSON
    const val MSG_CANCEL = 2     // client -> service: stop answering
    const val MSG_PARTIAL = 11   // service -> client: Bundle "text" = the whole answer so far
    const val MSG_DONE = 12      // service -> client: Bundle "response" = the final response JSON (ok or error)

    /** Deep link understood by Cosmoscope: cosmoscope://sky?ra=&dec=&fov=&survey=&name= */
    const val SKY_SCHEME = "cosmoscope"
    const val SKY_HOST = "sky"

    /**
     * Where a person can get Cosmoscope when it is not installed. Empty until it is published somewhere;
     * the UI then says "not installed" and offers nothing to tap. Set this when the download page exists.
     */
    const val COSMOSCOPE_INSTALL_URL = "https://github.com/mohammadsalih0/Cosmoscope/releases/latest"

    /**
     * The only content authority MuCephei will read a picture from when `notes.create` carries `image_uri`:
     * Cosmoscope's own share provider. Anything else is refused, so a linked app cannot make MuCephei read
     * content from some other provider.
     */
    const val COSMOSCOPE_SHARE_AUTHORITY = "app.cosmoscope.linkshare"

    /** Listed in `meta.hello` under "features" so a partner can tell, up front, what this MuCephei understands. */
    const val FEATURE_NOTES_IMAGE = "notes.image"

    /** Only these packages can be linked in this build. */
    val PARTNERS = setOf(COSMOSCOPE_PKG, CHARTED_PKG)

    // Scopes MuCephei can grant (what Cosmoscope may do here). Closed list: there is no "run anything" scope.
    const val SCOPE_NOTES_CREATE = "notes:create"
    const val SCOPE_NOTES_APPEND_OWN = "notes:append_own"
    const val SCOPE_NOTES_READ_ANCHORS = "notes:read_anchors"
    const val SCOPE_AI_ASK = "ai:ask"

    val DEFAULT_PARTNER_SCOPES = setOf(SCOPE_NOTES_CREATE, SCOPE_NOTES_APPEND_OWN, SCOPE_NOTES_READ_ANCHORS, SCOPE_AI_ASK)

    /** Charted only saves scans, so it may only create notes. */
    fun scopesFor(pkg: String): Set<String> =
        if (pkg == CHARTED_PKG) setOf(SCOPE_NOTES_CREATE) else DEFAULT_PARTNER_SCOPES

    fun wordsFor(pkg: String, scope: String): String =
        if (pkg == CHARTED_PKG && scope == SCOPE_NOTES_CREATE) "add new notes from your scans (private, never synced unless you change that)"
        else SCOPE_WORDS[scope] ?: scope

    /** Plain-words description of each scope, shown when linking. */
    val SCOPE_WORDS = mapOf(
        SCOPE_NOTES_CREATE to "add new notes to your Observing log (private, never synced unless you change that)",
        SCOPE_NOTES_APPEND_OWN to "add text to notes it created itself",
        SCOPE_NOTES_READ_ANCHORS to "see where in the sky your notes point (names and positions only, never note text)",
        SCOPE_AI_ASK to "ask your AI a short question about the object you are looking at"
    )
}
