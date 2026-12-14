// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {

    @Test
    fun cacheFoldersAreRecognisedByName() {
        assertEquals(Kind.CACHEDIR, Rules.dirKind(".thumbnails"))
        assertEquals(Kind.CACHEDIR, Rules.dirKind(".Cache"))
        assertEquals(Kind.CACHEDIR, Rules.dirKind(".TMP"))
    }

    @Test
    fun ordinaryFoldersAreNeverJunk() {
        assertNull(Rules.dirKind("DCIM"))
        assertNull(Rules.dirKind("Download"))
        assertNull(Rules.dirKind("cache")) // not hidden: could be the user's own folder
        assertNull(Rules.dirKind("thumbnails"))
        assertNull(Rules.dirKind("Documents"))
    }

    @Test
    fun temporaryAndLogFiles() {
        assertEquals(Kind.TEMP, Rules.fileKind("render.tmp"))
        assertEquals(Kind.TEMP, Rules.fileKind("A.TEMP"))
        assertEquals(Kind.TEMP, Rules.fileKind("movie.mp4.crdownload"))
        assertEquals(Kind.TEMP, Rules.fileKind("~\$budget.xlsx"))
        assertEquals(Kind.LOG, Rules.fileKind("crash.log"))
    }

    @Test
    fun optInKinds() {
        assertEquals(Kind.TRASH, Rules.fileKind(".trashed-1700000000-IMG_0001.jpg"))
        assertEquals(Kind.APK, Rules.fileKind("Installer.APK"))
        assertFalse(Kind.TRASH.safe)
        assertFalse(Kind.APK.safe)
    }

    @Test
    fun userFilesAreNeverMatched() {
        for (n in listOf("photo.jpg", "notes.txt", "report.pdf", "song.mp3", "video.mp4", "archive.zip", "README", "tmp", "log")) {
            assertNull(n, Rules.fileKind(n))
        }
    }

    @Test
    fun defaultsContainOnlySafeKinds() {
        assertTrue(Kind.SYSCACHE in Rules.defaultOn)
        assertTrue(Kind.EMPTY in Rules.defaultOn)
        assertFalse(Kind.TRASH in Rules.defaultOn)
        assertFalse(Kind.APK in Rules.defaultOn)
    }

    @Test
    fun ageGates() {
        assertEquals(Rules.DAY, Rules.minAge("a.tmp", Kind.TEMP))
        assertEquals(Rules.DAY, Rules.minAge("a.log", Kind.LOG))
        assertEquals(7 * Rules.DAY, Rules.minAge("a.crdownload", Kind.TEMP))
        assertEquals(0L, Rules.minAge("x.apk", Kind.APK))
    }
}
