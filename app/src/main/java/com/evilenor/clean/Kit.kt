// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.content.Context
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** A fully rounded button: accent fill when [primary], quiet bordered fill otherwise. [label] can be changed at any time. */
class PillButton(ctx: Context, text: CharSequence, iconRes: Int, primary: Boolean, radiusDp: Float = 18f) : LinearLayout(ctx) {
    val label = TextView(ctx)
    private val fg = if (primary) P.DARK else P.TEXT

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        val r = Ui.dp(ctx, maxOf(radiusDp, 28f)).toFloat()
        background = if (primary) {
            GradientDrawable().apply {
                setColor(P.ACCENT)
                cornerRadius = r
            }
        } else {
            Noir.card(ctx, P.RAISED3, P.OUTLINE, r)
        }
        if (iconRes != 0) {
            val ic = ImageView(ctx)
            ic.setImageResource(iconRes)
            ic.setColorFilter(fg, PorterDuff.Mode.SRC_IN)
            addView(ic, LayoutParams(Ui.dp(ctx, 20f), Ui.dp(ctx, 20f)).apply { marginEnd = Ui.dp(ctx, 8f) })
        }
        label.text = text
        label.textSize = 16f
        label.typeface = Typeface.DEFAULT_BOLD
        label.setTextColor(fg)
        label.isSingleLine = true
        addView(label)
        setPadding(Ui.dp(ctx, 18f), 0, Ui.dp(ctx, 18f), 0)
        minimumHeight = Ui.dp(ctx, 48f)
        isClickable = true
        Kit.press(this)
    }
}

/** Builders for the programmatic UI, so every screen looks the same. */
class Kit(val ctx: Context) {
    val match = ViewGroup.LayoutParams.MATCH_PARENT
    val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    fun dp(v: Int): Int = Ui.dp(ctx, v.toFloat())

    fun round(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius.toInt()).toFloat()
        if (stroke > 0) setStroke(dp(stroke), strokeColor)
    }

    fun text(text: CharSequence, sp: Float, color: Int, bold: Boolean = false): TextView = TextView(ctx).apply {
        this.text = text
        textSize = sp
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    fun col(): LinearLayout = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

    fun row(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    /** Bordered surface: raised fill and a hairline. */
    fun card(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = Noir.card(ctx, P.SURFACE, P.LINE, Theme.row(ctx))
        setPaddingRelative(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(12) }
    }

    fun icon(res: Int, tint: Int, size: Int): ImageView = ImageView(ctx).apply {
        setImageResource(res)
        setColorFilter(tint, PorterDuff.Mode.SRC_IN)
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    /** Round tinted badge holding an icon. */
    fun chip(res: Int, color: Int, size: Int = 40): FrameLayout = FrameLayout(ctx).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(P.a(color, 0x26))
        }
        val pad = dp(size / 4 + 1)
        val ic = ImageView(ctx).apply {
            setImageResource(res)
            setColorFilter(color, PorterDuff.Mode.SRC_IN)
        }
        addView(ic, FrameLayout.LayoutParams(dp(size) - pad * 2, dp(size) - pad * 2, Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
    }

    fun pill(text: CharSequence, icon: Int, primary: Boolean, onClick: () -> Unit): PillButton =
        PillButton(ctx, text, icon, primary).apply { setOnClickListener { onClick() } }

    fun spacer(h: Int): View = View(ctx).apply { layoutParams = LinearLayout.LayoutParams(match, dp(h)) }

    /** Title bar with a back arrow for the inner screens. */
    fun topBar(title: CharSequence, onBack: () -> Unit): View {
        val bar = row()
        val back = FrameLayout(ctx).apply {
            background = Noir.card(ctx, P.SURFACE, P.LINE, Theme.small(ctx))
            addView(
                ImageView(ctx).apply {
                    setImageResource(R.drawable.i_back)
                    setColorFilter(P.TEXT, PorterDuff.Mode.SRC_IN)
                    // The arrow points left; flip it for right-to-left languages.
                    scaleX = if (ctx.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) -1f else 1f
                },
                FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER),
            )
            isClickable = true
            setOnClickListener { onBack() }
            press(this)
        }
        bar.addView(back, LinearLayout.LayoutParams(dp(42), dp(42)))
        bar.addView(text(title, 22f, P.TEXT, true).apply { typeface = Noir.display(); letterSpacing = -0.02f }, LinearLayout.LayoutParams(wrap, wrap).apply { marginStart = dp(12) })
        return bar
    }

    companion object {
        /** Gentle press feedback; the touch is not consumed, so clicks still work. */
        fun press(v: View) {
            v.setOnTouchListener { view, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(80).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        view.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                }
                false
            }
        }
    }
}
