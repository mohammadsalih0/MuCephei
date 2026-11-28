package com.mucephei.app.util

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** Helpers for making Oasis the system's default browser (it declares http/https in the manifest). */
object DefaultBrowser {

    /** True when this app currently handles web links by default. */
    fun isDefault(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 29) {
            val rm = context.getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER)) return rm.isRoleHeld(RoleManager.ROLE_BROWSER)
        }
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("http://www.example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        val resolved = context.packageManager.resolveActivity(probe, 0)
        return resolved?.activityInfo?.packageName == context.packageName
    }

    /** Shows the system's "set as default browser" prompt, or the default apps screen on older Android. */
    fun request(context: Context) {
        val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
        val launcher = activity ?: context
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val rm = context.getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER) && activity != null) {
                    if (!rm.isRoleHeld(RoleManager.ROLE_BROWSER)) {
                        activity.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER), 4242)
                        return
                    }
                }
            }
            val intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
            if (activity == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            launcher.startActivity(intent)
        } catch (e: Exception) {
            try {
                launcher.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) { }
        }
    }
}
