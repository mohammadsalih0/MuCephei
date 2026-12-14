package com.mucephei.app.link

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** What each linked app is allowed to do here. Stored on this phone only. */
data class LinkGrant(
    val pkg: String,
    /** Certificate digests seen when the person linked. A different certificate later means it is no longer this app. */
    val certs: Set<String>,
    val scopes: Set<String>,
    val since: Long,
    val lastUsed: Long = 0L
)

object LinkGrants {
    private const val PREFS = "link_grants"
    private const val KEY = "grants"
    private const val KEY_REMOTE_AI = "allow_remote_ai"
    private val gson = Gson()
    private val type = object : TypeToken<List<LinkGrant>>() {}.type

    @Synchronized
    fun all(context: Context): List<LinkGrant> = try {
        gson.fromJson<List<LinkGrant>>(prefs(context).getString(KEY, null) ?: "[]", type) ?: emptyList()
    } catch (_: Exception) { emptyList() }

    /** The grant for [pkg], only if the app is still signed with the key it was linked with. */
    fun valid(context: Context, pkg: String): LinkGrant? {
        val g = all(context).firstOrNull { it.pkg == pkg } ?: return null
        val now = LinkSecurity.certDigests(context, pkg)
        return g.takeIf { now.isNotEmpty() && now == it.certs }
    }

    @Synchronized
    fun link(context: Context, pkg: String, scopes: Set<String>) {
        val certs = LinkSecurity.certDigests(context, pkg)
        if (certs.isEmpty()) return
        val rest = all(context).filter { it.pkg != pkg }
        save(context, rest + LinkGrant(pkg, certs, scopes, System.currentTimeMillis()))
    }

    @Synchronized
    fun revoke(context: Context, pkg: String) = save(context, all(context).filter { it.pkg != pkg })

    @Synchronized
    fun touch(context: Context, pkg: String) {
        save(context, all(context).map { if (it.pkg == pkg) it.copy(lastUsed = System.currentTimeMillis()) else it })
    }

    /** Linked apps may use the AI provider the person configured (online). On by default; the person can switch it off. */
    fun allowRemoteAi(context: Context): Boolean = prefs(context).getBoolean(KEY_REMOTE_AI, true)
    fun setAllowRemoteAi(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEY_REMOTE_AI, on).apply()

    private fun save(context: Context, list: List<LinkGrant>) = prefs(context).edit().putString(KEY, gson.toJson(list)).apply()
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
