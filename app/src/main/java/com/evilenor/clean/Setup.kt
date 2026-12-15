// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * The permissions LiteClean can use, in the order they are asked. Each one is explained in plain words, opens the
 * exact Settings page (not a long list to search), and the app brings itself back to the front once it is on.
 */
object Setup {
    enum class Step(val key: String, val icon: Int, val tone: Tone) {
        FILES("files", R.drawable.i_folder, Tone.BLUE),
        USAGE("usage", R.drawable.i_apps, Tone.VIOLET),
        BOT("bot", R.drawable.i_sweep, Tone.AMBER),
    }

    const val EXTRA_MANUAL = "manual"

    /** After "Not now" the wizard stays quiet this long (the Permissions row in Settings still opens it). */
    const val SKIP_MS = 3L * 24 * 60 * 60 * 1000

    fun applicable(s: Step): Boolean = when (s) {
        Step.FILES -> true
        Step.USAGE -> Apps.statsSupported()
        Step.BOT -> CacheBot.supported()
    }

    fun granted(ctx: Context, s: Step): Boolean = when (s) {
        Step.FILES -> Fs.hasFileAccess(ctx)
        Step.USAGE -> Apps.hasUsageAccess(ctx)
        Step.BOT -> CacheBot.enabled(ctx)
    }

    fun missing(ctx: Context): List<Step> = Step.entries.filter { applicable(it) && !granted(ctx, it) }

    fun skippedRecently(prefs: Prefs, s: Step): Boolean {
        val t = prefs.setupSkippedAt(s.key)
        return t > 0L && System.currentTimeMillis() - t < SKIP_MS
    }

    /** What the wizard still has to ask on a normal start. */
    fun due(ctx: Context, prefs: Prefs): List<Step> = missing(ctx).filter { !skippedRecently(prefs, it) }

    /** Opens the exact Settings page for [s]. */
    fun open(a: Activity, s: Step) {
        when (s) {
            Step.FILES -> Fs.requestAccess(a)
            Step.USAGE -> {
                try {
                    a.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${a.packageName}")))
                } catch (_: Exception) {
                    try {
                        a.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                    } catch (_: Exception) {
                    }
                }
            }
            Step.BOT -> {
                var done = false
                if (Build.VERSION.SDK_INT >= 31) {
                    // Newer Android opens LiteClean's own switch; older versions only have the list.
                    val me = ComponentName(a, CacheClearService::class.java).flattenToString()
                    try {
                        a.startActivity(
                            Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                                .putExtra("android.intent.extra.COMPONENT_NAME", me),
                        )
                        done = true
                    } catch (_: Exception) {
                    }
                }
                if (!done) CacheBot.openSettings(a)
            }
        }
    }

    fun titleRes(s: Step): Int = when (s) {
        Step.FILES -> R.string.setup_files_title
        Step.USAGE -> R.string.setup_usage_title
        Step.BOT -> R.string.setup_bot_title
    }

    fun whyRes(s: Step): Int = when (s) {
        Step.FILES -> R.string.setup_files_why
        Step.USAGE -> R.string.setup_usage_why
        Step.BOT -> R.string.setup_bot_why
    }

    fun safeRes(s: Step): Int = when (s) {
        Step.FILES -> R.string.setup_files_safe
        Step.USAGE -> R.string.setup_usage_safe
        Step.BOT -> R.string.setup_bot_safe
    }

    fun howRes(s: Step): Int = when (s) {
        Step.FILES -> R.string.setup_files_how
        Step.USAGE -> R.string.setup_usage_how
        Step.BOT -> R.string.setup_bot_how
    }

    fun btnRes(s: Step): Int = when (s) {
        Step.FILES -> R.string.setup_files_btn
        Step.USAGE -> R.string.setup_usage_btn
        Step.BOT -> R.string.setup_bot_btn
    }
}

