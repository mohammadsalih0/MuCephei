package com.mucephei.app.link

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import com.mucephei.app.MuCepheiApplication
import java.util.concurrent.TimeUnit

/**
 * The door other apps knock on: `ContentResolver.call(content://com.mucephei.app.link, "<op>", "<request json>", null)`.
 * The answer is in the "response" string of the returned Bundle. Only call() is served; there is no data to query,
 * insert, update or delete through this provider, and it hands out no files.
 */
class LinkProvider : ContentProvider() {

    // Runs before Application.onCreate: it must not touch the database or anything else yet.
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context ?: return null
        val reply = try {
            val app = ctx.applicationContext as? MuCepheiApplication
            // Startup order in MuCepheiApplication matters (restore and repair before the database opens): wait for it.
            if (app == null || !app.linkReady.await(3, TimeUnit.SECONDS)) {
                LinkRouter.err(null, "unavailable", "MuCephei is still starting. Try again in a moment.", "starting")
            } else {
                val callers = LinkSecurity.packagesForUid(ctx, Binder.getCallingUid())
                LinkRouter.handle(ctx, callers, method, arg.orEmpty())
            }
        } catch (e: Throwable) {
            LinkRouter.err(null, "failed", "MuCephei could not complete that.")
        }
        return Bundle().apply { putString("response", reply.toString()) }
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0
}
