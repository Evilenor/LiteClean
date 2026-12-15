// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * App cache, the way a good cleaner does it: LiteClean scans every app by itself, lists what it found, and
 * you decide what goes. Every app starts ticked; untick the ones whose cache you want to keep (a browser,
 * a messenger) and LiteClean remembers that for every later clean, the daily job and the tile included.
 */
class AppsActivity : Activity() {
    private lateinit var k: Kit
    private lateinit var prefs: Prefs
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var labelTxt: TextView
    private lateinit var totalTxt: TextView
    private lateinit var subTxt: TextView
    private lateinit var cleanBtn: PillButton
    private lateinit var accessCard: View
    private lateinit var resultCard: LinearLayout
    private lateinit var resultTxt: TextView
    private lateinit var resultSub: TextView
    private lateinit var hintTxt: TextView
    private lateinit var selBar: View
    private lateinit var browserChip: TextView
    private lateinit var listBox: LinearLayout
    private lateinit var sortCache: TextView
    private lateinit var sortTotal: TextView

    private var rows: List<AppRow> = emptyList()
    private var browsers: Set<String> = emptySet()
    private var skip = HashSet<String>()
    private var estimate = 0L
    private var byCache = true

    private val boxes = HashMap<String, TextView>()
    private val rowViews = HashMap<String, View>()

    /** Cache of each app in the run before cleaning, so the real drop can be reported afterwards. */
    private var before: Map<String, Long> = emptyMap()
    private var wantBot = false
    private var pendingBot = false