/** The set-up wizard: one permission at a time, then straight on to work. */
class SetupActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var k: Kit
    private lateinit var body: LinearLayout
    private val ui = Handler(Looper.getMainLooper())

    private var manual = false

    /** The step whose Settings page was opened and has not been seen switched on yet. */
    private var tried: Setup.Step? = null
    private var watching: Setup.Step? = null
    private var watchSince = 0L
    private val skipped = HashSet<Setup.Step>()

    private val watch = object : Runnable {
        override fun run() {
            val s = watching ?: return
            if (Setup.granted(this@SetupActivity, s)) {
                watching = null
                bringBack()
                return
            }
            if (SystemClock.elapsedRealtime() - watchSince > 5L * 60 * 1000) {
                watching = null
                return
            }
            ui.postDelayed(this, 300)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        k = Kit(this)
        manual = intent.getBooleanExtra(Setup.EXTRA_MANUAL, false)
        Ui.edgeToEdge(this)
        val frame = FrameLayout(this)
        val scroll = ScrollView(this).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
        }
        body = k.col().apply { setPaddingRelative(k.dp(16), k.dp(14), k.dp(16), k.dp(28)) }
        scroll.addView(body, ViewGroup.LayoutParams(k.match, k.wrap))
        frame.addView(scroll, FrameLayout.LayoutParams(k.match, k.match))
        Ui.padForBars(frame)
        setContentView(frame)
    }

    override fun onResume() {
        super.onResume()
        ui.removeCallbacks(watch)
        watching = null
        CacheBot.afterEnable = null
        render()
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        CacheBot.afterEnable = null
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!manual) {
            // Leaving the wizard counts as "Not now" for what is still missing.
            for (s in Setup.missing(this)) prefs.skipSetup(s.key)
            setResult(RESULT_OK)
        }
        super.onBackPressed()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }

    // ---------------------------------------------------------------- Actions

    private fun go(s: Setup.Step) {
        tried = s
        Setup.open(this, s)
        // The system page is now on screen; watch for the switch and pull LiteClean back as soon as it is on.
        watching = s
        watchSince = SystemClock.elapsedRealtime()
        ui.removeCallbacks(watch)
        ui.postDelayed(watch, 300)
        if (s == Setup.Step.BOT) CacheBot.afterEnable = SetupActivity::class.java
    }

    private fun bringBack() {
        try {
            startActivity(
                Intent(this, SetupActivity::class.java)
                    .putExtra(Setup.EXTRA_MANUAL, manual)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        } catch (_: Exception) {
        }
    }

    private fun notNow(s: Setup.Step) {
        skipped.add(s)
        if (!manual) prefs.skipSetup(s.key)
        tried = null
        Noir.tick(body)
        render()
    }

    private fun leave() {
        setResult(RESULT_OK)
        finish()
    }

    // ---------------------------------------------------------------- Drawing

    private fun render() {
        body.removeAllViews()
        val steps = Setup.Step.entries.filter { Setup.applicable(it) }
        val missing = steps.filter { !Setup.granted(this, it) }
        val queue = missing.filter { it !in skipped && (manual || !Setup.skippedRecently(prefs, it)) }
        val cur = queue.firstOrNull()

        if (manual) body.addView(k.topBar(getString(R.string.perm_title)) { leave() })

        if (cur == null) {
            renderEnd(steps, missing.isEmpty())
            return
        }

        body.addView(
            k.text(getString(R.string.setup_title), 28f, P.TEXT, true).apply {
                typeface = Noir.display()
                letterSpacing = -0.02f
            },
            LinearLayout.LayoutParams(k.wrap, k.wrap).apply { topMargin = k.dp(if (manual) 18 else 6) },
        )
        body.addView(
            k.text(getString(R.string.setup_sub), 14f, P.TEXT2),
            LinearLayout.LayoutParams(k.wrap, k.wrap).apply { topMargin = k.dp(6) },
        )
        body.addView(progress(steps, cur), LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(18) })

        val index = steps.indexOf(cur) + 1
        val card = k.card()
        val head = k.row()
        head.addView(k.chip(cur.icon, cur.tone.fg(), 46))
        val titles = k.col()
        titles.addView(k.text(getString(R.string.setup_step_fmt, index, steps.size), 12f, P.TEXT2))
        titles.addView(k.text(getString(Setup.titleRes(cur)), 19f, P.TEXT, true))
        head.addView(titles, LinearLayout.LayoutParams(0, k.wrap, 1f).apply { marginStart = k.dp(12) })
        card.addView(head)
        card.addView(
            k.text(getString(Setup.whyRes(cur)), 14.5f, P.TEXT),
            LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(14) },
        )
        val safe = k.row()
        safe.addView(k.icon(R.drawable.i_shield, P.GREEN, 18))
        safe.addView(
            k.text(getString(Setup.safeRes(cur)), 13f, P.TEXT2),
            LinearLayout.LayoutParams(0, k.wrap, 1f).apply { marginStart = k.dp(8) },
        )
        card.addView(safe, LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(12) })
        card.addView(
            k.text(getString(Setup.howRes(cur)), 13f, cur.tone.fg(), true),
            LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(12) },
        )
        if (tried == cur) {
            card.addView(
                k.text(getString(R.string.setup_not_yet), 13f, P.AMBER),
                LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(10) },
            )
        }
        body.addView(card)

        body.addView(
            k.pill(getString(Setup.btnRes(cur)), 0, true) { go(cur) },
            LinearLayout.LayoutParams(k.match, k.dp(54)).apply { topMargin = k.dp(16) },
        )
        body.addView(
            k.pill(getString(R.string.setup_not_now), 0, false) { notNow(cur) },
            LinearLayout.LayoutParams(k.match, k.dp(48)).apply { topMargin = k.dp(10) },
        )

        if (cur == Setup.Step.BOT && Build.VERSION.SDK_INT >= 33) {
            // Android 13+ greys out Accessibility for apps installed outside a store until this is allowed.
            val help = k.card()
            help.addView(k.text(getString(R.string.setup_restricted), 13f, P.TEXT2))
            help.addView(
                k.pill(getString(R.string.setup_open_info), 0, false) {
                    try {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                    } catch (_: Exception) {
                    }
                },
                LinearLayout.LayoutParams(k.match, k.dp(44)).apply { topMargin = k.dp(10) },
            )
            body.addView(help)
        }

        body.addView(Noir.label(this, getString(R.string.setup_all)))
        body.addView(statusList(steps))
    }

    private fun renderEnd(steps: List<Setup.Step>, all: Boolean) {
        val box = k.col().apply { gravity = Gravity.CENTER_HORIZONTAL }
        box.addView(k.chip(if (all) R.drawable.i_check else R.drawable.i_shield, if (all) P.GREEN else P.AMBER, 72))
        box.addView(
            k.text(getString(if (all) R.string.setup_done_title else R.string.setup_partial_title), 24f, P.TEXT, true).apply {
                typeface = Noir.display()
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(k.wrap, k.wrap).apply { topMargin = k.dp(16) },
        )
        box.addView(
            k.text(getString(if (all) R.string.setup_done_sub else R.string.setup_partial_sub), 14f, P.TEXT2).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(k.wrap, k.wrap).apply { topMargin = k.dp(6) },
        )
        body.addView(box, LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(if (manual) 24 else 120) })
        body.addView(statusList(steps), LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(24) })
        if (manual) {
            body.addView(
                k.pill(getString(R.string.done), 0, true) { leave() },
                LinearLayout.LayoutParams(k.match, k.dp(54)).apply { topMargin = k.dp(18) },
            )
        } else {
            Noir.tick(box)
            ui.postDelayed({ if (!isFinishing) leave() }, if (all) 900L else 0L)
        }
    }

    private fun progress(steps: List<Setup.Step>, cur: Setup.Step?): View {
        val r = k.row()
        steps.forEachIndexed { i, s ->
            val c = when {
                Setup.granted(this, s) -> P.GREEN
                s == cur -> P.ACCENT
                else -> P.OUTLINE
            }
            val v = View(this).apply { background = k.round(c, 3f) }
            r.addView(v, LinearLayout.LayoutParams(0, k.dp(5), 1f).apply { if (i > 0) marginStart = k.dp(6) })
        }
        return r
    }

    private fun statusList(steps: List<Setup.Step>): View {
        val rows = steps.map { s ->
            val on = Setup.granted(this, s)
            val off = s in skipped || Setup.skippedRecently(prefs, s)
            val label = when {
                on -> getString(R.string.setup_status_on) to P.GREEN
                off -> getString(R.string.setup_status_skip) to P.TEXT2
                else -> getString(R.string.setup_status_off) to P.AMBER
            }
            val sub = if (s == Setup.Step.BOT) getString(R.string.setup_optional) else null
            Noir.row(
                this,
                s.icon,
                s.tone,
                getString(Setup.titleRes(s)),
                sub,
                k.text(label.first, 13f, label.second, true),
            ) { if (!on) { skipped.remove(s); tried = null; go(s) } }
        }
        return Noir.group(this, rows)
    }
}
