// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.evilenor.clean.update.Updater

/** The donate card with its softly beating heart, and the support link used by the card, Settings and About. */
object Support {
    /** Same support page as LiteDocs and LiteQR. */
    const val DONATE_URL = "https://the-evilenor.vercel.app/support"

    fun open(ctx: Context) {
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DONATE_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            // No browser: show the address so it can still be copied by eye.
            Ui.toast(ctx, DONATE_URL)
        }
    }

    /** A small accent capsule used as the trailing button of a row. */
    fun capsule(ctx: Context, text: CharSequence, fill: Int, ink: Int): TextView = TextView(ctx).apply {
        this.text = text
        textSize = 13f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(ink)
        gravity = Gravity.CENTER
        isSingleLine = true
        isClickable = true
        background = Noir.pill(fill, Ui.dp(ctx, 18f).toFloat())
        setPadding(Ui.dp(ctx, 16f), Ui.dp(ctx, 9f), Ui.dp(ctx, 16f), Ui.dp(ctx, 9f))
        Noir.press(this, 0.92f)
    }

    /** The heart gently pulses while the card is on screen (only when motion is allowed). */
    private fun beat(heart: View) {
        var anim: ObjectAnimator? = null
        heart.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (!Theme.motion) return
                anim = ObjectAnimator.ofPropertyValuesHolder(
                    v,
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.16f, 1f, 1.1f, 1f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.16f, 1f, 1.1f, 1f),
                ).apply {
                    duration = 1500
                    repeatCount = ObjectAnimator.INFINITE
                    interpolator = AccelerateDecelerateInterpolator()
                    start()
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                anim?.cancel()
                v.scaleX = 1f
                v.scaleY = 1f
            }
        })
    }

    /** Pink-gradient card: heart, "Support LiteClean", a line of why, and a Donate capsule. The whole card is the button. */
    fun donateCard(ctx: Context): View {
        val radius = Theme.card(ctx)
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            contentDescription = ctx.getString(R.string.donate_title)
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(P.mix(P.SURFACE, P.PINK, 0.30f), P.mix(P.SURFACE, P.PINK, 0.08f)),
            ).apply {
                cornerRadius = radius
                setStroke(Ui.dp(ctx, 1f), P.a(P.PINK, 0x55))
            }
            setPaddingRelative(Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 14f), Ui.dp(ctx, 14f))
            setOnClickListener { open(ctx) }
            Noir.press(this)
        }
        val heart = Noir.chip(ctx, R.drawable.i_heart, Tone.ROSE, 46)
        card.addView(heart, LinearLayout.LayoutParams(Ui.dp(ctx, 46f), Ui.dp(ctx, 46f)))
        beat(heart)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(ctx).apply {
            text = ctx.getString(R.string.donate_title)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(P.TEXT)
        })
        col.addView(TextView(ctx).apply {
            text = ctx.getString(R.string.donate_sub)
            textSize = 12f
            setTextColor(P.TEXT2)
        })
        card.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = Ui.dp(ctx, 12f)
            marginEnd = Ui.dp(ctx, 8f)
        })
        card.addView(capsule(ctx, ctx.getString(R.string.donate_button), P.PINK, P.DARK).apply { isClickable = false })
        return card
    }
}

/** The home-screen update bar: hidden until a newer release exists, then "Update" / progress / "Install". */
class UpdateBar(private val ctx: Context, private val ctl: () -> UpdateController) {
    private val button = Support.capsule(ctx, ctx.getString(R.string.update), P.ACCENT, P.DARK)
    private val row = Noir.row(ctx, R.drawable.i_refresh, Tone.CYAN, " ", " ", button) { ctl().showWhatsNew() }
    private val titleTv = (row.getChildAt(1) as LinearLayout).getChildAt(0) as TextView
    private val subTv = (row.getChildAt(1) as LinearLayout).getChildAt(1) as TextView
    private val progress = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        visibility = View.GONE
        progressTintList = android.content.res.ColorStateList.valueOf(P.ACCENT)
        progressBackgroundTintList = android.content.res.ColorStateList.valueOf(P.OUTLINE)
    }
    val view: View = Noir.group(ctx, listOf(row)).apply {
        addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 3f)))
        visibility = View.GONE
    }

    init {
        button.setOnClickListener { ctl().click() }
    }

    fun render(s: UpdateController.State) {
        val v = s.info?.version ?: ""
        progress.visibility = if (s.step == UpdateController.Step.DOWNLOADING) View.VISIBLE else View.GONE
        when (s.step) {
            UpdateController.Step.NONE -> {
                view.visibility = View.GONE
                return
            }
            UpdateController.Step.AVAILABLE -> {
                titleTv.text = ctx.getString(R.string.update_available, v)
                subTv.text = ctx.getString(R.string.update_sub_notes)
                button.text = ctx.getString(R.string.update)
            }
            UpdateController.Step.DOWNLOADING -> {
                titleTv.text = ctx.getString(R.string.update_downloading, s.pct)
                subTv.text = ctx.getString(R.string.update_sub_verified)
                button.text = ctx.getString(R.string.update_cancel)
                progress.progress = s.pct
            }
            UpdateController.Step.READY -> {
                titleTv.text = ctx.getString(R.string.update_ready, v)
                subTv.text = ctx.getString(R.string.update_sub_verified)
                button.text = ctx.getString(R.string.update_install)
            }
            UpdateController.Step.FAILED -> {
                titleTv.text = ctx.getString(R.string.update_failed)
                subTv.text = ctx.getString(R.string.update_sub_retry)
                button.text = ctx.getString(R.string.update)
            }
        }
        view.visibility = View.VISIBLE
    }

    companion object {
        /** Version line for About: "LiteClean 1.2.0". */
        fun versionLine(ctx: Context): String = ctx.getString(R.string.app_name) + " " + Updater.installedVersion(ctx)
    }
}
