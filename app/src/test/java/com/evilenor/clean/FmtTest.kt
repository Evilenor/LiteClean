// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import org.junit.Assert.assertEquals
import org.junit.Test

class FmtTest {

    @Test
    fun bytes() {
        assertEquals("0 B", Fmt.size(0))
        assertEquals("1023 B", Fmt.size(1023))
    }

    @Test
    fun kilobytesHaveNoDecimals() {
        assertEquals("1 KB", Fmt.size(1024))
        assertEquals("512 KB", Fmt.size(512L * 1024))
    }

    @Test
    fun megabytesAndGigabytes() {
        assertEquals("5.0 MB", Fmt.size(5L * 1024 * 1024))
        assertEquals("150 MB", Fmt.size(150L * 1024 * 1024))
        assertEquals("1.5 GB", Fmt.size(1536L * 1024 * 1024))
        assertEquals("21.0 GB", Fmt.size(21L * 1024 * 1024 * 1024))
        assertEquals("120 GB", Fmt.size(120L * 1024 * 1024 * 1024))
    }

    @Test
    fun negativeIsClamped() {
        assertEquals("0 B", Fmt.size(-5))
    }
}
