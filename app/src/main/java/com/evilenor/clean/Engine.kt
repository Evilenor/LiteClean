// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.annotation.TargetApi
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.os.storage.StorageManager
import android.util.Log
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
    /** Cache of each installed app (empty without usage access), biggest first. */
    val appCaches: List<AppCache> = emptyList(),
)

class Outcome(val freed: Long, val removed: Int)

/** The latest scan, shared with the Review screen (same process). [dirty] tells the main screen to scan again. */
object ReviewStore {
    @Volatile
    var report: Report? = null

    @Volatile
    private var dirty = false

    fun markDirty() {
        dirty = true
    }

    fun consumeDirty(): Boolean {
        val d = dirty
        dirty = false
        return d
    }
}

/**
 * Cache of every installed app, without root and without any special permission.
 * Android lets an app "allocate" disk space; to satisfy a big allocation the system itself deletes
 * other apps' cache first (StorageManager.allocateBytes, API 26+). The allocation is dropped
 * immediately afterwards. The system decides what goes, so only real cache is ever touched.
 *
 * Limit: the system keeps each app's cache up to a quota (a share of the storage) and only gives up the
 * part above it, so on a phone that is not nearly full this frees little or nothing. When that happens,
 * [CacheClear] opens Android's own "clear cached data" prompt, which clears everything after one tap.
 */
object SysCache {
    private const val TAG = "LiteClean"
    private const val SAFETY = 64L * 1024 * 1024
    private const val MIN_GAIN = 16L * 1024 * 1024

    fun supported(): Boolean = Build.VERSION.SDK_INT >= 26

    /** Cache the system is willing to drop right now, in bytes. */
    fun estimate(ctx: Context): Long {
        if (!supported()) return 0L
        return try {
            estimateImpl(ctx)
        } catch (e: Exception) {
            Log.w(TAG, "estimate failed: $e")
            0L
        }
    }

    /** Asks the system to drop cache. Returns the bytes that really became free. */
    fun trim(ctx: Context): Long {
        if (!supported()) return 0L
        return try {
            trimImpl(ctx)
        } catch (e: Exception) {
            Log.w(TAG, "trim failed: $e")
            0L
        }
    }

