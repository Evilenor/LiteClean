// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Gradient colors for a fill level: calm, warning, danger. */
fun levelColors(fraction: Float): IntArray = when {
    fraction > 0.9f -> intArrayOf(P.PINK, P.DANGER)
    fraction > 0.75f -> intArrayOf(P.ORANGE, P.AMBER)
    else -> intArrayOf(P.BLUE, P.ACCENT, P.GREEN)
}

/**
 * The big ring on the main screen. Three looks:
 * scanning (spinning arc and a live counter), ready (storage fill and the junk found), done (check mark and bytes freed).
 */
class HeroView(ctx: Context) : View(ctx) {
    private enum class Mode { SCAN, READY, DONE }

    private var mode = Mode.SCAN
    private var fraction = 0f
    private var bytes = 0L
    private var sub = ""
    private var hint = ""
    private var progress = 1f
    private var spin = 0f
    private var anim: ValueAnimator? = null
    private var colors = levelColors(0f)

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = P.OUTLINE
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = P.TEXT
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = P.TEXT2
        textAlign = Paint.Align.CENTER
    }
    private val mark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = P.GREEN
    }
    private val rect = RectF()
    private val path = Path()
    private val matrix = Matrix()

    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
    private fun dp(v: Float) = Ui.dp(context, v).toFloat()

    private fun play() {
        anim?.cancel()
        progress = 0f
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 850
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    /** Scan in progress. [found] is the junk counted so far, [label] the folder being looked at. */
    fun scanning(found: Long, label: String) {
        anim?.cancel()
        mode = Mode.SCAN
        bytes = found
        sub = label
        hint = ""
        progress = 1f
        colors = levelColors(0f)
        invalidate()
    }

    /** Scan finished: [junk] bytes can be cleaned; [storageFraction] is how full the phone is. */
    fun ready(junk: Long, label: String, hintText: String, storageFraction: Float) {
        mode = Mode.READY
        bytes = junk
        sub = label
        hint = hintText
        fraction = storageFraction.coerceIn(0f, 1f)
        colors = levelColors(fraction)
        play()
    }

    /** Cleaning finished: [freed] bytes were released. */
    fun done(freed: Long, label: String, hintText: String) {
        mode = Mode.DONE
        bytes = freed
        sub = label
        hint = hintText
        fraction = 1f
        colors = intArrayOf(P.GREEN, P.ACCENT, P.GREEN)
        play()
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        super.onDetachedFromWindow()
    }

    private fun fit(p: Paint, text: String, maxW: Float, startSp: Float) {
        var s = startSp
        p.textSize = sp(s)
        while (p.measureText(text) > maxW && s > 14f) {
            s -= 2f
            p.textSize = sp(s)
        }
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val sw = dp(14f)
        val r = min(w, h) / 2f - sw - dp(8f)

        // Soft glow behind the ring.
        glow.shader = RadialGradient(cx, cy, r * 1.35f, intArrayOf(P.a(colors[colors.size / 2], 0x3A), P.a(colors[0], 0)), null, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r * 1.35f, glow)

        // Ticks inside the ring; the lit ones follow the fill.
        val lit = if (mode == Mode.SCAN) 0f else fraction * progress
        tick.strokeWidth = dp(2f)
        val ri = r - sw / 2f - dp(12f)
        val len = dp(6f)
        for (i in 0 until 60) {
            val ang = Math.toRadians(i * 6.0 - 90.0)
            val on = i / 60f < lit
            tick.color = if (on) P.a(colors[colors.size / 2], 0xCC) else P.a(P.WHITE, 0x1C)
            c.drawLine(
                cx + (ri * cos(ang)).toFloat(), cy + (ri * sin(ang)).toFloat(),
                cx + ((ri - len) * cos(ang)).toFloat(), cy + ((ri - len) * sin(ang)).toFloat(), tick,
            )
        }

        // Track + arc.
        track.strokeWidth = sw
        arc.strokeWidth = sw
        rect.set(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(rect, 0f, 360f, false, track)
        val sweep: Float
        val rot: Float
        if (mode == Mode.SCAN) {
            sweep = 110f
            rot = spin
            spin = (spin + 6f) % 360f
        } else {
            sweep = 360f * (if (mode == Mode.DONE) 1f else fraction) * progress
            rot = -90f
        }
        val cols = if (colors.size == 2) intArrayOf(colors[0], colors[1], colors[0]) else colors
        val sg = SweepGradient(cx, cy, cols, null)
        matrix.setRotate(rot, cx, cy)
        sg.setLocalMatrix(matrix)
        arc.shader = sg
        if (sweep > 0.5f) c.drawArc(rect, rot, sweep, false, arc)

        // Center text.
        val maxW = (r - sw) * 1.55f
        val title = if (mode == Mode.READY && bytes == 0L) "\u2713" else Fmt.size((bytes * (if (mode == Mode.SCAN) 1f else progress)).toLong())
        fit(big, title, maxW, 38f)
        small.textSize = sp(13f)
        val baseY = if (mode == Mode.DONE) cy + dp(30f) else cy + dp(8f)
        if (mode == Mode.DONE) {
            val s = dp(20f) * (0.6f + 0.4f * progress)
            mark.strokeWidth = dp(6f)
            path.reset()
            path.moveTo(cx - s * 0.9f, cy - dp(34f))
            path.lineTo(cx - s * 0.25f, cy - dp(34f) + s * 0.7f)
            path.lineTo(cx + s * 1.0f, cy - dp(34f) - s * 0.7f)
            c.drawPath(path, mark)
        }
        c.drawText(title, cx, baseY, big)
        c.drawText(sub, cx, baseY + dp(26f), small)
        if (hint.isNotEmpty()) {
            small.textSize = sp(11f)
            small.color = P.a(P.TEXT2, 0xB0)
            c.drawText(hint, cx, baseY + dp(44f), small)
            small.color = P.TEXT2
        }
        if (mode == Mode.SCAN) postInvalidateOnAnimation()
    }
}

/** A rounded progress bar with a gradient that warms up as it fills. */
class BarView(ctx: Context) : View(ctx) {
    private var fraction = 0f
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = P.OUTLINE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    fun set(fraction: Float) {
        this.fraction = fraction.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val rad = h / 2f
        rect.set(0f, 0f, w, h)
        c.drawRoundRect(rect, rad, rad, track)
        if (fraction > 0f) {
            val right = maxOf(h, w * fraction)
            val cols = levelColors(fraction)
            fill.shader = LinearGradient(0f, 0f, right, 0f, cols[0], cols[cols.size - 1], Shader.TileMode.CLAMP)
            rect.set(0f, 0f, right, h)
            c.drawRoundRect(rect, rad, rad, fill)
        }
    }
}

/** A pill switch. [onChange] is called only for taps, not for set(). */
class ToggleView(ctx: Context) : View(ctx) {
    var onChange: ((Boolean) -> Unit)? = null
    var checked = false
        private set
    private var pos = 0f
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = P.WHITE }
    private val rect = RectF()

    init {
        isClickable = true
        setOnClickListener {
            setChecked(!checked, true)
            onChange?.invoke(checked)
        }
    }

    fun set(on: Boolean) = setChecked(on, false)

    private fun setChecked(on: Boolean, animate: Boolean) {
        checked = on
        val to = if (on) 1f else 0f
        if (animate && isAttachedToWindow) {
            ValueAnimator.ofFloat(pos, to).apply {
                duration = 140
                addUpdateListener {
                    pos = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            pos = to
            invalidate()
        }
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(Ui.dp(context, 46f), Ui.dp(context, 28f))
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        alpha = if (e.actionMasked == MotionEvent.ACTION_DOWN) 0.8f else 1f
        return super.onTouchEvent(e)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        track.color = if (isEnabled) P.mix(P.OUTLINE, P.ACCENT, pos) else P.a(P.OUTLINE, 0x80)
        rect.set(0f, 0f, w, h)
        c.drawRoundRect(rect, h / 2f, h / 2f, track)
        val kr = h / 2f - Ui.dp(context, 3f)
        val kx = h / 2f + (w - h) * pos
        knob.color = if (pos > 0.5f) P.DARK else P.TEXT2
        c.drawCircle(kx, h / 2f, kr, knob)
    }
}