    @Volatile
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        k = Kit(this)
        prefs = Prefs(this)
        Ui.edgeToEdge(this)
        setContentView(build())
    }

    override fun onResume() {
        super.onResume()
        if (wantBot) {
            // Back from Accessibility settings: if Auto-clean was switched on, carry on with the clean.
            wantBot = false
            if (CacheBot.enabled(this)) pendingBot = true
        }
        load()
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ------------------------------------------------------------------ Layout

    private fun build(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(P.BG)
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
        }
        val col = k.col().apply { setPaddingRelative(k.dp(16), k.dp(16), k.dp(16), k.dp(28)) }
        scroll.addView(col, ViewGroup.LayoutParams(k.match, k.wrap))
        col.addView(k.topBar(getString(R.string.apps_title)) { finish() })

        val sum = k.card()
        labelTxt = k.text(getString(R.string.apps_selected_label), 13f, P.TEXT2)
        sum.addView(labelTxt)
        totalTxt = k.text("—", 34f, P.ACCENT, true).apply { typeface = Noir.numberFace() }
        sum.addView(totalTxt)
        subTxt = k.text("", 13f, P.TEXT2)
        sum.addView(subTxt)
        cleanBtn = k.pill(getString(R.string.apps_clean), R.drawable.i_sparkle, true) { onClean() }
        sum.addView(cleanBtn, LinearLayout.LayoutParams(k.match, k.dp(52)).apply { topMargin = k.dp(14) })
        col.addView(sum)

        val rc = k.card()
        rc.background = k.round(P.a(P.GREEN, 0x22), 20f, 1, P.a(P.GREEN, 0x55))
        rc.visibility = View.GONE
        resultTxt = k.text("", 16f, P.GREEN, true)
        resultSub = k.text("", 13f, P.TEXT2).apply { setPadding(0, k.dp(2), 0, 0) }
        rc.addView(resultTxt)
        rc.addView(resultSub)
        resultCard = rc
        col.addView(rc)

        val ac = k.card()
        ac.background = k.round(P.a(P.AMBER, 0x22), 20f, 1, P.a(P.AMBER, 0x55))
        ac.visibility = View.GONE
        ac.addView(k.text(getString(R.string.apps_access_title), 15f, P.AMBER, true))
        ac.addView(k.text(getString(R.string.apps_access_msg), 13f, P.TEXT2).apply { setPadding(0, k.dp(4), 0, k.dp(10)) })
        ac.addView(k.pill(getString(R.string.allow), 0, true) { openUsageAccess() }, LinearLayout.LayoutParams(k.match, k.dp(48)))
        accessCard = ac
        col.addView(ac)

        hintTxt = k.text(getString(R.string.apps_hint), 12f, P.TEXT2).apply { setPadding(k.dp(4), k.dp(14), k.dp(4), 0) }
        col.addView(hintTxt)

        val sel = k.row().apply { setPadding(0, k.dp(12), 0, k.dp(2)) }
        sel.addView(chip(getString(R.string.apps_all)) { selectAll() })
        sel.addView(chip(getString(R.string.apps_none_btn)) { selectNone() }, LinearLayout.LayoutParams(k.wrap, k.wrap).apply { marginStart = k.dp(8) })
        browserChip = chip(getString(R.string.apps_skip_browsers)) { skipBrowsers() }
        sel.addView(browserChip, LinearLayout.LayoutParams(k.wrap, k.wrap).apply { marginStart = k.dp(8) })
        selBar = sel
        col.addView(sel)

        val sort = k.row().apply { setPadding(0, k.dp(8), 0, k.dp(4)) }
        sortCache = chip(getString(R.string.apps_sort_cache)) { setSort(true) }
        sortTotal = chip(getString(R.string.apps_sort_total)) { setSort(false) }
        sort.addView(sortCache)
        sort.addView(sortTotal, LinearLayout.LayoutParams(k.wrap, k.wrap).apply { marginStart = k.dp(8) })
        col.addView(sort)
        paintSort()

        listBox = k.col()
        col.addView(listBox, LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(4) })
        Ui.padForBars(scroll)
        return scroll
    }

    private fun chip(label: String, onClick: () -> Unit): TextView = k.text(label, 13f, P.TEXT2, true).apply {
        setPadding(k.dp(14), k.dp(8), k.dp(14), k.dp(8))
        background = k.round(P.SURFACE, 14f, 1, P.a(P.WHITE, 0x10))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun paintSort() {
        for ((v, on) in listOf(sortCache to byCache, sortTotal to !byCache)) {
            v.background = k.round(if (on) P.a(P.ACCENT, 0x30) else P.SURFACE, 14f, 1, if (on) P.ACCENT else P.a(P.WHITE, 0x10))
            v.setTextColor(if (on) P.ACCENT else P.TEXT2)
        }
    }

    private fun setSort(cache: Boolean) {
        byCache = cache
        paintSort()
        render()
    }

    // ------------------------------------------------------------------ Selection

    /** Apps with a cache worth showing. Empty without usage access. */
    private fun listed(): List<AppRow> = rows.filter { it.cache >= Apps.MIN_CACHE }

    /** Protected apps (Settings) are never cleaned and cannot be ticked here. */
    private fun locked(r: AppRow): Boolean = r.pkg in prefs.keep

    private fun ticked(r: AppRow): Boolean = r.pkg !in skip && !locked(r)

    private fun saveSkip() {
        prefs.cacheSkip = skip
    }

    private fun selectAll() {
        skip.clear()
        saveSkip()
        repaintAll()
    }

    private fun selectNone() {
        for (r in listed()) skip.add(r.pkg)
        saveSkip()
        repaintAll()
    }

    private fun skipBrowsers() {
        for (r in listed()) if (r.pkg in browsers) skip.add(r.pkg)
        saveSkip()
        repaintAll()
    }

    private fun toggle(r: AppRow) {
        if (locked(r)) {
            Ui.toast(this, getString(R.string.apps_protected_toast))
            return
        }
        if (!skip.remove(r.pkg)) skip.add(r.pkg)
        saveSkip()
        paintRow(r)
        updateSummary()
    }

    private fun repaintAll() {
        for (r in listed()) paintRow(r)
        updateSummary()
    }

    private fun paintRow(r: AppRow) {
        val on = ticked(r)
        boxes[r.pkg]?.let { paintBox(it, on, locked(r)) }
        rowViews[r.pkg]?.alpha = if (on) 1f else 0.55f
    }

    private fun paintBox(b: TextView, on: Boolean, locked: Boolean) {
        if (on) {
            b.background = k.round(P.ACCENT, 7f)
            b.text = "\u2713"
            b.setTextColor(P.DARK)
        } else {
            b.background = k.round(0, 7f, 2, if (locked) P.a(P.AMBER, 0x99) else P.OUTLINE)
            b.text = ""
        }
    }

    private fun updateSummary() {
        val access = Apps.hasUsageAccess(this)
        if (!access) {
            labelTxt.text = getString(R.string.apps_total_label)
            totalTxt.text = if (estimate > 0L) Fmt.size(estimate) else "—"
            subTxt.text = getString(R.string.apps_sub_est)
            cleanBtn.label.text = getString(R.string.apps_clean)
            cleanBtn.alpha = 1f
            return
        }
        val all = listed()
        val sel = all.filter { ticked(it) }
        val bytes = sel.sumOf { it.cache }
        labelTxt.text = getString(R.string.apps_selected_label)
        totalTxt.text = Fmt.size(bytes)
        subTxt.text = getString(R.string.apps_sel_fmt, sel.size, all.size)
        cleanBtn.label.text = getString(R.string.apps_clean_sel_fmt, Fmt.size(bytes))
        cleanBtn.alpha = if (sel.isEmpty()) 0.4f else 1f
        browserChip.visibility = if (all.any { it.pkg in browsers && ticked(it) }) View.VISIBLE else View.GONE
    }

    // ------------------------------------------------------------------ Loading and drawing

    private fun load() {
        if (busy) return
        busy = true
        listBox.removeAllViews()
        boxes.clear()
        rowViews.clear()
        listBox.addView(k.text(getString(R.string.loading), 14f, P.TEXT2).apply {
            gravity = Gravity.CENTER
            setPadding(0, k.dp(40), 0, 0)
        }, LinearLayout.LayoutParams(k.match, k.wrap))
        Thread {
            val list = try {
                Apps.load(applicationContext)
            } catch (_: Throwable) {
                emptyList()
            }
            val br = Apps.browsers(applicationContext)
            val est = SysCache.estimate(applicationContext)
            ui.post {
                busy = false
                if (isFinishing) return@post
                rows = list
                browsers = br
                estimate = est
                skip = HashSet(prefs.cacheSkip)
                // Forget unticked apps that are no longer installed.
                if (skip.retainAll(list.mapTo(HashSet()) { it.pkg })) saveSkip()
                render()
                if (pendingBot) {
                    pendingBot = false
                    runBot()
                }
            }
        }.start()
    }

    private fun render() {
        val access = Apps.hasUsageAccess(this)
        accessCard.visibility = if (Apps.statsSupported() && !access) View.VISIBLE else View.GONE
        hintTxt.visibility = if (access) View.VISIBLE else View.GONE
        selBar.visibility = if (access) View.VISIBLE else View.GONE
        cleanBtn.visibility = if (access || SysCache.supported()) View.VISIBLE else View.GONE
        reportResult()
        updateSummary()

        boxes.clear()
        rowViews.clear()
        listBox.removeAllViews()
        val shown = if (access) listed() else rows.sortedBy { it.label.lowercase() }
        val sorted = if (!access) shown else if (byCache) shown.sortedByDescending { it.cache } else shown.sortedByDescending { it.total }
        if (sorted.isEmpty()) {
            listBox.addView(k.text(getString(R.string.apps_none), 14f, P.TEXT2).apply {
                gravity = Gravity.CENTER
                setPadding(0, k.dp(32), 0, 0)
            }, LinearLayout.LayoutParams(k.match, k.wrap))
            return
        }
        val box = k.card()
        val max = if (access) sorted.maxOf { if (byCache) it.cache else it.total }.coerceAtLeast(1L) else 1L
        for (r in sorted) {
            val v = appRow(r, access, max)
            box.addView(v)
            if (access) paintRow(r)
        }
        listBox.addView(box)
    }

    private fun tag(text: String, color: Int): TextView = k.text(text, 10f, color, true).apply {
        setPadding(k.dp(6), k.dp(1), k.dp(6), k.dp(1))
        background = k.round(P.a(color, 0x26), 8f)
    }

    private fun appRow(r: AppRow, access: Boolean, max: Long): View {
        val row = k.row().apply {
            setPadding(0, k.dp(9), 0, k.dp(9))
            isClickable = true
        }
        if (access) {
            val b = TextView(this).apply {
                gravity = Gravity.CENTER
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                includeFontPadding = false
            }
            boxes[r.pkg] = b
            row.addView(b, LinearLayout.LayoutParams(k.dp(22), k.dp(22)).apply { marginEnd = k.dp(12) })
            row.setOnClickListener { toggle(r) }
            row.setOnLongClickListener {
                openApp(r.pkg)
                true
            }
            rowViews[r.pkg] = row
        } else {
            row.setOnClickListener { openApp(r.pkg) }
        }
        row.addView(ImageView(this).apply { setImageDrawable(r.icon) }, LinearLayout.LayoutParams(k.dp(40), k.dp(40)))
        val mid = k.col().apply { layoutParams = LinearLayout.LayoutParams(0, k.wrap, 1f).apply { marginStart = k.dp(12); marginEnd = k.dp(10) } }
        mid.addView(k.text(r.label, 15f, P.TEXT).apply {
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        })
        if (access) {
            val v = if (byCache) r.cache else r.total
            val f = (v.toFloat() / max).coerceIn(0.03f, 1f)
            val bar = k.row()
            bar.addView(View(this).apply { background = k.round(if (byCache) P.ACCENT else P.VIOLET, 3f) }, LinearLayout.LayoutParams(0, k.dp(4), f))
            bar.addView(View(this), LinearLayout.LayoutParams(0, k.dp(4), 1f - f + 0.0001f))
            mid.addView(bar, LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(6) })
            val sub = k.row().apply { setPadding(0, k.dp(4), 0, 0) }
            if (r.pkg in browsers) sub.addView(tag(getString(R.string.apps_tag_browser), P.BLUE), LinearLayout.LayoutParams(k.wrap, k.wrap).apply { marginEnd = k.dp(6) })
            if (locked(r)) sub.addView(tag(getString(R.string.apps_tag_protected), P.AMBER), LinearLayout.LayoutParams(k.wrap, k.wrap).apply { marginEnd = k.dp(6) })
            sub.addView(k.text(getString(R.string.apps_row_sub, Fmt.size(r.total)), 11f, P.TEXT2))
            mid.addView(sub)
        }
        row.addView(mid)
        row.addView(k.text(if (access) Fmt.size(r.cache) else "—", 14f, if (access) P.ACCENT else P.TEXT2, true))
        return row
    }

    // ------------------------------------------------------------------ Cleaning

    /** Ticked apps worth a visit by Auto-clean (each one takes a few seconds, so tiny caches are left). */
    private fun todoNow(): List<AppRow> = listed().filter { ticked(it) && it.cache >= CacheBot.MIN_APP }

    private fun onClean() {
        if (busy) return
        if (!Apps.hasUsageAccess(this)) {
            systemClean()
            return
        }
        val todo = todoNow()
        if (todo.isEmpty()) {
            Ui.toast(this, getString(R.string.apps_nothing_sel))
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.apps_confirm_title)
            .setMessage(getString(R.string.apps_confirm_msg, Fmt.size(todo.sumOf { it.cache }), todo.size))
            .setPositiveButton(R.string.apps_confirm_go) { _, _ -> go(todo.sumOf { it.cache }) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun go(bytes: Long) {
        resultCard.visibility = View.GONE
        if (CacheBot.ready(this)) {
            runBot()
            return
        }
        // Android's own cleaner clears every app, so it is only offered when nothing is unticked.
        val everything = listed().all { ticked(it) }
        CacheBot.offer(
            this,
            bytes,
            everything,
            onBot = {
                wantBot = true
                CacheBot.openSettings(this)
            },
            onSystem = { systemClean() },
            onSkip = {},
        )
    }

    /** Clears the ticked apps through Auto-clean. */
    private fun runBot() {
        if (busy) return
        busy = true
        Thread {
            // Right after the user switches the service on, it can take a moment to attach.
            var waited = 0
            while (!CacheBot.ready(applicationContext) && waited < 3000) {
                Thread.sleep(200)
                waited += 200
            }
            ui.post {
                busy = false
                if (isFinishing) return@post
                val todo = todoNow()
                if (todo.isEmpty()) {
                    Ui.toast(this, getString(R.string.apps_nothing_sel))
                    return@post
                }
                before = todo.associate { it.pkg to it.cache }
                if (!CacheBot.start(todo.map { it.pkg }, AppsActivity::class.java)) {
                    before = emptyMap()
                    if (listed().all { ticked(it) }) systemClean() else Ui.toast(this, getString(R.string.ac_unsupported))
                }
            }
        }.start()
    }

    /** Android's own cleaner: no extra permission, but it cannot skip apps. */
    private fun systemClean() {
        if (busy) return
        busy = true
        cleanBtn.alpha = 0.5f
        val snapshot = listed().associate { it.pkg to it.cache }
        Thread {
            val freed = try {
                SysCache.trim(applicationContext)
            } catch (_: Throwable) {
                0L
            }
            // The system only gives up cache above each app's quota; if a lot is left, Android's own cleaner finishes the job.
            val left = Apps.caches(applicationContext).sumOf { it.bytes }
            ui.post {
                busy = false
                cleanBtn.alpha = 1f
                if (left >= CacheClear.WORTH) {
                    CacheClear.explain(
                        this,
                        left,
                        onGo = {
                            before = snapshot
                            if (!CacheClear.open(this)) {
                                before = emptyMap()
                                load()
                            }
                        },
                        onSkip = { load() },
                    )
                } else {
                    Ui.toast(this, getString(R.string.freed_fmt, Fmt.size(freed)))
                    load()
                }
            }
        }.start()
    }

    /** After a run: compares the fresh numbers with the ones from before and says what really went. */
    private fun reportResult() {
        if (before.isEmpty()) return
        val was = before
        before = emptyMap()
        if (!Apps.hasUsageAccess(this)) return
        val now = rows.associate { it.pkg to it.cache }
        var gone = 0L
        var apps = 0
        for ((pkg, v) in was) {
            val d = (v - (now[pkg] ?: 0L).coerceAtLeast(0L)).coerceAtLeast(0L)
            if (d > 0L) {
                gone += d
                apps++
            }
        }
        val bot = CacheBot.take()
        when {
            bot != null && bot.why == CacheBot.Why.UNSUPPORTED -> Ui.toast(this, getString(R.string.ac_unsupported))
            gone > 0L -> {
                prefs.saveLast(gone)
                resultTxt.text = getString(R.string.sys_cleared_fmt, Fmt.size(gone))
                resultSub.text = getString(R.string.ac_done_hint, apps)
                resultCard.visibility = View.VISIBLE
            }
            bot != null && bot.why == CacheBot.Why.STOPPED -> Ui.toast(this, getString(R.string.ac_stopped))
            bot != null -> Ui.toast(this, getString(R.string.ac_none))
            else -> Ui.toast(this, getString(R.string.sys_cleared_none))
        }
    }

    private fun openApp(pkg: String) {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
        } catch (_: Exception) {
        }
    }

    private fun openUsageAccess() {
        try {
            val i = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            if (Build.VERSION.SDK_INT >= 29) i.data = Uri.parse("package:$packageName")
            startActivity(i)
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            } catch (_: Exception) {
            }
        }
    }
}
