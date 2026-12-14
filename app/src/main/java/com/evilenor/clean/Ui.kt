// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.widget.Toast

/** Palette. Dark only: easy on the eyes and on old LCD/OLED panels. */
object P {
    val BG = 0xFF070B12.toInt()
    val BG2 = 0xFF0D1522.toInt()
    val SURFACE = 0xFF111926.toInt()
    val SURFACE_HI = 0xFF1A2434.toInt()
    val OUTLINE = 0xFF243249.toInt()
    val TEXT = 0xFFEAF0F8.toInt()
    val TEXT2 = 0xFF8FA0B8.toInt()
    val ACCENT = 0xFF22D3EE.toInt()
    val GREEN = 0xFF34D399.toInt()
    val BLUE = 0xFF3B82F6.toInt()
    val VIOLET = 0xFFA78BFA.toInt()
    val AMBER = 0xFFFBBF24.toInt()
    val PINK = 0xFFF472B6.toInt()
    val ORANGE = 0xFFFB923C.toInt()
    val DANGER = 0xFFF87171.toInt()
    val DARK = 0xFF04222B.toInt()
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

    /** Lets the layout draw behind the status and navigation bars (edge-to-edge on every Android version). */
    @Suppress("DEPRECATION")
    fun edgeToEdge(activity: Activity) {
        val w = activity.window
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false)
        } else {
            w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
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
