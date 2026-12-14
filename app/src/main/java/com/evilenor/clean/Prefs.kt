// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.content.Context

/** Tiny settings store (private SharedPreferences, never uploaded: the app has no internet permission). */
class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("liteclean", Context.MODE_PRIVATE)

    /** Daily auto-clean (safe items only). On by default. */
    var auto: Boolean
        get() = sp.getBoolean("auto", true)
        set(v) = sp.edit().putBoolean("auto", v).apply()

    /** Packages that Free RAM must never touch. */
    var keep: Set<String>
        get() = sp.getStringSet("keep", emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet("keep", HashSet(v)).apply()

    fun kindOn(k: Kind): Boolean = sp.getBoolean("k_" + k.name, k.safe)

    fun setKind(k: Kind, on: Boolean) = sp.edit().putBoolean("k_" + k.name, on).apply()

    val lastTime: Long get() = sp.getLong("last_t", 0L)
    val lastBytes: Long get() = sp.getLong("last_b", 0L)

    fun saveLast(bytes: Long) {
        sp.edit().putLong("last_t", System.currentTimeMillis()).putLong("last_b", bytes).apply()
    }
}
