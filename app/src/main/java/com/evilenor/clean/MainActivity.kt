// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** One screen: the ring, one big Clean button, storage and RAM, the tools, and what will be cleaned. */
class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var k: Kit
    private val ui = Handler(Looper.getMainLooper())

    private class Stat(val view: View, val pct: TextView, val bar: BarView, val sub: TextView)

    private lateinit var hero: HeroView
    private lateinit var cleanBtn: PillButton
    private lateinit var storage: Stat
    private lateinit var ram: Stat
    private lateinit var ramSub: TextView
    private lateinit var appsSub: TextView
    private lateinit var lastTxt: TextView
    private lateinit var accessCard: View

    private val toggles = HashMap<Kind, ToggleView>()
    private val sizeTxt = HashMap<Kind, TextView>()
    private val rows = HashMap<Kind, View>()

    private var report: Report? = null
    private var hadAccess = false

    @Volatile
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        k = Kit(this)
        Ui.edgeToEdge(this)
        setContentView(build())
        AutoCleanService.apply(this, prefs.auto)
    }

    override fun onResume() {
        super.onResume()
        if (busy) return
        if (report == null || Fs.hasFileAccess(this) != hadAccess) refresh() else stats()
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ---------------------------------------------------------------- Per-kind look

    private fun titleOf(kind: Kind): Int = when (kind) {
        Kind.SYSCACHE -> R.string.cat_syscache
        Kind.CACHEDIR -> R.string.cat_cachedir
        Kind.TEMP -> R.string.cat_temp
        Kind.LOG -> R.string.cat_log
        Kind.EMPTY -> R.string.cat_empty
        Kind.LEFTOVER -> R.string.cat_leftover
        Kind.TRASH -> R.string.cat_trash
        Kind.APK -> R.string.cat_apk
    }

    private fun hintOf(kind: Kind): Int = when (kind) {
        Kind.SYSCACHE -> R.string.cat_syscache_hint
        Kind.CACHEDIR -> R.string.cat_cachedir_hint
        Kind.TEMP -> R.string.cat_temp_hint
        Kind.LOG -> R.string.cat_log_hint
        Kind.EMPTY -> R.string.cat_empty_hint
        Kind.LEFTOVER -> R.string.cat_leftover_hint
        Kind.TRASH -> R.string.cat_trash_hint
        Kind.APK -> R.string.cat_apk_hint
    }

    private fun iconOf(kind: Kind): Int = when (kind) {
        Kind.SYSCACHE -> R.drawable.i_apps
        Kind.CACHEDIR -> R.drawable.i_image
        Kind.TEMP -> R.drawable.i_hourglass
        Kind.LOG -> R.drawable.i_log
        Kind.EMPTY -> R.drawable.i_folder
        Kind.LEFTOVER -> R.drawable.i_sweep
        Kind.TRASH -> R.drawable.i_trash
        Kind.APK -> R.drawable.i_android
    }

    private fun colorOf(kind: Kind): Int = when (kind) {
        Kind.SYSCACHE -> P.ACCENT
        Kind.CACHEDIR -> P.VIOLET
        Kind.TEMP -> P.AMBER
        Kind.LOG -> P.BLUE
        Kind.EMPTY -> P.GREEN
        Kind.LEFTOVER -> P.PINK
        Kind.TRASH -> P.DANGER
        Kind.APK -> P.ORANGE
    }

    private fun levelColor(f: Float): Int = levelColors(f).let { it[it.size / 2] }

    // ---------------------------------------------------------------- UI

    private fun statCard(icon: Int, color: Int, title: String): Stat {
        val c = k.col().apply {
            background = k.round(P.SURFACE, 20f, 1, P.a(P.WHITE, 0x10))
            setPaddingRelative(k.dp(14), k.dp(14), k.dp(14), k.dp(14))
        }
        val head = k.row()
        head.addView(k.chip(icon, color, 32))
        head.addView(k.text(title, 14f, P.TEXT2, true).apply { setPaddingRelative(k.dp(10), 0, 0, 0) })
        c.addView(head)
        val pct = k.text("0%", 26f, P.TEXT, true).apply { setPadding(0, k.dp(10), 0, k.dp(8)) }
        c.addView(pct)
        val bar = BarView(this)
        c.addView(bar, LinearLayout.LayoutParams(k.match, k.dp(6)))
        val sub = k.text("", 12f, P.TEXT2).apply { setPadding(0, k.dp(8), 0, 0) }
        c.addView(sub)
        return Stat(c, pct, bar, sub)
    }

    private fun tile(icon: Int, color: Int, title: String, onClick: () -> Unit): Pair<View, TextView> {
        val t = k.col().apply {
            background = k.round(P.SURFACE, 20f, 1, P.a(P.WHITE, 0x10))
            setPaddingRelative(k.dp(14), k.dp(14), k.dp(14), k.dp(14))
            isClickable = true
            setOnClickListener { onClick() }
            Kit.press(this)
        }
        t.addView(k.chip(icon, color, 40))
        t.addView(k.text(title, 15f, P.TEXT, true).apply { setPadding(0, k.dp(10), 0, 0) })
        val sub = k.text("", 12f, P.TEXT2)
        t.addView(sub)
        return t to sub
    }

    private fun pair(a: View, b: View, top: Int): LinearLayout {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        r.addView(a, LinearLayout.LayoutParams(0, k.wrap, 1f))
        r.addView(b, LinearLayout.LayoutParams(0, k.wrap, 1f).apply { marginStart = k.dp(12) })
        r.layoutParams = LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(top) }
        return r
    }

    private fun catRow(kind: Kind): View {
        val row = k.row().apply { setPadding(0, k.dp(8), 0, k.dp(8)) }
        row.addView(k.chip(iconOf(kind), colorOf(kind), 40))
        val texts = k.col().apply { layoutParams = LinearLayout.LayoutParams(0, k.wrap, 1f).apply { marginStart = k.dp(12); marginEnd = k.dp(8) } }
        texts.addView(k.text(getString(titleOf(kind)), 15f, P.TEXT))
        texts.addView(k.text(getString(hintOf(kind)), 12f, P.TEXT2))
        val size = k.text("—", 14f, P.TEXT2, true).apply { setPaddingRelative(0, 0, k.dp(12), 0) }
        val tg = ToggleView(this).apply {
            set(prefs.kindOn(kind))
            onChange = { on ->
                prefs.setKind(kind, on)
                updateHero()
            }
        }
        row.addView(texts)
        row.addView(size)
        row.addView(tg)
        row.isClickable = true
        row.setOnClickListener { if (tg.isEnabled) tg.performClick() }
        toggles[kind] = tg
        sizeTxt[kind] = size
        rows[kind] = row
        return row
    }

    private fun build(): View {
        val frame = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF0F1D31.toInt(), P.BG, P.BG))
        }
        val scroll = ScrollView(this).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
        }
        val col = k.col().apply { setPaddingRelative(k.dp(16), k.dp(14), k.dp(16), k.dp(28)) }
        scroll.addView(col, ViewGroup.LayoutParams(k.match, k.wrap))
        frame.addView(scroll, FrameLayout.LayoutParams(k.match, k.match))

        // Header
        val head = k.row()
        head.addView(k.chip(R.drawable.i_sparkle, P.ACCENT, 42))
        val ht = k.col().apply { layoutParams = LinearLayout.LayoutParams(0, k.wrap, 1f).apply { marginStart = k.dp(12) } }
        ht.addView(k.text(getString(R.string.app_name), 22f, P.TEXT, true))
        ht.addView(k.text(getString(R.string.tagline), 12f, P.TEXT2))
        head.addView(ht)
        head.addView(k.icon(R.drawable.i_shield, P.GREEN, 22))
        col.addView(head)

        hero = HeroView(this)
        col.addView(hero, LinearLayout.LayoutParams(k.match, k.dp(270)).apply { topMargin = k.dp(6) })

        cleanBtn = k.pill(getString(R.string.clean_now), R.drawable.i_sparkle, true) { onClean() }
        col.addView(cleanBtn, LinearLayout.LayoutParams(k.match, k.dp(58)))

        // File access request (only shown while access is missing).
        val ac = k.card()
        ac.background = k.round(P.a(P.AMBER, 0x22), 20f, 1, P.a(P.AMBER, 0x55))
        ac.visibility = View.GONE
        ac.addView(k.text(getString(R.string.access_title), 15f, P.AMBER, true))
        ac.addView(k.text(getString(R.string.access_msg), 13f, P.TEXT2).apply { setPadding(0, k.dp(4), 0, k.dp(10)) })
        ac.addView(k.pill(getString(R.string.allow), 0, true) { Fs.requestAccess(this) }, LinearLayout.LayoutParams(k.match, k.dp(48)))
        accessCard = ac
        col.addView(ac)

        // Storage and RAM
        storage = statCard(R.drawable.i_folder, P.ACCENT, getString(R.string.storage_title))
        ram = statCard(R.drawable.i_chip, P.VIOLET, getString(R.string.ram_title))
        col.addView(pair(storage.view, ram.view, 16))

        // Tools
        col.addView(k.text(getString(R.string.tools_title), 13f, P.TEXT2, true).apply { setPadding(k.dp(4), k.dp(22), 0, k.dp(2)) })
        val (apps, appsS) = tile(R.drawable.i_apps, P.ACCENT, getString(R.string.tool_apps)) { startActivity(Intent(this, AppsActivity::class.java)) }
        val (boost, boostS) = tile(R.drawable.i_bolt, P.AMBER, getString(R.string.free_ram)) { onRam() }
        val (bigF, bigS) = tile(R.drawable.i_movie, P.VIOLET, getString(R.string.tool_big)) { openFiles(0) }
        val (dupF, dupS) = tile(R.drawable.i_copy, P.PINK, getString(R.string.tool_dups)) { openFiles(1) }
        appsSub = appsS
        ramSub = boostS
        bigS.text = getString(R.string.tool_big_sub)
        dupS.text = getString(R.string.tool_dups_sub)
        col.addView(pair(apps, boost, 8))
        col.addView(pair(bigF, dupF, 12))

        // What to clean
        val cc = k.card()
        cc.addView(k.text(getString(R.string.cat_title), 15f, P.TEXT, true).apply { setPadding(0, 0, 0, k.dp(4)) })
        for (kind in Kind.entries) cc.addView(catRow(kind))
        col.addView(cc, (cc.layoutParams as LinearLayout.LayoutParams).apply { topMargin = k.dp(20) })

        // Auto-clean and keep list
        val auto = k.card()
        val line = k.row()
        line.addView(k.chip(R.drawable.i_refresh, P.GREEN, 40))
        val texts = k.col().apply { layoutParams = LinearLayout.LayoutParams(0, k.wrap, 1f).apply { marginStart = k.dp(12); marginEnd = k.dp(8) } }
        texts.addView(k.text(getString(R.string.auto_title), 15f, P.TEXT, true))
        texts.addView(k.text(getString(R.string.auto_sub), 12f, P.TEXT2))
        line.addView(texts)
        line.addView(ToggleView(this).apply {
            set(prefs.auto)
            onChange = { on ->
                prefs.auto = on
                AutoCleanService.apply(this@MainActivity, on)
            }
        })
        auto.addView(line)
        val keep = k.row().apply {
            setPadding(0, k.dp(14), 0, 0)
            isClickable = true
            setOnClickListener { onKeep() }
        }
        keep.addView(k.chip(R.drawable.i_shield, P.BLUE, 40))
        val kt = k.col().apply { layoutParams = LinearLayout.LayoutParams(0, k.wrap, 1f).apply { marginStart = k.dp(12) } }
        kt.addView(k.text(getString(R.string.keep_list), 15f, P.TEXT, true))
        kt.addView(k.text(getString(R.string.keep_sub), 12f, P.TEXT2))
        keep.addView(kt)
        keep.addView(k.icon(R.drawable.i_chevron, P.TEXT2, 22).apply {
            scaleX = if (resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) -1f else 1f
        })
        auto.addView(keep)
        col.addView(auto)

        lastTxt = k.text("", 12f, P.TEXT2).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, k.dp(18), 0, 0)
        }
        col.addView(lastTxt, LinearLayout.LayoutParams(k.match, k.wrap))

        Ui.padForBars(frame)
        return frame
    }

    private fun openFiles(tab: Int) {
        startActivity(Intent(this, FilesActivity::class.java).putExtra("tab", tab))
    }

    // ---------------------------------------------------------------- State

    private fun usedFraction(): Float {
        val total = Fs.totalBytes()
        return if (total > 0) ((total - Fs.freeBytes()).toFloat() / total).coerceIn(0f, 1f) else 0f
    }

    private fun stats() {
        val total = Fs.totalBytes()
        val free = Fs.freeBytes()
        val used = (total - free).coerceAtLeast(0L)
        val f = if (total > 0) used.toFloat() / total else 0f
        storage.bar.set(f)
        storage.pct.text = "${(f * 100f).toInt()}%"
        storage.pct.setTextColor(levelColor(f))
        storage.sub.text = getString(R.string.storage_fmt, Fmt.size(used), Fmt.size(total), Fmt.size(free))

        val mem = Ram.info(this)
        val ramUsed = (mem.total - mem.avail).coerceAtLeast(0L)
        val rf = if (mem.total > 0) ramUsed.toFloat() / mem.total else 0f
        ram.bar.set(rf)
        ram.pct.text = "${(rf * 100f).toInt()}%"
        ram.pct.setTextColor(levelColor(rf))
        ram.sub.text = getString(R.string.ram_fmt, Fmt.size(ramUsed), Fmt.size(mem.total), Fmt.size(mem.avail))
        ramSub.text = getString(R.string.ram_free_fmt, Fmt.size(mem.avail))
        appsSub.text = try {
            getString(R.string.apps_count_fmt, packageManager.getInstalledApplications(0).size)
        } catch (_: Exception) {
            ""
        }

        lastTxt.text = if (prefs.lastTime == 0L) {
            getString(R.string.never)
        } else {
            getString(
                R.string.last_fmt,
                Fmt.size(prefs.lastBytes),
                DateUtils.getRelativeTimeSpanString(prefs.lastTime, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS),
            )
        }
    }

    private fun showReport(r: Report) {
        report = r
        hadAccess = r.fileAccess
        accessCard.visibility = if (r.fileAccess || Build.VERSION.SDK_INT < 23) View.GONE else View.VISIBLE
        for (kind in Kind.entries) {
            val n = r.counts[kind] ?: 0
            val b = r.bytes[kind] ?: 0L
            rows[kind]?.visibility = when {
                kind == Kind.SYSCACHE && !SysCache.supported() -> View.GONE
                kind == Kind.LEFTOVER && n == 0 -> View.GONE
                else -> View.VISIBLE
            }
            sizeTxt[kind]?.text = when {
                n == 0 -> "—"
                kind == Kind.EMPTY -> getString(R.string.n_folders, n)
                else -> Fmt.size(b)
            }
            toggles[kind]?.isEnabled = n > 0
            toggles[kind]?.alpha = if (n > 0) 1f else 0.4f
            toggles[kind]?.invalidate()
        }
        updateHero()
    }

    /** Total of everything that is switched on and present. */
    private fun selectedBytes(r: Report): Long {
        var sum = 0L
        for (kind in Kind.entries) {
            if (toggles[kind]?.checked == true && (r.counts[kind] ?: 0) > 0) sum += r.bytes[kind] ?: 0L
        }
        return sum
    }

    private fun updateHero() {
        val r = report ?: return
        val total = selectedBytes(r)
        val pct = (usedFraction() * 100f).toInt()
        hero.ready(total, getString(if (total > 0L) R.string.can_clean else R.string.nothing), getString(R.string.hero_hint_fmt, pct), usedFraction())
        cleanBtn.alpha = 1f
        val any = Kind.entries.any { toggles[it]?.checked == true && toggles[it]?.isEnabled == true }
        cleanBtn.label.text = when {
            total > 0L -> getString(R.string.clean_fmt, Fmt.size(total))
            any -> getString(R.string.clean_now)
            else -> getString(R.string.scan_again)
        }
    }

    private fun refresh() {
        stats()
        if (busy) return
        busy = true
        cleanBtn.alpha = 0.5f
        cleanBtn.label.text = getString(R.string.scanning)
        hero.scanning(0L, getString(R.string.scanning))
        Thread {
            val rep = try {
                Scanner.scan(applicationContext, { false }) { top, bytes ->
                    ui.post { if (busy) hero.scanning(bytes, if (top.isEmpty()) getString(R.string.scanning) else top) }
                }
            } catch (_: Throwable) {
                null
            }
            ui.post {
                busy = false
                if (rep != null) showReport(rep) else updateHero()
            }
        }.start()
    }

    // ---------------------------------------------------------------- Actions

    private fun onClean() {
        val r = report
        if (busy) return
        if (r == null) {
            refresh()
            return
        }
        val kinds = Kind.entries.filter { toggles[it]?.checked == true && toggles[it]?.isEnabled == true }.toSet()
        if (kinds.isEmpty()) {
            refresh()
            return
        }
        val risky = kinds.filter { !it.safe }
        if (risky.isEmpty()) {
            runClean(r, kinds)
            return
        }
        val n = risky.sumOf { r.counts[it] ?: 0 }
        val b = risky.sumOf { r.bytes[it] ?: 0L }
        AlertDialog.Builder(this)
            .setTitle(R.string.confirm_title)
            .setMessage(getString(R.string.confirm_msg, n, Fmt.size(b)))
            .setPositiveButton(R.string.confirm_yes) { _, _ -> runClean(r, kinds) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun runClean(r: Report, kinds: Set<Kind>) {
        busy = true
        cleanBtn.alpha = 0.5f
        cleanBtn.label.text = getString(R.string.cleaning)
        hero.scanning(0L, getString(R.string.cleaning))
        Thread {
            val res = try {
                Engine.clean(applicationContext, r, kinds)
            } catch (_: Throwable) {
                Outcome(0L, 0)
            }
            prefs.saveLast(res.freed)
            ui.post {
                busy = false
                report = null
                stats()
                hero.done(res.freed, getString(R.string.freed_label), getString(R.string.done_hint, res.removed))
                cleanBtn.label.text = getString(R.string.done)
                ui.postDelayed({ if (!busy) refresh() }, 2600)
            }
        }.start()
    }

    private fun onRam() {
        if (busy) return
        busy = true
        ramSub.text = getString(R.string.working)
        Thread {
            val freed = try {
                Ram.boost(applicationContext, prefs.keep)
            } catch (_: Throwable) {
                0L
            }
            ui.post {
                busy = false
                stats()
                Ui.toast(this, getString(R.string.ram_result, Fmt.size(freed)))
            }
        }.start()
    }

    private fun onKeep() {
        Thread {
            val apps = try {
                Ram.userApps(applicationContext)
            } catch (_: Throwable) {
                emptyList()
            }
            ui.post {
                val keep = HashSet(prefs.keep)
                val labels = Array<CharSequence>(apps.size) { apps[it].second }
                val checked = BooleanArray(apps.size) { apps[it].first in keep }
                AlertDialog.Builder(this)
                    .setTitle(R.string.keep_title)
                    .setMultiChoiceItems(labels, checked) { _, i, on ->
                        if (on) keep.add(apps[i].first) else keep.remove(apps[i].first)
                    }
                    .setPositiveButton(R.string.done) { _, _ -> prefs.keep = keep }
                    .show()
            }
        }.start()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) refresh()
    }
}
