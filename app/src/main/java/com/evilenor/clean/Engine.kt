// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.annotation.TargetApi
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** One thing found by a scan. [file] is a file, or a whole cache folder. */
class Found(val kind: Kind, val file: File, val size: Long)

class Report(
    val bytes: Map<Kind, Long>,
    val counts: Map<Kind, Int>,
    val items: List<Found>,
    /** Folders that are empty, or will be once the junk inside them is gone. Children come before parents. */
    val emptyDirs: List<File>,
    val fileAccess: Boolean,
)

class Outcome(val freed: Long, val removed: Int)

/**
 * Cache of every installed app, without root and without any special permission.
 * Android lets an app "allocate" disk space; to satisfy a big allocation the system itself deletes
 * other apps' cache first (StorageManager.allocateBytes, API 26+). The allocation is dropped
 * immediately afterwards. The system decides what goes, so only real cache is ever touched.
 */
object SysCache {
    private const val SAFETY = 64L * 1024 * 1024
    private const val MIN_GAIN = 16L * 1024 * 1024

    fun supported(): Boolean = Build.VERSION.SDK_INT >= 26

    /** Cache the system is willing to drop right now, in bytes. */
    fun estimate(ctx: Context): Long {
        if (!supported()) return 0L
        return try {
            estimateImpl(ctx)
        } catch (_: Exception) {
            0L
        }
    }

    /** Asks the system to drop cache. Returns the bytes that really became free. */
    fun trim(ctx: Context): Long {
        if (!supported()) return 0L
        return try {
            trimImpl(ctx)
        } catch (_: Exception) {
            0L
        }
    }

    @TargetApi(26)
    private fun estimateImpl(ctx: Context): Long {
        val sm = ctx.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        val allocatable = sm.getAllocatableBytes(StorageManager.UUID_DEFAULT)
        val free = StatFs(ctx.filesDir.path).availableBytes
        return (allocatable - free).coerceAtLeast(0L)
    }

    @TargetApi(26)
    private fun trimImpl(ctx: Context): Long {
        val sm = ctx.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        val dir = ctx.filesDir
        val before = StatFs(dir.path).availableBytes
        val want = sm.getAllocatableBytes(StorageManager.UUID_DEFAULT) - SAFETY
        if (want < before + MIN_GAIN) return 0L
        val tmp = File(dir, "trim.tmp")
        try {
            FileOutputStream(tmp).use { sm.allocateBytes(it.fd, want) }
        } catch (_: IOException) {
            // Even a partial allocation has already made the system drop some cache.
        } finally {
            tmp.delete()
        }
        return (StatFs(dir.path).availableBytes - before).coerceAtLeast(0L)
    }
}

object Scanner {
    private const val MAX_DEPTH = 24
    private const val MAX_VISITS = 500_000

    private class St(val now: Long, val cancel: () -> Boolean) {
        var visits = 0
        var stop = false
    }

    fun scan(ctx: Context, cancel: () -> Boolean = { false }): Report {
        val items = ArrayList<Found>()
        val empties = ArrayList<File>()
        val access = Fs.hasFileAccess(ctx)
        if (access) {
            val root = Environment.getExternalStorageDirectory()
            walk(root, 0, St(System.currentTimeMillis(), cancel), items, empties)
        }
        val bytes = HashMap<Kind, Long>()
        val counts = HashMap<Kind, Int>()
        for (f in items) {
            bytes[f.kind] = (bytes[f.kind] ?: 0L) + f.size
            counts[f.kind] = (counts[f.kind] ?: 0) + 1
        }
        if (empties.isNotEmpty()) counts[Kind.EMPTY] = empties.size
        val sys = SysCache.estimate(ctx)
        if (sys > 0L) {
            bytes[Kind.SYSCACHE] = sys
            counts[Kind.SYSCACHE] = 1
        }
        return Report(bytes, counts, items, empties, access)
    }

    /**
     * Walks [dir]. Returns true when the folder is empty, or would be once every junk item in it is removed,
     * so it can be offered as an empty folder itself. Top-level folders (DCIM, Download, ...) are never offered.
     */
    private fun walk(dir: File, depth: Int, st: St, items: MutableList<Found>, empties: MutableList<File>): Boolean {
        if (st.stop || st.cancel() || depth > MAX_DEPTH) {
            st.stop = true
            return false
        }
        val canon = try {
            dir.canonicalFile
        } catch (_: IOException) {
            return false
        }
        val kids = dir.listFiles() ?: return false
        var emptyAfter = true
        for (k in kids) {
            if (++st.visits > MAX_VISITS || st.cancel()) {
                st.stop = true
                return false
            }
            val name = k.name
            if (k.isDirectory) {
                // Android/ holds other apps' private data: off limits (and blocked by the system on Android 11+).
                if (depth == 0 && name.equals("Android", ignoreCase = true)) {
                    emptyAfter = false
                    continue
                }
                if (Fs.isLink(canon, k)) {
                    emptyAfter = false
                    continue
                }
                if (Rules.dirKind(name) != null) {
                    val size = Fs.treeSize(k, intArrayOf(200_000))
                    items.add(Found(Kind.CACHEDIR, k, size))
                    continue
                }
                val childEmpty = walk(k, depth + 1, st, items, empties)
                if (childEmpty && depth >= 1 && st.now - k.lastModified() >= Rules.DAY) {
                    empties.add(k)
                } else {
                    emptyAfter = false
                }
            } else {
                val kind = Rules.fileKind(name)
                if (kind != null && st.now - k.lastModified() >= Rules.minAge(name, kind)) {
                    items.add(Found(kind, k, k.length()))
                } else {
                    emptyAfter = false
                }
            }
        }
        return emptyAfter
    }
}

object Engine {

    /** Cleans the [kinds] found in [rep]. Safe to call from a background thread. */
    fun clean(ctx: Context, rep: Report, kinds: Set<Kind>): Outcome {
        val freed = LongArray(1)
        var removed = 0
        for (f in rep.items) {
            if (f.kind !in kinds) continue
            if (f.file.isDirectory) {
                Fs.deleteTree(f.file, freed)
                if (!f.file.exists()) removed++
            } else {
                val len = f.file.length()
                if (f.file.delete()) {
                    freed[0] += len
                    removed++
                }
            }
        }
        if (Kind.EMPTY in kinds) {
            // File.delete() on a folder only works when it is empty, so a folder that still has content is safe.
            for (d in rep.emptyDirs) if (d.delete()) removed++
        }
        var total = freed[0]
        total += Fs.clearOwnCache(ctx)
        if (Kind.SYSCACHE in kinds) total += SysCache.trim(ctx)
        return Outcome(total, removed)
    }

    /** Scan and clean everything that is safe. Used by auto-clean and the Quick Settings tile. */
    fun quick(ctx: Context): Outcome = clean(ctx, Scanner.scan(ctx), Rules.defaultOn)
}
