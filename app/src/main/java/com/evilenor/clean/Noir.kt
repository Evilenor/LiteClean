// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max

/** Shared helpers for the Noir look: hairline cards on a near-black ground, one accent, mono numbers. */
object Noir {
    fun dp(ctx: Context, v: Float): Int = Ui.dp(ctx, v)

    /** Heavy display face for titles and the big number. */
    fun display(): Typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)

    /** Fixed-width digits when "mono numbers" is on, the display face otherwise. */
    fun numberFace(): Typeface = if (Theme.numbers) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else display()

    /** A filled rounded rectangle with a 1dp hairline. */
    fun card(ctx: Context, fill: Int = P.SURFACE, line: Int = P.LINE, radius: Float = Theme.card(ctx)): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = radius
            setStroke(max(1, dp(ctx, 1f)), line)
        }

    fun pill(color: Int, radiusPx: Float): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusPx
    }

    /** Pressed state is a slightly lighter fill; the normal state is [fill]. */
    fun pressable(ctx: Context, fill: Int, radius: Float, line: Int = P.LINE): StateListDrawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), card(ctx, P.mix(fill, P.TEXT, 0.07f), line, radius))
        addState(intArrayOf(), card(ctx, fill, line, radius))
    }

    /** Views shrink a little when pressed and spring back. The touch is not consumed, so clicks still work. */
    fun press(v: View, pressed: Float = 0.97f) {
        if (!Theme.playful) return
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> view.animate().scaleX(pressed).scaleY(pressed).setDuration(80).setInterpolator(DecelerateInterpolator()).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(OvershootInterpolator(2.2f)).start()
            }
            false
        }
    }

    fun tick(v: View) {
        if (!Theme.playful) return
        v.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
    }

    /** "387 MB" -> the number big and the unit small. */
    fun withSmallUnit(text: String, unitScale: Float = 0.38f): CharSequence {
        val i = text.lastIndexOf(' ')
        if (i <= 0) return text
        return SpannableString(text).apply { setSpan(RelativeSizeSpan(unitScale), i, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    }

    /** Soft breathing while something loads. */
    fun pulse(v: View, on: Boolean) {
        v.animate().cancel()
        if (!on || !Theme.motion) {
            v.alpha = 1f
            return
        }
        v.alpha = 0.45f
        v.animate().alpha(0.9f).setDuration(700).withEndAction { if (v.isAttachedToWindow) pulse(v, true) }.start()
    }

    private fun isLatin(text: CharSequence): Boolean = text.isNotEmpty() && text[0].code < 0x250

    /** Small tracked caps label above a group. */
    fun label(ctx: Context, text: CharSequence): TextView = TextView(ctx).apply {
        val latin = isLatin(text)
        this.text = if (latin) text.toString().uppercase() else text
        textSize = 11f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(P.TEXT3)
        letterSpacing = if (latin) 0.12f else 0f
        setPaddingRelative(dp(ctx, 6f), dp(ctx, 24f), 0, dp(ctx, 10f))
    }

    /** A rounded-square chip holding a tinted glyph. */
    fun chip(ctx: Context, icon: Int, tone: Tone, sizeDp: Int): FrameLayout = FrameLayout(ctx).apply {
        background = card(ctx, tone.bg(), P.a(tone.fg(), 0x30), Theme.small(ctx) * sizeDp / 52f)
        val pad = dp(ctx, sizeDp * 0.26f)
        addView(
            ImageView(ctx).apply {
                setImageResource(icon)
                setColorFilter(tone.fg(), PorterDuff.Mode.SRC_IN)
            },
            FrameLayout.LayoutParams(dp(ctx, sizeDp.toFloat()) - pad * 2, dp(ctx, sizeDp.toFloat()) - pad * 2, Gravity.CENTER),
        )
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** One list row inside a [group]: chip, title, optional subtitle, optional trailing view. */
    fun row(ctx: Context, icon: Int, tone: Tone, title: CharSequence, sub: CharSequence?, trailing: View?, onClick: (() -> Unit)?): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(ctx, 64f)
            setPaddingRelative(dp(ctx, 14f), dp(ctx, 10f), dp(ctx, 14f), dp(ctx, 10f))
        }
        row.addView(chip(ctx, icon, tone, 42), LinearLayout.LayoutParams(dp(ctx, 42f), dp(ctx, 42f)))
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(ctx).apply {
            text = title
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(P.TEXT)
        })
        if (sub != null) {
            col.addView(TextView(ctx).apply {
                text = sub
                textSize = 12f
                setTextColor(P.TEXT2)
            })
        }
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(ctx, 12f)
            marginEnd = dp(ctx, 8f)
        })
        if (trailing != null) row.addView(trailing)
        if (onClick != null) {
            row.isClickable = true
            row.setOnClickListener { onClick() }
        }
        return row
    }

    /** One bordered card around [rows], with hairlines between them. Rows are clipped to the card's corners. */
    fun group(ctx: Context, rows: List<View>): LinearLayout {
        val radius = Theme.card(ctx)
        val g = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = card(ctx, P.SURFACE, P.LINE, radius)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radius)
                }
            }
        }
        rows.forEachIndexed { i, r ->
            if (r.isClickable) {
                r.background = StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_pressed), android.graphics.drawable.ColorDrawable(P.a(P.TEXT, 0x12)))
                    addState(intArrayOf(), android.graphics.drawable.ColorDrawable(0))
                }
            }
            if (i > 0) {
                g.addView(
                    View(ctx).apply { setBackgroundColor(P.LINE) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, max(1, dp(ctx, 1f))).apply { marginStart = dp(ctx, 70f) },
                )
            }
            g.addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        return g
    }
}

