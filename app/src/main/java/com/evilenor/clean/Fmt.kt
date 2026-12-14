// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import java.util.Locale

object Fmt {
    private val units = arrayOf("KB", "MB", "GB", "TB")

    /** 0 B, 1023 B, 1 KB, 5.0 MB, 21 GB ... Always Latin digits so the numbers line up in any language. */
    fun size(bytes: Long): String {
        if (bytes < 1024) return "${bytes.coerceAtLeast(0L)} B"
        var v = bytes.toDouble()
        var i = -1
        while (v >= 1024.0 && i < units.size - 1) {
            v /= 1024.0
            i++
        }
        return if (i == 0 || v >= 100.0) {
            String.format(Locale.US, "%.0f %s", v, units[i])
        } else {
            String.format(Locale.US, "%.1f %s", v, units[i])
        }
    }
}
