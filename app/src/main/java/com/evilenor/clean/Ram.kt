// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.ActivityManager
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

/**
 * Memory helper. Android decides what runs, so this only asks background processes of normal apps to
 * let go (the same call Settings uses for "Force stop" minus the force). Foreground work such as music,
 * navigation and downloads is never touched, and neither are system apps, keyboards, launchers, VPNs,
 * accessibility services, the default phone/SMS apps and the apps on the keep list.
 */
object Ram {
    class Info(val total: Long, val avail: Long)

    fun info(ctx: Context): Info {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return Info(mi.totalMem, mi.availMem)
    }

    /** Packages that must never be asked to release memory. */
    private fun protectedPackages(ctx: Context): MutableSet<String> {
        val pm = ctx.packageManager
        val out = HashSet<String>()
        out.add(ctx.packageName)
        try {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            for (ri in pm.queryIntentActivities(home, 0)) out.add(ri.activityInfo.packageName)
        } catch (_: Exception) {
        }
        try {
            val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            for (m in imm.enabledInputMethodList) out.add(m.packageName)
        } catch (_: Exception) {
        }
        try {
            // Anything that offers a VPN service: killing it would drop the connection.
            for (ri in pm.queryIntentServices(Intent("android.net.VpnService"), 0)) {
                out.add(ri.serviceInfo.packageName)
            }
        } catch (_: Exception) {
        }
        for (key in arrayOf("enabled_accessibility_services", "enabled_notification_listeners")) {
            try {
                val v = Settings.Secure.getString(ctx.contentResolver, key) ?: continue
                for (part in v.split(':')) {
                    val pkg = part.substringBefore('/')
                    if (pkg.isNotEmpty()) out.add(pkg)
                }
            } catch (_: Exception) {
            }
        }
        try {
            Telephony.Sms.getDefaultSmsPackage(ctx)?.let { out.add(it) }
        } catch (_: Exception) {
        }
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                (ctx.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager)
                    ?.defaultDialerPackage?.let { out.add(it) }
            } catch (_: Exception) {
            }
        }
        try {
            WallpaperManager.getInstance(ctx).wallpaperInfo?.packageName?.let { out.add(it) }
        } catch (_: Exception) {
        }
        return out
    }

    private fun thirdParty(ctx: Context): List<ApplicationInfo> =
        ctx.packageManager.getInstalledApplications(0).filter {
            (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != ctx.packageName
        }

    /** Installed third-party apps as (package, label), sorted by label. For the keep list. */
    fun userApps(ctx: Context): List<Pair<String, String>> {
        val pm = ctx.packageManager
        return thirdParty(ctx)
            .map { it.packageName to pm.getApplicationLabel(it).toString() }
            .sortedBy { it.second.lowercase() }
    }

    private fun candidates(ctx: Context, keep: Set<String>): List<String> {
        val skip = protectedPackages(ctx)
        skip.addAll(keep)
        val out = ArrayList<String>()
        for (ai in thirdParty(ctx)) {
            if ((ai.flags and ApplicationInfo.FLAG_STOPPED) != 0) continue // nothing is running
            if (ai.packageName in skip) continue
            out.add(ai.packageName)
        }
        return out
    }

    /** Frees memory held by background apps. Returns the RAM that really became available, in bytes. */
    fun boost(ctx: Context, keep: Set<String>): Long {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val before = info(ctx).avail
        for (p in candidates(ctx, keep)) {
            try {
                am.killBackgroundProcesses(p)
            } catch (_: Exception) {
            }
        }
        try {
            Thread.sleep(900)
        } catch (_: InterruptedException) {
        }
        return (info(ctx).avail - before).coerceAtLeast(0L)
    }
}
