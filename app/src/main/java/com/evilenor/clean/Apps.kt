// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.annotation.TargetApi
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager

/** One installed app with the space it uses. Sizes are -1 when the system does not tell them. */
class AppRow(
    val pkg: String,
    val label: String,
    val icon: Drawable?,
    val cache: Long,
    val total: Long,
    val system: Boolean,
)

/** The cache of one app, as reported by the system. */
class AppCache(val pkg: String, val label: String, val bytes: Long)

/** Per-app storage numbers (API 26+, needs the "usage access" special permission). */
object Apps {

    /** Every app has a near-empty cache folder; below this it is not worth listing. */
    const val MIN_CACHE = 64L * 1024

    fun statsSupported(): Boolean = Build.VERSION.SDK_INT >= 26

    /**
     * Installed web browsers: every app that can open an https link as a web page. Their cache holds
     * pages and images, so people often want to keep it for faster loading.
     */
    fun browsers(ctx: Context): Set<String> = try {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        val flags = if (Build.VERSION.SDK_INT >= 23) PackageManager.MATCH_ALL else 0
        ctx.packageManager.queryIntentActivities(i, flags).mapTo(HashSet()) { it.activityInfo.packageName }
    } catch (_: Exception) {
        emptySet()
    }

    /**
     * Apps with a cache worth cleaning, biggest first. Empty when usage access is missing.
     * LiteClean's own cache is left out (it is cleared separately). Call from a background thread.
     */
    fun caches(ctx: Context): List<AppCache> {
        if (!hasUsageAccess(ctx)) return emptyList()
        val pm = ctx.packageManager
        val out = ArrayList<AppCache>()
        for (ai in pm.getInstalledApplications(0)) {
            if (ai.packageName == ctx.packageName) continue
            val c = stats(ctx, ai.packageName)?.get(0) ?: continue
            if (c < MIN_CACHE) continue
            val label = try {
                pm.getApplicationLabel(ai).toString()
            } catch (_: Exception) {
                ai.packageName
            }
            out.add(AppCache(ai.packageName, label, c))
        }
        out.sortByDescending { it.bytes }
        return out
    }

    @Suppress("DEPRECATION")
    fun hasUsageAccess(ctx: Context): Boolean {
        if (!statsSupported()) return false
        return try {
            val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val op = "android:get_usage_stats"
            val mode = if (Build.VERSION.SDK_INT >= 29) {
                ops.unsafeCheckOpNoThrow(op, Process.myUid(), ctx.packageName)
            } else {
                ops.checkOpNoThrow(op, Process.myUid(), ctx.packageName)
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    /** Every installed app, biggest cache first. Call from a background thread. */
    fun load(ctx: Context): List<AppRow> {
        val pm = ctx.packageManager
        val access = hasUsageAccess(ctx)
        val out = ArrayList<AppRow>()
        for (ai in pm.getInstalledApplications(0)) {
            if (ai.packageName == ctx.packageName) continue
            val label = try {
                pm.getApplicationLabel(ai).toString()
            } catch (_: Exception) {
                ai.packageName
            }
            var cache = -1L
            var total = -1L
            if (access) {
                val s = stats(ctx, ai.packageName)
                if (s != null) {
                    cache = s[0]
                    total = s[1]
                }
            }
            val icon = try {
                pm.getApplicationIcon(ai)
            } catch (_: Exception) {
                null
            }
            out.add(AppRow(ai.packageName, label, icon, cache, total, (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0))
        }
        out.sortWith(compareByDescending<AppRow> { it.cache }.thenBy { it.label.lowercase() })
        return out
    }

    /** (cache bytes, total bytes) of one app, or null. */
    @TargetApi(26)
    private fun stats(ctx: Context, pkg: String): LongArray? = try {
        val ssm = ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
        val s = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, pkg, Process.myUserHandle())
        longArrayOf(s.cacheBytes, s.appBytes + s.dataBytes)
    } catch (_: Exception) {
        null
    }
}
