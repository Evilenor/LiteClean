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
    val BG = 0xFF0E1116.toInt()
    val SURFACE = 0xFF171B22.toInt()
    val SURFACE_HI = 0xFF1F252E.toInt()
    val OUTLINE = 0xFF2B323D.toInt()
    val TEXT = 0xFFE6EAF0.toInt()
    val TEXT2 = 0xFF98A2B3.toInt()
    val ACCENT = 0xFF4C8DF6.toInt()
    val GOOD = 0xFF2ECC71.toInt()
    val WARN = 0xFFF5B942.toInt()
    val DANGER = 0xFFEF5350.toInt()
    val WHITE = 0xFFFFFFFF.toInt()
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
