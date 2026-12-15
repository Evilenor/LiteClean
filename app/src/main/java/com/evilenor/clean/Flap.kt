// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * The Noir status board: a row of split-flap cells. When the text changes the cells scramble through letters and
 * settle one by one, left to right. Letters only (the board is a brand element, so it stays in English).
 * With "plain" board or animations off it is a single line of text.
 */
class FlapBoardView(ctx: Context) : View(ctx) {
    private val letters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    private val gap = Ui.dp(ctx, 4f).toFloat()

    private var text = ""
    private var tone = P.TEXT
    private var shownTone = P.TEXT
    private var frame = -1
    private var salt = 0
    private var cells = MIN_CELLS
    private var cellW = 0f
    private var cellH = 0f

    private var flip: ValueAnimator? = null
    private var tint: ValueAnimator? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
    }
    private val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val clip = Path()
    private val rect = RectF()
    private var topShader: Shader? = null
    private var bottomShader: Shader? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    /** Shows [t] (A-Z, 0-9 and spaces) in colour [toneColor]. */
    fun show(t: String, toneColor: Int) {
        val clean = fold(t)
        setTone(toneColor)
        contentDescription = clean
        if (clean == text) return
        text = clean
        replay()
    }

    fun replay() {
        flip?.cancel()
        frame = -1
        if (!Theme.motion || Theme.board != 0 || !isAttachedToWindow) {
            invalidate()
            return
        }
        salt = Random.nextInt(letters.length)
        val total = max(21, 3 + 2 * (cells - 1)) + 1
        flip = ValueAnimator.ofInt(0, total).apply {
            duration = total * 52L
            interpolator = LinearInterpolator()
            addUpdateListener {
                frame = it.animatedValue as Int
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    frame = -1
                    invalidate()
                }
            })
            start()
        }
    }

    private fun setTone(c: Int) {
        if (c == tone) return
        tone = c
        tint?.cancel()
        if (!Theme.motion) {
            shownTone = c
            invalidate()
            return
        }
        tint = ValueAnimator.ofObject(ArgbEvaluator(), shownTone, c).apply {
            duration = 600
            addUpdateListener {
                shownTone = it.animatedValue as Int
                invalidate()
            }
            start()
        }
    }

    private fun fold(raw: String): String {
        val sb = StringBuilder()
        for (ch in raw.trim().uppercase()) {
            when {
                ch in 'A'..'Z' || ch in '0'..'9' -> sb.append(ch)
                ch == ' ' || ch == '-' || ch == '_' || ch == '/' || ch == ',' -> if (sb.isNotEmpty() && sb.last() != ' ') sb.append(' ')
            }
        }
        return sb.toString().trim()
    }

    /** Trims to whole words so a long text never shows half a word. */
    private fun fit(t: String, n: Int): String {
        if (t.length <= n) return t
        var built = ""
        for (w in t.split(' ').filter { it.isNotEmpty() }) {
            val next = if (built.isEmpty()) w else "$built $w"
            if (next.length > n) break
            built = next
        }
        return if (built.length >= 4) built else t.take(n).trimEnd()
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = MeasureSpec.getSize(wSpec)
        val minCell = Ui.dp(context, 26f)
        cells = ((w + gap) / (minCell + gap)).toInt().coerceIn(MIN_CELLS, MAX_CELLS)
        cellW = (w - gap * (cells - 1)) / cells
        cellH = (cellW * 1.4f).coerceIn(Ui.dp(context, 38f).toFloat(), Ui.dp(context, 54f).toFloat())
        val h = if (Theme.board == 0) cellH.toInt() else Ui.dp(context, 44f)
        setMeasuredDimension(w, h)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val top = P.SURFACE_HI
        val bottom = P.SURFACE
        val half = cellH / 2f
        topShader = LinearGradient(0f, 0f, 0f, half, top, P.mix(top, bottom, 0.45f), Shader.TileMode.CLAMP)
        bottomShader = LinearGradient(0f, half, 0f, cellH, bottom, P.mix(bottom, P.BG, 0.55f), Shader.TileMode.CLAMP)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (text.isNotEmpty() && frame < 0) replay()
    }

    override fun onDetachedFromWindow() {
        flip?.cancel()
        tint?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (text.isEmpty()) return
        if (Theme.board != 0) {
            drawPlain(canvas)
            return
        }
        val target = fit(text, cells)
        val len = target.length
        var rowW = gap * (len - 1)
        for (c in target) rowW += if (c == ' ') cellW * 0.45f else cellW
        var x = (width - rowW) / 2f
        val f = frame
        ink.textSize = cellW * 0.66f
        ink.color = shownTone
        val radius = Theme.tiny(context)
        hair.strokeWidth = Ui.dp(context, 1f).toFloat()
        hair.color = P.LINE
        val dy = -(ink.ascent() + ink.descent()) / 2f
        for (i in 0 until len) {
            val ch = when {
                f in 0 until (3 + i * 2) -> letters[(f * 7 + i * 11 + salt) % letters.length]
                else -> target[i]
            }
            if (ch == ' ') {
                x += cellW * 0.45f + gap
                continue
            }
            canvas.save()
            canvas.translate(x, 0f)
            rect.set(0f, 0f, cellW, cellH)
            clip.rewind()
            clip.addRoundRect(rect, radius, radius, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(clip)
            fill.shader = topShader
            canvas.drawRect(0f, 0f, cellW, cellH / 2f, fill)
            fill.shader = bottomShader
            canvas.drawRect(0f, cellH / 2f, cellW, cellH, fill)
            fill.shader = null
            canvas.restore()
            canvas.drawPath(clip, hair)
            canvas.drawText(ch.toString(), cellW / 2f, cellH / 2f + dy, ink)
            fill.color = P.a(P.BG, 0xB0)
            canvas.drawRect(0f, cellH / 2f - 0.75f, cellW, cellH / 2f + 0.75f, fill)
            canvas.restore()
            x += cellW + gap
        }
    }

    private fun drawPlain(canvas: Canvas) {
        ink.typeface = Noir.numberFace()
        ink.textSize = Ui.dp(context, 26f).toFloat()
        ink.letterSpacing = 0.12f
        ink.color = shownTone
        val dy = -(ink.ascent() + ink.descent()) / 2f
        canvas.drawText(text, width / 2f, height / 2f + dy, ink)
        ink.typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
        ink.letterSpacing = 0f
    }

    private companion object {
        const val MIN_CELLS = 10
        const val MAX_CELLS = 12
    }
}