    /** [trim], but gives up waiting after [ms]; the system call can run long and often frees nothing. */
    fun trimWithin(ctx: Context, ms: Long): Long {
        var got = 0L
        val t = Thread { got = trim(ctx) }
        t.isDaemon = true
        t.start()
        t.join(ms)
        return if (t.isAlive) {
            Log.w(TAG, "trim still running after ${ms}ms, moving on")
            0L
        } else {
            got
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

    private class St(
        val now: Long,
        val cancel: () -> Boolean,
        val progress: (String, Long) -> Unit,
    ) {
        var visits = 0
        var stop = false
        var bytes = 0L
        var top = ""
        private var last = 0L

        /** Reports progress at most about eight times a second. */
        fun tick() {
            val t = SystemClock.uptimeMillis()
            if (t - last >= 120L) {
                last = t
                progress(top, bytes)
            }
        }
    }

    /** [progress] is called from the scanning thread with (folder being scanned, junk bytes found so far). */
    fun scan(
        ctx: Context,
        cancel: () -> Boolean = { false },
        progress: (String, Long) -> Unit = { _, _ -> },
    ): Report {
        val items = ArrayList<Found>()
        val empties = ArrayList<File>()
        val access = Fs.hasFileAccess(ctx)
        if (access) {
            val root = Environment.getExternalStorageDirectory()
            val pkgs = installedPackages(ctx)
            walk(root, 0, St(System.currentTimeMillis(), cancel, progress), pkgs, items, empties)
        }
        // Apps the user unticked or protected are never offered, neither their system cache nor their cache folder.
        val protectedApps = Prefs(ctx).cacheProtected
        items.removeAll { it.kind == Kind.CACHEDIR && it.file.parentFile?.name in protectedApps }
        // The Ignore list: things the user asked never to see again.
        val ignored = Prefs(ctx).ignored
        if (ignored.isNotEmpty()) {
            items.removeAll { it.file.path in ignored }
            empties.removeAll { it.path in ignored }
        }
        val bytes = HashMap<Kind, Long>()
        val counts = HashMap<Kind, Int>()
        for (f in items) {
            bytes[f.kind] = (bytes[f.kind] ?: 0L) + f.size
            counts[f.kind] = (counts[f.kind] ?: 0) + 1
        }
        if (empties.isNotEmpty()) counts[Kind.EMPTY] = empties.size
        // Real per-app numbers when usage access is on; otherwise the system's own (often smaller) estimate.
        val caches = Apps.caches(ctx)
        // What will really be cleaned: apps the user unticked or protected are not counted.
        val cleanable = caches.filter { it.pkg !in protectedApps }
        if (caches.isNotEmpty()) {
            bytes[Kind.SYSCACHE] = cleanable.sumOf { it.bytes }
            counts[Kind.SYSCACHE] = cleanable.size
        } else {
            val sys = SysCache.estimate(ctx)
            if (sys > 0L) {
                bytes[Kind.SYSCACHE] = sys
                counts[Kind.SYSCACHE] = 1
            }
        }
        Log.i("LiteClean", "scan: access=$access apps=${caches.size} sysBytes=${bytes[Kind.SYSCACHE] ?: 0L} items=${items.size}")
        return Report(bytes, counts, items, empties, access, caches)
    }

    private fun installedPackages(ctx: Context): Set<String> = try {
        ctx.packageManager.getInstalledApplications(0).mapTo(HashSet()) { it.packageName }
    } catch (_: Exception) {
        emptySet()
    }

    /**
     * Android/data and Android/obb belong to apps. Android 11+ hides them from file managers, so this only
     * finds something on Android 10 and older (where it matters most: old, full phones). Two things are
     * offered: the external cache folder of installed apps, and the whole folder of apps that are gone.
     * Android/media is never touched: that is where apps keep the user's own photos and videos.
     */
    private fun androidDirs(android: File, pkgs: Set<String>, st: St, items: MutableList<Found>) {
        for (sub in arrayOf("data", "obb")) {
            val base = File(android, sub)
            val baseCanon = try {
                base.canonicalFile
            } catch (_: IOException) {
                continue
            }
            val kids = base.listFiles() ?: continue
            for (k in kids) {
                if (st.stop || st.cancel()) return
                if (!k.isDirectory || !Rules.looksLikePackage(k.name) || Fs.isLink(baseCanon, k)) continue
                st.top = k.name
                if (k.name !in pkgs) {
                    val size = Fs.treeSize(k, intArrayOf(200_000))
                    if (size > 0L) {
                        items.add(Found(Kind.LEFTOVER, k, size))
                    }
                } else if (sub == "data") {
                    val cache = File(k, "cache")
                    if (cache.isDirectory && !Fs.isLink(k.canonicalFile, cache)) {
                        val size = Fs.treeSize(cache, intArrayOf(200_000))
                        if (size > 0L) {
                            items.add(Found(Kind.CACHEDIR, cache, size))
                            st.bytes += size
                        }
                    }
                }
                st.tick()
            }
        }
    }

    /**
     * Walks [dir]. Returns true when the folder is empty, or would be once every junk item in it is removed,
     * so it can be offered as an empty folder itself. Top-level folders (DCIM, Download, ...) are never offered.
     */
    private fun walk(
        dir: File,
        depth: Int,
        st: St,
        pkgs: Set<String>,
        items: MutableList<Found>,
        empties: MutableList<File>,
    ): Boolean {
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
                if (depth == 0) st.top = name
                // Android/ holds other apps' private data.
                if (depth == 0 && name.equals("Android", ignoreCase = true)) {
                    androidDirs(k, pkgs, st, items)
                    emptyAfter = false
                    continue
                }
                if (Fs.isLink(canon, k)) {
                    emptyAfter = false
                    continue
                }
                val dk = Rules.dirKind(name)
                if (dk != null) {
                    val size = Fs.treeSize(k, intArrayOf(200_000))
                    if (size > 0L) {
                        items.add(Found(dk, k, size))
                        if (dk.safe) st.bytes += size
                    }
                    st.tick()
                    continue
                }
                val childEmpty = walk(k, depth + 1, st, pkgs, items, empties)
                if (childEmpty && depth >= 1 && st.now - k.lastModified() >= Rules.DAY) {
                    empties.add(k)
                } else {
                    emptyAfter = false
                }
            } else {
                val kind = Rules.fileKind(name)
                if (kind != null && st.now - k.lastModified() >= Rules.minAge(name, kind)) {
                    val len = k.length()
                    items.add(Found(kind, k, len))
                    if (kind.safe) st.bytes += len
                    st.tick()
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
        // Apps the user unticked on the App cache screen keep their cache, whichever way cleaning started.
        val skip = Prefs(ctx).cacheProtected
        for (f in rep.items) {
            if (f.kind !in kinds) continue
            if (f.kind == Kind.CACHEDIR && f.file.parentFile?.name in skip) continue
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
        // The quick system trim only helps on a nearly full phone and can spend ten seconds on nothing. It is
        // skipped when Auto-clean will do the real work, and cut off after a few seconds otherwise.
        // The system trim cannot skip single apps, so it is not used while some app is unticked.
        if (Kind.SYSCACHE in kinds && skip.isEmpty() && !CacheBot.enabled(ctx)) total += SysCache.trimWithin(ctx, 3500L)
        return Outcome(total, removed)
    }

    /**
     * Cleans exactly what was ticked on a Review screen: [items] from a scan and, for the empty-folders list,
     * [dirs]. Ignored paths are skipped again here, so nothing the user protected can go by a race.
     */
    fun cleanItems(ctx: Context, items: List<Found>, dirs: List<File>): Outcome {
        val freed = LongArray(1)
        var removed = 0
        val ignored = Prefs(ctx).ignored
        for (f in items) {
            if (f.file.path in ignored) continue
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
        // File.delete() on a folder only works when it is empty, so a folder that still has content is safe.
        for (d in dirs) if (d.path !in ignored && d.delete()) removed++
        return Outcome(freed[0], removed)
    }

    /** Scan and clean everything that is safe. Used by auto-clean and the Quick Settings tile. */
    fun quick(ctx: Context): Outcome = clean(ctx, Scanner.scan(ctx), Rules.defaultOn)
}