/** A bordered card for one tool: spring press, pressed-lighter fill. */
class NoirCard(ctx: Context) : LinearLayout(ctx) {
    init {
        orientation = VERTICAL
        val r = Theme.card(ctx)
        background = Noir.pressable(ctx, P.SURFACE, r)
        val p = Ui.dp(ctx, 16f)
        setPaddingRelative(p, p, p, p)
        isClickable = true
        Noir.press(this)
    }
}

/** Floating navigation pill. The open tab is an accent capsule; labels show on every tab when asked. */
class DockItem(val icon: Int, val label: String, val onClick: () -> Unit)

class DockView(ctx: Context, items: List<DockItem>, selected: Int) : LinearLayout(ctx) {
    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = GradientDrawable().apply {
            setColor(P.a(P.SURFACE, 0xFF))
            cornerRadius = Ui.dp(ctx, 34f).toFloat()
            setStroke(Ui.dp(ctx, 1f), P.OUTLINE)
        }
        elevation = Ui.dp(ctx, 10f).toFloat()
        val p = Ui.dp(ctx, 6f)
        setPadding(p, p, p, p)
        items.forEachIndexed { i, item ->
            val on = i == selected
            val showLabel = on || Theme.dockLabels
            val tab = LinearLayout(ctx).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER
                contentDescription = item.label
                isClickable = true
                if (on) background = Noir.pill(P.ACCENT, Ui.dp(ctx, 28f).toFloat())
                setOnClickListener { item.onClick() }
            }
            Noir.press(tab, 0.94f)
            tab.addView(ImageView(ctx).apply {
                setImageResource(item.icon)
                setColorFilter(if (on) P.DARK else P.TEXT2, PorterDuff.Mode.SRC_IN)
            }, LayoutParams(Ui.dp(ctx, 22f), Ui.dp(ctx, 22f)))
            if (showLabel) {
                tab.addView(TextView(ctx).apply {
                    text = item.label
                    textSize = 10.5f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (on) P.DARK else P.TEXT2)
                    isSingleLine = true
                    gravity = Gravity.CENTER
                }, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dp(ctx, 2f) })
            }
            addView(tab, LayoutParams(0, Ui.dp(ctx, 56f), 1f).apply { if (i > 0) marginStart = Ui.dp(ctx, 2f) })
        }
    }
}

/** Multi-colour bar for the storage card. Segments are fractions of the whole; gaps are drawn between them. */
class SegmentBar(ctx: Context) : View(ctx) {
    private var segs: List<Pair<Float, Int>> = emptyList()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    fun set(list: List<Pair<Float, Int>>) {
        segs = list
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val w = width.toFloat()
        val gap = Ui.dp(context, 3f).toFloat()
        paint.color = P.a(P.TEXT, 0x14)
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, h / 2f, h / 2f, paint)
        var x = 0f
        val total = segs.sumOf { it.first.toDouble() }.toFloat().coerceAtLeast(0.0001f)
        val drawn = segs.filter { it.first / total * w > 2f }
        for ((i, s) in drawn.withIndex()) {
            val sw = s.first / total * w
            val l = x + if (i == 0) 0f else gap / 2f
            val r = x + sw - if (i == drawn.size - 1) 0f else gap / 2f
            if (r > l) {
                paint.color = s.second
                rect.set(l, 0f, r, h)
                canvas.drawRoundRect(rect, h / 2f, h / 2f, paint)
            }
            x += sw
        }
    }
}

/** Two-column grid: cards are Small (1x1), Wide (2x1) or Tall (1x2) and are placed first-fit. */
class CardGrid(ctx: Context) : ViewGroup(ctx) {
    private val gap = Ui.dp(ctx, 10f)
    private val baseRow = Ui.dp(ctx, 128f)
    private var cells: List<GridPlan.Cell> = emptyList()
    private var vis: List<View> = emptyList()
    private var rowH = baseRow

    fun addTile(v: View, w: Int, h: Int) {
        v.tag = intArrayOf(w, h)
        addView(v)
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val width = MeasureSpec.getSize(wSpec)
        val list = ArrayList<View>()
        for (i in 0 until childCount) if (getChildAt(i).visibility != GONE) list.add(getChildAt(i))
        vis = list
        cells = GridPlan.place(list.map { it.tag as IntArray })
        val colW = (width - gap) / 2
        var need = baseRow
        for ((i, c) in cells.withIndex()) {
            val cw = colW * c.w + gap * (c.w - 1)
            list[i].measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            val m = list[i].measuredHeight
            need = max(need, if (c.h == 1) m else (m - gap * (c.h - 1) + c.h - 1) / c.h)
        }
        rowH = need
        for ((i, c) in cells.withIndex()) {
            val cw = colW * c.w + gap * (c.w - 1)
            val ch = rowH * c.h + gap * (c.h - 1)
            list[i].measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY))
        }
        val rows = GridPlan.rows(cells)
        setMeasuredDimension(width, if (rows == 0) 0 else rows * rowH + (rows - 1) * gap)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val width = r - l
        val colW = (width - gap) / 2
        for ((i, c) in cells.withIndex()) {
            val v = vis[i]
            val x = c.col * (colW + gap)
            val y = c.row * (rowH + gap)
            val left = if (layoutDirection == LAYOUT_DIRECTION_RTL) width - x - v.measuredWidth else x
            v.layout(left, y, left + v.measuredWidth, y + v.measuredHeight)
        }
    }
}
