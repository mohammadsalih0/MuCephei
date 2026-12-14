package com.mucephei.app.link

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.Locale
import java.util.UUID

/** MuCephei's side of talking to Cosmoscope: build "show on sky" links, open them, and ask who is linked. */
object CosmoscopeLinks {

    /**
     * Link format (decimal degrees, ICRS J2000):
     *   cosmoscope://sky?ra=325.8769&dec=58.7801&fov=1.5&survey=dss2&name=Mu%20Cephei
     * `survey` is optional: dss2, desi or decaps (see Cosmoscope's CuratedSurveys). `name` is only a label.
     */
    fun skyUri(raDeg: Double, decDeg: Double, fovDeg: Double? = null, survey: String? = null, name: String? = null): Uri {
        val b = Uri.Builder().scheme(LinkConstants.SKY_SCHEME).authority(LinkConstants.SKY_HOST)
            .appendQueryParameter("ra", fmt(raDeg)).appendQueryParameter("dec", fmt(decDeg))
        fovDeg?.let { b.appendQueryParameter("fov", fmt(it)) }
        survey?.takeIf { it.isNotBlank() }?.let { b.appendQueryParameter("survey", it) }
        name?.takeIf { it.isNotBlank() }?.let { b.appendQueryParameter("name", it.take(80)) }
        return b.build()
    }

    // Locale.ROOT: a device set to Arabic must not write other digits or a decimal comma into a link.
    private fun fmt(d: Double) = String.format(Locale.ROOT, "%.5f", d)

    /** Opens the sky at the link. Addressed to Cosmoscope only, so no other app that registered the scheme can intercept it. */
    fun openSky(context: Context, uri: Uri): Boolean {
        if (!LinkSecurity.isInstalled(context, LinkConstants.COSMOSCOPE_PKG)) {
            offerInstall(context)
            return false
        }
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(LinkConstants.COSMOSCOPE_PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "This version of Cosmoscope cannot open links yet. Please update it.", Toast.LENGTH_LONG).show()
            false
        }
    }

    /** Not installed: open the download page if there is one, otherwise say so plainly. */
    fun offerInstall(context: Context) {
        val url = LinkConstants.COSMOSCOPE_INSTALL_URL
        if (url.isBlank()) {
            Toast.makeText(context, "Cosmoscope is not installed on this phone.", Toast.LENGTH_LONG).show()
            return
        }
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            Toast.makeText(context, "Cosmoscope is not installed on this phone.", Toast.LENGTH_LONG).show()
        }
    }

    /** What Cosmoscope says about us (does it have MuCephei linked?). Null if it cannot be reached. Call off the main thread. */
    fun hello(context: Context): JsonObject? = try {
        val req = JsonObject().apply { addProperty("link", LinkConstants.API); addProperty("id", UUID.randomUUID().toString()) }
        val b: Bundle? = context.contentResolver.call(Uri.parse("content://${LinkConstants.COSMOSCOPE_AUTHORITY}"), "meta.hello", req.toString(), null)
        b?.getString("response")?.let { JsonParser.parseString(it).asJsonObject }?.takeIf { it.get("ok")?.asBoolean == true }?.getAsJsonObject("result")
    } catch (_: Exception) { null }
}
