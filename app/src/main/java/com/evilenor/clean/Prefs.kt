// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.content.Context

/** Tiny settings store (private SharedPreferences, never uploaded). */
class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("liteclean", Context.MODE_PRIVATE)

    /** Daily auto-clean (safe items only). On by default. */
    var auto: Boolean
        get() = sp.getBoolean("auto", true)
        set(v) = sp.edit().putBoolean("auto", v).apply()

    /** Look for a newer LiteClean on GitHub when the app opens (one tiny request). On by default. */
    var autoUpdate: Boolean
        get() = sp.getBoolean("auto_update", true)
        set(v) = sp.edit().putBoolean("auto_update", v).apply()

    /** Packages that Free RAM must never touch. */
    var keep: Set<String>
        get() = sp.getStringSet("keep", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("keep", HashSet(v)).apply()

    /**
     * Apps whose cache the user unticked on the App cache screen. Every cleaning path (the Clean button, the
     * daily job, the tile) leaves these alone. Stored by package name, so it survives updates and rescans.
     */
    var cacheSkip: Set<String>
        get() = sp.getStringSet("cache_skip", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("cache_skip", HashSet(v)).apply()

    /** Apps whose cache is never cleared: the ones unticked on the App cache screen plus the protected list. */
    val cacheProtected: Set<String> get() = cacheSkip + keep

    /** Files and folders the user chose to ignore for good (long-press on a Review screen). Never listed, never cleaned. */
    var ignored: Set<String>
        get() = sp.getStringSet("ignored_paths", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("ignored_paths", HashSet(v)).apply()

    /** When the user last chose "Not now" for a set-up step (0 = never); the wizard stays quiet for a while after that. */
    fun setupSkippedAt(step: String): Long = sp.getLong("setup_skip_$step", 0L)

    fun skipSetup(step: String) = sp.edit().putLong("setup_skip_$step", System.currentTimeMillis()).apply()

    fun kindOn(k: Kind): Boolean = sp.getBoolean("k_" + k.name, k.safe)

    fun setKind(k: Kind, on: Boolean) = sp.edit().putBoolean("k_" + k.name, on).apply()

    val lastTime: Long get() = sp.getLong("last_t", 0L)
    val lastBytes: Long get() = sp.getLong("last_b", 0L)

    fun saveLast(bytes: Long) {
        sp.edit().putLong("last_t", System.currentTimeMillis()).putLong("last_b", bytes).apply()
    }

    // ---------------------------------------------------------------- Appearance

    /** Ground: 0 Black, 1 Carbon, 2 Ink (index into [Theme.GROUNDS]). */
    var theme: Int
        get() = sp.getInt("theme", 0)
        set(v) = sp.edit().putInt("theme", v).apply()

    /** Index into [Theme.PALETTES]. */
    var palette: Int
        get() = sp.getInt("palette", 0)
        set(v) = sp.edit().putInt("palette", v).apply()

    /** Card corner radius in dp, 6..36. */
    var cornerDp: Int
        get() = sp.getInt("corner_dp", 26)
        set(v) = sp.edit().putInt("corner_dp", v).apply()

    /** Press animation and haptics. */
    var playful: Boolean
        get() = sp.getBoolean("playful", true)
        set(v) = sp.edit().putBoolean("playful", v).apply()

    /** Dotted star-field behind the hero. */
    var motif: Boolean
        get() = sp.getBoolean("motif", true)
        set(v) = sp.edit().putBoolean("motif", v).apply()

    /** Mono (fixed-width) numbers. */
    var numbers: Boolean
        get() = sp.getBoolean("numbers", true)
        set(v) = sp.edit().putBoolean("numbers", v).apply()

    /** Hero glow: 0 off, 1 soft, 2 strong. */
    var glow: Int
        get() = sp.getInt("glow", 1)
        set(v) = sp.edit().putInt("glow", v).apply()

    /** Status display: 0 split-flap board, 1 plain text. */
    var board: Int
        get() = sp.getInt("board", 0)
        set(v) = sp.edit().putInt("board", v).apply()

    /** Show a label under every dock tab, not only the open one. */
    var dockLabels: Boolean
        get() = sp.getBoolean("dock_labels", false)
        set(v) = sp.edit().putBoolean("dock_labels", v).apply()

    // ---------------------------------------------------------------- Last scan (stale-while-revalidate)

    /** Result of the last scan as "KIND,bytes,count;..." so the home screen can show it instantly. */
    fun saveSnapshot(bytes: Map<Kind, Long>, counts: Map<Kind, Int>) {
        val sb = StringBuilder()
        for (k in Kind.entries) {
            sb.append(k.name).append(',').append(bytes[k] ?: 0L).append(',').append(counts[k] ?: 0).append(';')
        }
        sp.edit().putString("snap", sb.toString()).putLong("snap_t", System.currentTimeMillis()).apply()
    }

    class Snapshot(val bytes: Map<Kind, Long>, val counts: Map<Kind, Int>, val time: Long)

    fun snapshot(): Snapshot? {
        val s = sp.getString("snap", null) ?: return null
        val b = HashMap<Kind, Long>()
        val c = HashMap<Kind, Int>()
        for (part in s.split(';')) {
            val f = part.split(',')
            if (f.size != 3) continue
            val kind = Kind.entries.firstOrNull { it.name == f[0] } ?: continue
            b[kind] = f[1].toLongOrNull() ?: 0L
            c[kind] = f[2].toIntOrNull() ?: 0
        }
        return if (b.isEmpty()) null else Snapshot(b, c, sp.getLong("snap_t", 0L))
    }
}
