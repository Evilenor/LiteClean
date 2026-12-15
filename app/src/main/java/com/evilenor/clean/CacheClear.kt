// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log

/**
 * Android does not let an app delete other apps' cache by itself. What it does offer is its own
 * "clear cached data" prompt (the one in Settings > Storage): one tap on OK there clears the cache of
 * every app. LiteClean opens that prompt, then scans again to show what really went.
 */
object CacheClear {
    const val REQ = 4711
    private const val TAG = "LiteClean"

    /** Below this much cache left, there is nothing worth asking the user about. */
    const val WORTH = 1L * 1024 * 1024

    /** Opens Android's cache cleaner, or the storage page when this phone has no such prompt. */
    fun open(a: Activity): Boolean {
        val tries = ArrayList<Intent>()
        if (Build.VERSION.SDK_INT >= 26) tries.add(Intent("android.os.storage.action.CLEAR_APP_CACHE"))
        tries.add(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
        for (i in tries) {
            try {
                a.startActivityForResult(i, REQ)
                return true
            } catch (e: Exception) {
                Log.w(TAG, "cache prompt ${i.action} unavailable: $e")
            }
        }
        return false
    }

    /** Explains what is about to open, so the system prompt does not come as a surprise. */
    fun explain(a: Activity, bytes: Long, onGo: () -> Unit, onSkip: () -> Unit = {}) {
        AlertDialog.Builder(a)
            .setTitle(R.string.sys_clear_title)
            .setMessage(a.getString(R.string.sys_clear_msg, Fmt.size(bytes)))
            .setPositiveButton(R.string.sys_clear_go) { _, _ -> onGo() }
            .setNegativeButton(R.string.cancel) { _, _ -> onSkip() }
            .setOnCancelListener { onSkip() }
            .show()
    }
}
