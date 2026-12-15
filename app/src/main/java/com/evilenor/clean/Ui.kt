// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Toast

/**
 * Live palette. Every screen reads these at draw/build time, so [Theme.apply] retints the whole app:
 * light, dark, AMOLED and six accent palettes, with no per-screen code.
 */
object P {
    var BG = 0xFF080D0B.toInt()
    var BG2 = 0xFF0E1512.toInt()
    var SURFACE = 0xFF111916.toInt()
    var SURFACE_HI = 0xFF1A2420.toInt()
    var OUTLINE = 0xFF2B3833.toInt()
    var TEXT = 0xFFE9F3EF.toInt()
    var TEXT2 = 0xFF97ADA5.toInt()
    var ACCENT = 0xFFC7F24E.toInt()
    var TEXT3 = 0xFF5C5C58.toInt()
    var LINE = 0xFF1A1A1A.toInt()
    var RAISED3 = 0xFF1F1F1F.toInt()
    var GREEN = 0xFF7BE495.toInt()
    var BLUE = 0xFF7FB2FF.toInt()
    var VIOLET = 0xFFB9A8FF.toInt()
    var AMBER = 0xFFF2C14E.toInt()
    var PINK = 0xFFFF8FBF.toInt()
    var ORANGE = 0xFFFF9B6B.toInt()
    var DANGER = 0xFFFF8A80.toInt()

    /** Text/icon colour that sits on top of [ACCENT]. */
    var DARK = 0xFF00281B.toInt()
    val WHITE = 0xFFFFFFFF.toInt()

    /** [color] with the given alpha (0..255). */
    fun a(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

    /** Linear blend of two colors, t in 0..1. */
    fun mix(c1: Int, c2: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        fun ch(shift: Int): Int {
            val x = (c1 shr shift) and 0xFF
            val y = (c2 shr shift) and 0xFF
            return (x + (y - x) * k).toInt()
        }
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}

/** Small UI helpers. */
object Ui {

    fun dp(ctx: Context, v: Float): Int = (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

    fun toast(ctx: Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()

    /**
     * Applies the theme and lets the layout draw behind the status and navigation bars
     * (edge-to-edge on every Android version). Call from onCreate, before building views.
     */
    @Suppress("DEPRECATION")
    fun edgeToEdge(activity: Activity) {
        Theme.apply(activity)
        val w = activity.window
        var flags = 0
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false)
            // Android 11 throws if the controller is asked for before the decor view exists; reading decorView creates it.
            w.decorView
            val c = w.insetsController
            if (c != null) {
                val m = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                c.setSystemBarsAppearance(if (Theme.dark) 0 else m, m)
            }
        } else {
            flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            if (!Theme.dark) {
                if (Build.VERSION.SDK_INT >= 23) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                if (Build.VERSION.SDK_INT >= 26) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
            w.decorView.systemUiVisibility = flags
        }
    }

    /** Pads [root] by the system bars so content never hides under them. */
    @Suppress("DEPRECATION")
    fun padForBars(root: View) {
        val base = intArrayOf(root.paddingLeft, root.paddingTop, root.paddingRight, root.paddingBottom)
        root.setOnApplyWindowInsetsListener { _, ins ->
            if (Build.VERSION.SDK_INT >= 30) {
                val i = ins.getInsets(WindowInsets.Type.systemBars())
                root.setPadding(base[0] + i.left, base[1] + i.top, base[2] + i.right, base[3] + i.bottom)
            } else {
                root.setPadding(
                    base[0] + ins.systemWindowInsetLeft,
                    base[1] + ins.systemWindowInsetTop,
                    base[2] + ins.systemWindowInsetRight,
                    base[3] + ins.systemWindowInsetBottom,
                )
            }
            ins
        }
        root.requestApplyInsets()
    }
}
