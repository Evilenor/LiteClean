// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.Activity
import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.os.PowerManager
import android.provider.Settings
import android.view.View

/** A quiet tint for one feature area. The glyph takes [fg]; its chip is the same colour at low strength. */
enum class Tone(private val c: Long) {
    BLUE(0xFF8FD3FF),
    VIOLET(0xFFB9A6FF),
    CYAN(0xFF7EF0C6),
    AMBER(0xFFF5D25C),
    ROSE(0xFFFF8FB4),
    CORAL(0xFFFF9A62);

    fun fg(): Int = c.toInt()
    fun bg(): Int = P.mix(P.SURFACE_HI, c.toInt(), 0.14f)
}

/**
 * Noir look: a near-black ground, hairline borders, one accent colour, mono numbers, an optional soft glow.
 * Three grounds (Black, Carbon, Ink) and eight accents. Pure data plus one apply().
 */
object Theme {

    class Pal(val name: String, val accent: Long)

    /** Same eight accents as the Noir design: Lime is the signature one. */
    val PALETTES = arrayOf(
        Pal("Lime", 0xFFC7F24E),
        Pal("Chalk", 0xFFF2F2EF),
        Pal("Ice", 0xFF8FD3FF),
        Pal("Ember", 0xFFFF9A62),
        Pal("Rose", 0xFFFF8FB4),
        Pal("Violet", 0xFFB9A6FF),
        Pal("Mint", 0xFF7EF0C6),
        Pal("Gold", 0xFFF5D25C),
    )

    /** ground, raised, raised2, raised3, line, line2, text, text2, text3 */
    class Ground(val name: String, val v: LongArray)

    val GROUNDS = arrayOf(
        Ground("Black", longArrayOf(0xFF000000, 0xFF0C0C0C, 0xFF151515, 0xFF1F1F1F, 0xFF1A1A1A, 0xFF2A2A2A, 0xFFF2F2EF, 0xFF9A9A96, 0xFF5C5C58)),
        Ground("Carbon", longArrayOf(0xFF0A0A0A, 0xFF111111, 0xFF1A1A1A, 0xFF242424, 0xFF1F1F1F, 0xFF2E2E2C, 0xFFF2F2EF, 0xFF9A9A96, 0xFF5E5E5A)),
        Ground("Ink", longArrayOf(0xFF06080D, 0xFF0D1118, 0xFF141A23, 0xFF1C2330, 0xFF1A202B, 0xFF283040, 0xFFEEF1F6, 0xFF94A0B4, 0xFF566076)),
    )

    const val MIN_CORNER = 6
    const val MAX_CORNER = 36

    /** Noir is a dark design; kept as a flag because a few screens ask. */
    @JvmStatic var dark = true
    @JvmStatic var rtl = false
    @JvmStatic var cornerDp = 26
    @JvmStatic var playful = true
    @JvmStatic var motif = true
    @JvmStatic var numbers = true

    /** 0 off, 1 soft, 2 strong. */
    @JvmStatic var glow = 1

    /** 0 split-flap board, 1 plain text. */
    @JvmStatic var board = 0
    @JvmStatic var dockLabels = false

    /** False when the user (or battery saver) switched animations off. */
    @JvmStatic var motion = true

    /** Changes whenever something that affects looks changes; screens compare it in onResume. */
    fun signature(ctx: Context): String {
        val p = Prefs(ctx)
        return "${p.theme}.${p.palette}.${p.cornerDp}.${p.playful}.${p.motif}.${p.numbers}.${p.glow}.${p.board}.${p.dockLabels}"
    }

    /** Loads the saved look into [P] and the Theme flags and sets the matching Android theme. Safe to call repeatedly. */
    fun apply(act: Activity) {
        load(act)
        act.setTheme(R.style.Theme_LiteClean)
        act.window.setBackgroundDrawable(ColorDrawable(P.BG))
    }

    /** Same as [apply] without an Activity: the cleaning overlay runs inside a service and still needs the look. */
    fun load(act: Context) {
        val p = Prefs(act)
        val pal = PALETTES[p.palette.coerceIn(0, PALETTES.size - 1)]
        val g = GROUNDS[p.theme.coerceIn(0, GROUNDS.size - 1)].v
        dark = true
        cornerDp = p.cornerDp.coerceIn(MIN_CORNER, MAX_CORNER)
        playful = p.playful
        motif = p.motif
        numbers = p.numbers
        glow = p.glow.coerceIn(0, 2)
        board = p.board.coerceIn(0, 1)
        dockLabels = p.dockLabels
        rtl = act.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        motion = motionAllowed(act)

        P.BG = g[0].toInt()
        P.BG2 = g[1].toInt()
        P.SURFACE = g[1].toInt()
        P.SURFACE_HI = g[2].toInt()
        P.RAISED3 = g[3].toInt()
        P.LINE = g[4].toInt()
        P.OUTLINE = g[5].toInt()
        P.TEXT = g[6].toInt()
        P.TEXT2 = g[7].toInt()
        P.TEXT3 = g[8].toInt()
        P.ACCENT = pal.accent.toInt()
        P.DARK = if (luminance(P.ACCENT) > 0.36f) 0xFF0A0A0A.toInt() else 0xFFF7F7F4.toInt()
        P.GREEN = 0xFF8BDB7F.toInt()
        P.BLUE = 0xFF8FD3FF.toInt()
        P.VIOLET = 0xFFB9A6FF.toInt()
        P.AMBER = 0xFFF2B84B.toInt()
        P.PINK = 0xFFFF8FB4.toInt()
        P.ORANGE = 0xFFFF9A62.toInt()
        P.DANGER = 0xFFFF6B5E.toInt()
    }

    /** Relative luminance of an sRGB colour, 0..1. */
    fun luminance(c: Int): Float {
        fun ch(v: Int): Double {
            val x = v / 255.0
            return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4)
        }
        return (0.2126 * ch((c shr 16) and 0xFF) + 0.7152 * ch((c shr 8) and 0xFF) + 0.0722 * ch(c and 0xFF)).toFloat()
    }

    private fun motionAllowed(ctx: Context): Boolean {
        val scale = try {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        } catch (_: Exception) {
            1f
        }
        val saver = try {
            (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode
        } catch (_: Exception) {
            false
        }
        return scale > 0f && !saver
    }

    /** Corner radius for cards, in px. Rows use [row], small chips [small]. */
    fun card(ctx: Context): Float = Ui.dp(ctx, cornerDp.toFloat()).toFloat()
    fun row(ctx: Context): Float = Ui.dp(ctx, cornerDp * 0.74f).toFloat()
    fun small(ctx: Context): Float = Ui.dp(ctx, cornerDp * 0.62f).toFloat()
    fun tiny(ctx: Context): Float = Ui.dp(ctx, maxOf(5f, cornerDp * 0.3f)).toFloat()
}
