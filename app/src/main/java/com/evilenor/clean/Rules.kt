// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import java.util.Locale

/** What LiteClean can clean. The order is the order on screen. [safe] kinds are on by default and used by auto-clean. */
enum class Kind(val safe: Boolean) {
    SYSCACHE(true),
    CACHEDIR(true),
    TEMP(true),
    LOG(true),
    EMPTY(true),
    TRASH(false),
    APK(false),
}

/**
 * Pure, Android-free cleaning rules (unit tested). Anything not matched here is never touched.
 * Rule of thumb: only things an app rebuilds by itself, plus clearly stale leftovers.
 */
object Rules {
    const val HOUR = 3_600_000L
    const val DAY = 24 * HOUR

    private val cacheDirs = setOf(".thumbnails", ".thumbs", ".thumbcache", ".cache", ".tmp", ".temp")
    private val partialExt = setOf("crdownload", "part", "partial", "download")
    private val tempExt = setOf("tmp", "temp")

    val defaultOn: Set<Kind> = Kind.entries.filter { it.safe }.toSet()

    /** A folder that is a cache by its name. The whole folder is removed. */
    fun dirKind(name: String): Kind? =
        if (name.lowercase(Locale.ROOT) in cacheDirs) Kind.CACHEDIR else null

    /** A file that is junk by its name, or null when it must be left alone. */
    fun fileKind(name: String): Kind? {
        val n = name.lowercase(Locale.ROOT)
        if (n.startsWith(".trashed-")) return Kind.TRASH
        if (n.startsWith("~\$")) return Kind.TEMP // Office lock/temp files
        val ext = n.substringAfterLast('.', "")
        return when {
            ext.isEmpty() -> null
            ext in tempExt || ext in partialExt -> Kind.TEMP
            ext == "log" -> Kind.LOG
            ext == "apk" -> Kind.APK
            else -> null
        }
    }

    /** Files younger than this are never touched, so nothing an app is still writing can be hit. */
    fun minAge(name: String, kind: Kind): Long {
        if (kind == Kind.TRASH || kind == Kind.APK) return 0L
        val ext = name.lowercase(Locale.ROOT).substringAfterLast('.', "")
        return if (ext in partialExt) 7 * DAY else DAY
    }
}
