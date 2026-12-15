// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** What the hero is doing. The board text is fixed English (it is a brand element), the tone follows the state. */
enum class HeroMode(val board: String, val glow: Float) {
    IDLE("STANDBY", 0.35f),
    SCAN("SCANNING", 0.8f),
    READY("JUNK FOUND", 1f),
    CLEAN("CLEANING", 0.9f),
    DONE("ALL CLEAN", 0.6f),
    NEED("NEED ACCESS", 0.5f),
}

/**
 * The Noir hero card: a soft accent glow and star dots on a near-black card, a status chip, one huge mono number,
 * the split-flap status board and one accent pill. Same job as the old Stage: one number, one button.
 */
class NoirHero(ctx: Context) : FrameLayout(ctx) {
    private val chip = TextView(ctx)
    private val review = TextView(ctx)
    private val number = TextView(ctx)
    private val sub = TextView(ctx)
    private val board = FlapBoardView(ctx)
    val button = PillButton(ctx, "", 0, true, 30f)

    var onButton: () -> Unit = {}
    var onReview: () -> Unit = {}

    private var mode = HeroMode.IDLE
    private var level = HeroMode.IDLE.glow
    private var levelAnim: ValueAnimator? = null
    private var breathe: ValueAnimator? = null
    private var breath = 0f
    private var shown = 0L
    private var counter: ValueAnimator? = null

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val radius = Theme.card(ctx)
    private val dots = FloatArray(DOTS * 3)

    init {
        setWillNotDraw(false)
        background = Noir.card(ctx, P.SURFACE, P.LINE, radius)
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        val rnd = Random(7)
        for (i in 0 until DOTS) {
            dots[i * 3] = rnd.nextFloat()
            dots[i * 3 + 1] = rnd.nextFloat() * 0.62f
            dots[i * 3 + 2] = rnd.nextFloat()
        }
        val pad = Ui.dp(ctx, 20f)

        fun capsule(t: TextView) {
            t.textSize = 12f
            t.typeface = Typeface.DEFAULT_BOLD
            t.setTextColor(P.TEXT2)
            t.background = Noir.card(ctx, P.a(P.TEXT, 0x0D), P.OUTLINE, Ui.dp(ctx, 16f).toFloat())
            t.setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 6f), Ui.dp(ctx, 12f), Ui.dp(ctx, 6f))
            t.isSingleLine = true
        }
        capsule(chip)
        addView(chip, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START or Gravity.TOP).apply {
            marginStart = pad
            topMargin = pad
        })
        capsule(review)
        review.setTextColor(P.ACCENT)
        review.isClickable = true
        review.setOnClickListener { onReview() }
        Noir.press(review)
        addView(review, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.TOP).apply {
            marginEnd = pad
            topMargin = pad
        })

        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        number.apply {
            textSize = 68f
            typeface = Noir.numberFace()
            setTextColor(P.TEXT)
            includeFontPadding = false
            isSingleLine = true
            letterSpacing = -0.04f
            gravity = Gravity.CENTER
            accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        }
        col.addView(number, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        sub.apply {
            textSize = 13f
            setTextColor(P.TEXT2)
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(ctx, 6f), 0, Ui.dp(ctx, 18f))
        }
        col.addView(sub, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        col.addView(board, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        button.setOnClickListener { onButton() }
        col.addView(button, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 58f)).apply { topMargin = Ui.dp(ctx, 18f) })
        addView(col, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
            setMargins(pad, pad, pad, pad)
        })
        minimumHeight = Ui.dp(ctx, 420f)
        setMode(HeroMode.IDLE)
    }

    private fun boardTone(m: HeroMode): Int = when (m) {
        HeroMode.READY -> P.ACCENT
        HeroMode.DONE -> P.GREEN
        HeroMode.NEED -> P.AMBER
        HeroMode.IDLE -> P.TEXT2
        else -> P.TEXT
    }

    fun setMode(m: HeroMode) {
        val changed = m != mode
        mode = m
        board.show(m.board, boardTone(m))
        number.setTextColor(if (m == HeroMode.DONE) P.GREEN else P.TEXT)
        levelAnim?.cancel()
        if (Theme.motion && changed) {
            levelAnim = ValueAnimator.ofFloat(level, m.glow).apply {
                duration = 500
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    level = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        } else {
            level = m.glow
            invalidate()
        }
        startBreathing()
    }

    private fun startBreathing() {
        breathe?.cancel()
        breathe = null
        breath = 0f
        val live = mode == HeroMode.SCAN || mode == HeroMode.CLEAN
        if (!live || !Theme.motion || !isAttachedToWindow || Theme.glow == 0) {
            invalidate()
            return
        }
        breathe = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1800
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                breath = sin((it.animatedValue as Float) * 2f * PI.toFloat()) * 0.5f + 0.5f
                invalidate()
            }
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startBreathing()
    }

    override fun onDetachedFromWindow() {
        breathe?.cancel()
        levelAnim?.cancel()
        counter?.cancel()
        super.onDetachedFromWindow()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val w = width.toFloat()
        val strength = when (Theme.glow) {
            0 -> 0f
            2 -> 1.0f
            else -> 0.6f
        }
        if (strength > 0f) {
            val a = (level * strength * (0.78f + 0.22f * breath)).coerceIn(0f, 1f)
            val r = w * 0.95f
            glowPaint.shader = RadialGradient(
                w / 2f, 0f, r,
                intArrayOf(P.a(P.ACCENT, (0x5C * a).toInt()), P.a(P.ACCENT, (0x1E * a).toInt()), 0),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, height.toFloat(), glowPaint)
        }
        if (Theme.motif) {
            for (i in 0 until DOTS) {
                val x = dots[i * 3] * w
                val y = dots[i * 3 + 1] * height
                val sz = Ui.dp(context, 0.7f + dots[i * 3 + 2] * 0.9f).toFloat()
                dotPaint.color = P.a(P.TEXT, 0x14 + (dots[i * 3 + 2] * 0x30).toInt())
                canvas.drawCircle(x, y, sz, dotPaint)
            }
        }
        super.dispatchDraw(canvas)
    }

    /** Sets the big number (null shows a dash). Counts up smoothly when [animate]. */
    fun setBytes(bytes: Long?, animate: Boolean) {
        counter?.cancel()
        if (bytes == null) {
            number.text = "—"
            shown = 0L
            return
        }
        if (!animate || !Theme.motion || bytes == shown) {
            shown = bytes
            number.text = Noir.withSmallUnit(Fmt.size(bytes))
            return
        }
        counter = ValueAnimator.ofFloat(shown.toFloat(), bytes.toFloat()).apply {
            duration = 700
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                shown = (it.animatedValue as Float).toLong()
                number.text = Noir.withSmallUnit(Fmt.size(shown))
            }
            start()
        }
    }

    fun setTexts(captionText: String, subText: String, buttonText: String, buttonEnabled: Boolean, reviewText: String?) {
        chip.text = captionText
        sub.text = subText
        button.label.text = buttonText
        button.alpha = if (buttonEnabled) 1f else 0.5f
        button.isEnabled = buttonEnabled
        review.text = reviewText ?: ""
        review.visibility = if (reviewText == null) View.GONE else View.VISIBLE
    }

    private companion object {
        const val DOTS = 46
    }
}
