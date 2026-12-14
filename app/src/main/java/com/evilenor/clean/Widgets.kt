// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import kotlin.math.min

/** The big ring on the main screen: how full the storage is, with the cleanable amount in the middle. */
class RingView(ctx: Context) : View(ctx) {
    private var fraction = 0f
    private var scanning = false
    private var title = ""
    private var sub = ""

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = P.OUTLINE
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = P.ACCENT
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
    private val rect = RectF()
    private var spin = 0f

    fun show(title: String, sub: String, fraction: Float, scanning: Boolean) {
        this.title = title
        this.sub = sub
        this.fraction = fraction
        this.scanning = scanning
        invalidate()
    }

    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val sw = Ui.dp(context, 12f).toFloat()
        track.strokeWidth = sw
        arc.strokeWidth = sw
        val r = min(w, h) / 2f - sw
        rect.set(w / 2f - r, h / 2f - r, w / 2f + r, h / 2f + r)
        c.drawArc(rect, 0f, 360f, false, track)
        if (scanning) {
            c.drawArc(rect, spin, 90f, false, arc)
            spin = (spin + 7f) % 360f
            postInvalidateOnAnimation()
        } else {
            val sweep = 360f * fraction.coerceIn(0f, 1f)
            if (sweep > 0f) c.drawArc(rect, -90f, sweep, false, arc)
        }
        big.textSize = sp(34f)
        small.textSize = sp(13f)
        c.drawText(title, w / 2f, h / 2f + sp(6f), big)
        c.drawText(sub, w / 2f, h / 2f + sp(30f), small)
    }
}

/** A thin rounded progress bar. Turns red when nearly full. */
class BarView(ctx: Context) : View(ctx) {
    private var fraction = 0f
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = P.OUTLINE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    fun set(fraction: Float) {
        this.fraction = fraction.coerceIn(0f, 1f)
        fill.color = if (this.fraction > 0.9f) P.DANGER else P.ACCENT
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val rad = h / 2f
        rect.set(0f, 0f, w, h)
        c.drawRoundRect(rect, rad, rad, track)
        if (fraction > 0f) {
            rect.set(0f, 0f, maxOf(h, w * fraction), h)
            c.drawRoundRect(rect, rad, rad, fill)
        }
    }
}
