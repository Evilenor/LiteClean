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
    LEFTOVER(false),
    TRASH(false),
    APK(false),
}

/** Coarse file types for the big-files list. */
enum class FileType { VIDEO, IMAGE, AUDIO, APK, ARCHIVE, DOC, OTHER }

/**
 * Pure, Android-free cleaning rules (unit tested). Anything not matched here is never touched.
 * Rule of thumb: only things an app rebuilds by itself, plus clearly stale leftovers.
 */
object Rules {
    const val HOUR = 3_600_000L
    const val DAY = 24 * HOUR

    private val cacheDirs = setOf(
        ".thumbnails", ".thumbs", ".thumbcache", ".cache", ".caches", ".tmp", ".temp",
        ".imagecache", ".image_cache", ".webcache", ".adcache",
        // Ad and analytics SDKs that drop folders in the storage root.
        ".utsystemconfig", ".umeng", ".dataunion",
    )
    private val trashDirs = setOf(".trash", ".recycle", ".recyclebin", ".trashbin")
    private val partialExt = setOf("crdownload", "part", "partial", "download")
    private val tempExt = setOf("tmp", "temp")
    private val tempNames = setOf("thumbs.db", ".ds_store", "desktop.ini")

    private val video = setOf("mp4", "mkv", "avi", "mov", "3gp", "webm", "flv", "wmv", "m4v", "ts")
    private val image = setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "bmp", "raw", "dng")
    private val audio = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "amr")
    private val archive = setOf("zip", "rar", "7z", "tar", "gz", "xz", "obb", "iso")
    private val doc = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "epub")

    val defaultOn: Set<Kind> = Kind.entries.filter { it.safe }.toSet()

    /** A folder that is a cache (or a trash bin) by its name. The whole folder is removed. */
    fun dirKind(name: String): Kind? {
        val n = name.lowercase(Locale.ROOT)
        return when {
            n in cacheDirs -> Kind.CACHEDIR
            n in trashDirs -> Kind.TRASH
            else -> null
        }
    }

    /** A file that is junk by its name, or null when it must be left alone. */
    fun fileKind(name: String): Kind? {
        val n = name.lowercase(Locale.ROOT)
        if (n.startsWith(".trashed-")) return Kind.TRASH
        if (n.startsWith("~\$")) return Kind.TEMP // Office lock/temp files
        if (n in tempNames || n.startsWith(".thumbdata")) return Kind.TEMP
        val ext = n.substringAfterLast('.', "")
        return when {
            ext.isEmpty() -> null
            ext in tempExt || ext in partialExt -> Kind.TEMP
            ext == "log" || ext == "dmp" -> Kind.LOG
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

    /** File type by extension, for the big-files list. */
    fun fileType(name: String): FileType {
        val ext = name.lowercase(Locale.ROOT).substringAfterLast('.', "")
        return when {
            ext in video -> FileType.VIDEO
            ext in image -> FileType.IMAGE
            ext in audio -> FileType.AUDIO
            ext == "apk" -> FileType.APK
            ext in archive -> FileType.ARCHIVE
            ext in doc -> FileType.DOC
            else -> FileType.OTHER
        }
    }

    /** An Android/data, Android/obb entry that looks like a package name (so "ordinary" folders are never matched). */
    fun looksLikePackage(name: String): Boolean {
        if (name.length < 3 || !name.contains('.') || name.startsWith(".") || name.endsWith(".")) return false
        return name.all { it.isLetterOrDigit() || it == '.' || it == '_' }
    }
}
