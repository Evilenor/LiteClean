// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import java.io.File
import java.io.IOException

/** Small file-system helpers. Symbolic links are never followed, so nothing outside shared storage can be reached. */
object Fs {

    /** True when [child] is a symbolic link (or cannot be resolved). [parentCanon] is the canonical parent folder. */
    fun isLink(parentCanon: File, child: File): Boolean = try {
        child.canonicalFile != File(parentCanon, child.name)
    } catch (_: IOException) {
        true
    }

    /** Deletes a file or a whole folder tree and adds the freed bytes to freed[0]. */
    fun deleteTree(f: File, freed: LongArray) {
        if (f.isDirectory) {
            val canon = try {
                f.canonicalFile
            } catch (_: IOException) {
                return
            }
            f.listFiles()?.forEach { k ->
                if (k.isDirectory && isLink(canon, k)) k.delete() else deleteTree(k, freed)
            }
            f.delete()
        } else {
            val len = f.length()
            if (f.delete()) freed[0] += len
        }
    }

    /** Total size of the files under [root]. [budget] caps how many entries are visited. */
    fun treeSize(root: File, budget: IntArray): Long {
        var total = 0L
        val stack = ArrayList<File>()
        stack.add(root)
        while (stack.isNotEmpty() && budget[0] > 0) {
            val d = stack.removeAt(stack.size - 1)
            val canon = try {
                d.canonicalFile
            } catch (_: IOException) {
                continue
            }
            val kids = d.listFiles() ?: continue
            for (k in kids) {
                budget[0]--
                if (k.isDirectory) {
                    if (!isLink(canon, k)) stack.add(k)
                } else {
                    total += k.length()
                }
            }
        }
        return total
    }

    /** The app's own cache (the only cache any app may always clear itself). */
    fun clearOwnCache(ctx: Context): Long {
        val freed = LongArray(1)
        for (d in listOfNotNull(ctx.cacheDir, ctx.externalCacheDir)) {
            d.listFiles()?.forEach { deleteTree(it, freed) }
        }
        return freed[0]
    }

    /** Whether shared storage can be read and cleaned. */
    fun hasFileAccess(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager()
        if (Build.VERSION.SDK_INT >= 23) {
            return ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    private fun dataStat(): StatFs = StatFs(Environment.getDataDirectory().path)

    /** Opens the system screen (Android 11+) or the permission dialog (Android 6 to 10) for file access. */
    fun requestAccess(a: Activity) {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                a.startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${a.packageName}"))
                )
            } catch (_: Exception) {
                a.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else if (Build.VERSION.SDK_INT >= 23) {
            a.requestPermissions(
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                1,
            )
        }
    }

    fun totalBytes(): Long = dataStat().totalBytes

    fun freeBytes(): Long = dataStat().availableBytes
}
