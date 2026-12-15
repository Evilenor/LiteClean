// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Home, in the Noir look: a hero (one number, a split-flap status board, one button), then the findings of an
 * automatic scan as a list you can switch on and off, then the tools, then a floating dock.
 */
class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var k: Kit
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var sig: String
    private lateinit var updater: UpdateController
    private lateinit var updateBar: UpdateBar

    private class Tile(val view: NoirCard, val value: TextView, val sub: TextView)

    private lateinit var scroll: ScrollView
    private lateinit var hero: NoirHero
    private lateinit var storage: Tile
    private lateinit var storageBar: SegmentBar
    private lateinit var ram: Tile
    private lateinit var appsTile: Tile
    private lateinit var lastTxt: TextView
    private lateinit var accessCard: View
    private lateinit var usageCard: View
    private lateinit var findLabel: View
    private lateinit var findSummary: TextView

    private val toggles = HashMap<Kind, ToggleView>()
    private val sizeTxt = HashMap<Kind, TextView>()
    private val rows = HashMap<Kind, View>()

    private var report: Report? = null
    private var kCounts: Map<Kind, Int> = emptyMap()
    private var kBytes: Map<Kind, Long> = emptyMap()
    private var hadAccess = false

    @Volatile
    private var busy = false

    /** App cache before Android's own cleaner was opened, so the real drop can be reported. */
    private var cacheBefore = -1L

    /** Freed by the file part of the last clean; the system part is added when it is known. */
    private var sessionFreed = 0L

    /** True while the user is in Accessibility settings switching Auto-clean on; the clean resumes on return. */
    private var wantBot = false

    /** True while the set-up wizard is on screen; the scan waits until it is done so it can use what was just allowed. */
    private var setupOpen = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        k = Kit(this)
        Ui.edgeToEdge(this)
        sig = Theme.signature(this)
        updateBar = UpdateBar(this) { updater }
        updater = UpdateController(this) { updateBar.render(it) }
        setContentView(build())
        AutoCleanService.apply(this, prefs.auto)
        showSnapshot()
        // First thing on a fresh start: ask for whatever is still missing, one clear step at a time.
        if (savedInstanceState == null && Setup.due(this, prefs).isNotEmpty()) {
            setupOpen = true
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(this, SetupActivity::class.java), REQ_SETUP)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SETUP) setupOpen = false
    }

    private companion object {
        const val REQ_SETUP = 7
    }

    override fun onResume() {
        super.onResume()
        if (Theme.signature(this) != sig) {
            recreate()
            return
        }
        // Updates: show a known one at once and look for a newer one in the background (Settings can switch that off).
        updater.resume()
        if (setupOpen) return
        usageCard.visibility = if (Build.VERSION.SDK_INT >= 26 && !Apps.hasUsageAccess(this)) View.VISIBLE else View.GONE
        if (busy || CacheBot.running) return
        if (wantBot) {
            // Back from Accessibility settings: if Auto-clean was switched on, carry on with the clean.
            wantBot = false
            if (CacheBot.enabled(this)) {
                startBot()
                return
            }
        }
        if (ReviewStore.consumeDirty() || report == null || cacheBefore >= 0L || Fs.hasFileAccess(this) != hadAccess) refresh() else stats()
    }

    override fun onPause() {
        updater.pause()
        super.onPause()
    }

    override fun onDestroy() {
        updater.destroy()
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

    private fun toneOf(kind: Kind): Tone = when (kind) {
        Kind.SYSCACHE -> Tone.BLUE
        Kind.CACHEDIR -> Tone.VIOLET
        Kind.TEMP -> Tone.AMBER
        Kind.LOG -> Tone.CYAN
        Kind.EMPTY -> Tone.CYAN
        Kind.LEFTOVER -> Tone.ROSE
        Kind.TRASH -> Tone.CORAL
        Kind.APK -> Tone.AMBER
    }

    // ---------------------------------------------------------------- UI

    private fun tile(tone: Tone, icon: Int, title: String, hasValue: Boolean, trailing: View?, onClick: () -> Unit): Tile {
        val t = NoirCard(this)
        val head = k.row()
        head.addView(Noir.chip(this, icon, tone, 34), LinearLayout.LayoutParams(k.dp(34), k.dp(34)))
        head.addView(
            k.text(title, 13f, P.TEXT2, true).apply {
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
            },
            LinearLayout.LayoutParams(0, k.wrap, 1f).apply { marginStart = k.dp(10) },
        )
        if (trailing != null) head.addView(trailing)
        t.addView(head, LinearLayout.LayoutParams(k.match, k.wrap))
        t.addView(View(this), LinearLayout.LayoutParams(k.match, 0, 1f))
        val value = k.text("", 26f, P.TEXT, true).apply {
            typeface = Noir.numberFace()
            includeFontPadding = false
            isSingleLine = true
            visibility = if (hasValue) View.VISIBLE else View.GONE
        }
        t.addView(value)
        val sub = k.text("", 12f, P.TEXT2).apply {
            setPadding(0, k.dp(2), 0, 0)
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
        t.addView(sub)
        t.setOnClickListener {
            Noir.tick(t)
            onClick()
        }
        return Tile(t, value, sub)
    }

    private fun catRow(kind: Kind): View {
        val size = k.text("—", 14f, P.TEXT2, true).apply {
            typeface = Noir.numberFace()
            setPaddingRelative(0, 0, k.dp(12), 0)
        }
        val tg = ToggleView(this).apply {
            set(prefs.kindOn(kind))
            onChange = { on ->
                prefs.setKind(kind, on)
                updateHero()
            }
        }
        val trailing = k.row().apply {
            if (kind == Kind.SYSCACHE) {
                // Avast-style: look at what was found, then choose which apps keep their cache.
                addView(
                    k.text(getString(R.string.apps_review), 12f, P.ACCENT, true).apply {
                        setPadding(k.dp(10), k.dp(5), k.dp(10), k.dp(5))
                        background = k.round(P.a(P.ACCENT, 0x24), 12f)
                        isClickable = true
                        setOnClickListener { startActivity(Intent(this@MainActivity, AppsActivity::class.java)) }
                    },
                    LinearLayout.LayoutParams(k.wrap, k.wrap).apply { marginEnd = k.dp(10) },
                )
            } else {
                // Advanced cleaning: see every item of this category, untick what stays, ignore things for good.
                addView(
                    k.text(getString(R.string.apps_review), 12f, P.ACCENT, true).apply {
                        setPadding(k.dp(10), k.dp(5), k.dp(10), k.dp(5))
                        background = k.round(P.a(P.ACCENT, 0x24), 12f)
                        isClickable = true
                        setOnClickListener {
                            if (ReviewStore.report == null || busy) {
                                Ui.toast(this@MainActivity, getString(R.string.scanning))
                            } else {
                                startActivity(
                                    Intent(this@MainActivity, ReviewActivity::class.java)
                                        .putExtra(ReviewActivity.EXTRA_KIND, kind.name)
                                        .putExtra(ReviewActivity.EXTRA_TITLE, titleOf(kind)),
                                )
                            }
                        }
                    },
                    LinearLayout.LayoutParams(k.wrap, k.wrap).apply { marginEnd = k.dp(10) },
                )
            }
            addView(size)
            addView(tg)
        }
        val row = Noir.row(this, iconOf(kind), toneOf(kind), getString(titleOf(kind)), getString(hintOf(kind)), trailing) {
            if (tg.isEnabled) tg.performClick()
        }
        toggles[kind] = tg
        sizeTxt[kind] = size
        rows[kind] = row
        return row
    }

    /** A card that asks for one permission. Hidden until the permission is missing. */
    private fun askCard(title: Int, msg: Int, onAllow: () -> Unit): View {
        val c = NoirCard(this)
        c.isClickable = false
        c.background = Noir.card(this, P.mix(P.SURFACE, P.AMBER, 0.08f), P.a(P.AMBER, 0x55), Theme.card(this))
        c.visibility = View.GONE
        c.addView(k.text(getString(title), 15f, P.AMBER, true))
        c.addView(k.text(getString(msg), 13f, P.TEXT2).apply { setPadding(0, k.dp(4), 0, k.dp(12)) })
        c.addView(k.pill(getString(R.string.allow), 0, true) { onAllow() }, LinearLayout.LayoutParams(k.match, k.dp(48)))
        return c
    }

    private fun build(): View {
        val frame = FrameLayout(this)
        scroll = ScrollView(this).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            clipToPadding = false
        }
        val col = k.col().apply { setPaddingRelative(k.dp(16), k.dp(14), k.dp(16), k.dp(112)) }
        scroll.addView(col, ViewGroup.LayoutParams(k.match, k.wrap))
        frame.addView(scroll, FrameLayout.LayoutParams(k.match, k.match))

        // Header: accent dot and wordmark, a "safe" chip.
        val head = k.row()
        head.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(P.ACCENT)
            }
        }, LinearLayout.LayoutParams(k.dp(10), k.dp(10)).apply { marginEnd = k.dp(10) })
        head.addView(
            k.text(getString(R.string.app_name), 22f, P.TEXT, true).apply {
                typeface = Noir.display()
                letterSpacing = -0.03f
            },
            LinearLayout.LayoutParams(0, k.wrap, 1f),
        )
        val safe = k.row().apply {
            background = Noir.card(this@MainActivity, P.a(P.GREEN, 0x14), P.a(P.GREEN, 0x40), k.dp(16).toFloat())
            setPadding(k.dp(10), k.dp(5), k.dp(12), k.dp(5))
            addView(View(this@MainActivity).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(P.GREEN)
                }
            }, LinearLayout.LayoutParams(k.dp(6), k.dp(6)).apply { marginEnd = k.dp(6) })
            addView(k.text(getString(R.string.hdr_safe), 12f, P.GREEN, true))
        }
        head.addView(safe)
        col.addView(head)

        // A newer LiteClean on GitHub: hidden until one is found, then Update / progress / Install.
        col.addView(updateBar.view, LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(14) })

        // Hero
        hero = NoirHero(this)
        hero.onButton = { onClean() }
        hero.onReview = { scroll.smoothScrollTo(0, findLabel.top) }
        col.addView(hero, LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(16) })

        // Permission cards (only while a permission is missing).
        accessCard = askCard(R.string.access_title, R.string.access_msg) { Fs.requestAccess(this) }
        col.addView(accessCard, LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(10) })
        usageCard = askCard(R.string.apps_access_title, R.string.apps_access_msg) { openUsageAccess() }
        col.addView(usageCard, LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(10) })

        // Findings
        val findHead = k.row()
        val lbl = Noir.label(this, getString(R.string.cat_title))
        findLabel = findHead
        findHead.addView(lbl, LinearLayout.LayoutParams(0, k.wrap, 1f))
        findSummary = k.text("", 12f, P.TEXT2, true).apply { typeface = Noir.numberFace() }
        findHead.addView(findSummary)
        col.addView(findHead)
        col.addView(Noir.group(this, Kind.entries.map { catRow(it) }))

        // Tools
        col.addView(Noir.label(this, getString(R.string.tools_title)))
        val grid = CardGrid(this)
        storage = tile(Tone.BLUE, R.drawable.i_folder, getString(R.string.storage_title), true, null) {}
        storageBar = SegmentBar(this)
        storage.view.addView(storageBar, LinearLayout.LayoutParams(k.match, k.dp(8)).apply { topMargin = k.dp(10) })
        grid.addTile(storage.view, 2, 1)

        ram = tile(Tone.VIOLET, R.drawable.i_chip, getString(R.string.ram_title), true, null) { onRam() }
        grid.addTile(ram.view, 1, 1)

        appsTile = tile(Tone.CYAN, R.drawable.i_apps, getString(R.string.tool_apps), true, null) {
            startActivity(Intent(this, AppsActivity::class.java))
        }
        appsTile.sub.text = getString(R.string.apps_total_label)
        grid.addTile(appsTile.view, 1, 1)

        val big = tile(Tone.CORAL, R.drawable.i_movie, getString(R.string.tool_big), false, null) { openFiles(0) }
        big.sub.text = getString(R.string.tool_big_sub)
        grid.addTile(big.view, 1, 1)

        val dups = tile(Tone.ROSE, R.drawable.i_copy, getString(R.string.tool_dups), false, null) { openFiles(1) }
        dups.sub.text = getString(R.string.tool_dups_sub)
        grid.addTile(dups.view, 1, 1)

        val autoToggle = ToggleView(this).apply {
            set(prefs.auto)
            onChange = { on ->
                prefs.auto = on
                AutoCleanService.apply(this@MainActivity, on)
            }
        }
        val auto = tile(Tone.AMBER, R.drawable.i_refresh, getString(R.string.auto_title), false, autoToggle) { autoToggle.performClick() }
        auto.sub.text = getString(R.string.auto_sub)
        grid.addTile(auto.view, 2, 1)
        col.addView(grid, LinearLayout.LayoutParams(k.match, k.wrap))

        // Support: free, ad-free and tiny; a donation keeps it that way.
        col.addView(Support.donateCard(this), LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(14) })

        lastTxt = k.text("", 12f, P.TEXT3).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, k.dp(20), 0, 0)
        }
        col.addView(lastTxt, LinearLayout.LayoutParams(k.match, k.wrap))

        // Floating dock
        val dock = DockView(
            this,
            listOf(
                DockItem(R.drawable.i_home, getString(R.string.nav_home)) { scroll.smoothScrollTo(0, 0) },
                DockItem(R.drawable.i_apps, getString(R.string.nav_apps)) { startActivity(Intent(this, AppsActivity::class.java)) },
                DockItem(R.drawable.i_folder, getString(R.string.nav_files)) { openFiles(0) },
                DockItem(R.drawable.i_tune, getString(R.string.nav_settings)) { startActivity(Intent(this, SettingsActivity::class.java)) },
            ),
            0,
        )
        frame.addView(dock, FrameLayout.LayoutParams(k.match, k.wrap, Gravity.BOTTOM).apply {
            setMargins(k.dp(18), 0, k.dp(18), k.dp(12))
        })

        Ui.padForBars(frame)
        return frame
    }

    private fun openUsageAccess() {
        try {
            startActivity(Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } catch (_: Exception) {
            Ui.toast(this, getString(R.string.apps_access_title))
        }
    }

    private fun openFiles(tab: Int) {
        startActivity(Intent(this, FilesActivity::class.java).putExtra("tab", tab))
    }

    // ---------------------------------------------------------------- State

    private fun usedPct(): Int {
        val total = Fs.totalBytes()
        return if (total > 0) (((total - Fs.freeBytes()).toFloat() / total) * 100f).toInt().coerceIn(0, 100) else 0
    }

    private fun stats() {
        val total = Fs.totalBytes()
        val free = Fs.freeBytes()
        val used = (total - free).coerceAtLeast(0L)
        storage.value.text = "${usedPct()}%"
        storage.sub.text = getString(R.string.storage_fmt, Fmt.size(used), Fmt.size(total), Fmt.size(free))
        val junk = selectedBytes().coerceAtMost(used)
        val t = total.coerceAtLeast(1L).toFloat()
        storageBar.set(
            listOf(
                Pair((used - junk) / t, P.TEXT2),
                Pair(junk / t, P.ACCENT),
                Pair(free / t, 0),
            ),
        )

        val mem = Ram.info(this)
        val ramUsed = (mem.total - mem.avail).coerceAtLeast(0L)
        val rf = if (mem.total > 0) ramUsed.toFloat() / mem.total else 0f
        ram.value.text = "${(rf * 100f).toInt()}%"
        ram.sub.text = getString(R.string.ram_free_fmt, Fmt.size(mem.avail))
        appsTile.value.text = try {
            packageManager.getInstalledApplications(0).size.toString()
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

    private fun applyKind(kind: Kind, n: Int, b: Long) {
        rows[kind]?.visibility = when {
            kind == Kind.SYSCACHE && !SysCache.supported() -> View.GONE
            kind == Kind.LEFTOVER && n == 0 -> View.GONE
            else -> View.VISIBLE
        }
        sizeTxt[kind]?.let {
            Noir.pulse(it, false)
            it.text = when {
                n == 0 -> "—"
                kind == Kind.EMPTY -> getString(R.string.n_folders, n)
                else -> Fmt.size(b)
            }
            it.setTextColor(if (n > 0) P.TEXT else P.TEXT3)
        }
        toggles[kind]?.let {
            it.isEnabled = n > 0
            it.alpha = if (n > 0) 1f else 0.4f
            it.invalidate()
        }
    }

    private fun updateSummary() {
        var groups = 0
        var bytes = 0L
        for (kind in Kind.entries) {
            if ((kCounts[kind] ?: 0) > 0) {
                groups++
                if (kind != Kind.EMPTY) bytes += kBytes[kind] ?: 0L
            }
        }
        findSummary.text = if (groups == 0) "" else resources.getQuantityString(R.plurals.found_fmt, groups, groups, Fmt.size(bytes))
    }

    /** Shows the previous scan at once; the fresh scan replaces it a moment later. */
    private fun showSnapshot() {
        val s = prefs.snapshot() ?: return
        kCounts = s.counts
        kBytes = s.bytes
        for (kind in Kind.entries) applyKind(kind, s.counts[kind] ?: 0, s.bytes[kind] ?: 0L)
        updateSummary()
        hero.setMode(HeroMode.IDLE)
        hero.setBytes(selectedBytes(), false)
        hero.setTexts(getString(R.string.last_scan), getString(R.string.hero_hint_fmt, usedPct()), getString(R.string.scanning), false, null)
        stats()
    }

    private fun showReport(r: Report) {
        report = r
        ReviewStore.report = r
        hadAccess = r.fileAccess
        kCounts = r.counts
        kBytes = r.bytes
        accessCard.visibility = if (r.fileAccess || Build.VERSION.SDK_INT < 23) View.GONE else View.VISIBLE
        for (kind in Kind.entries) applyKind(kind, r.counts[kind] ?: 0, r.bytes[kind] ?: 0L)
        updateSummary()
        updateHero()
        if (cacheBefore >= 0L) {
            // Back from Android's cache cleaner: the fresh scan says how much really went.
            val gone = (cacheBefore - (r.bytes[Kind.SYSCACHE] ?: 0L)).coerceAtLeast(0L)
            cacheBefore = -1L
            val bot = CacheBot.take()
            if (gone > 0L) {
                sessionFreed += gone
                prefs.saveLast(sessionFreed)
            }
            when {
                bot != null && bot.why == CacheBot.Why.UNSUPPORTED -> Ui.toast(this, getString(R.string.ac_unsupported))
                bot != null && gone > 0L -> {
                    hero.setMode(HeroMode.DONE)
                    hero.setBytes(sessionFreed, true)
                    hero.setTexts(getString(R.string.freed_label), getString(R.string.ac_done_hint, bot.cleaned), getString(R.string.done), false, null)
                }
                gone > 0L -> Ui.toast(this, getString(R.string.sys_cleared_fmt, Fmt.size(gone)))
                bot != null -> Ui.toast(this, getString(R.string.ac_none))
                else -> Ui.toast(this, getString(R.string.sys_cleared_none))
            }
        }
    }

    /** Total of everything that is switched on and present. */
    private fun selectedBytes(): Long {
        var sum = 0L
        for (kind in Kind.entries) {
            if (toggles[kind]?.checked == true && (kCounts[kind] ?: 0) > 0) sum += kBytes[kind] ?: 0L
        }
        return sum
    }

    private fun needsAccess(): Boolean = report?.let { !it.fileAccess && Build.VERSION.SDK_INT >= 23 } ?: false

    private fun updateHero() {
        if (report == null && prefs.snapshot() == null) return
        val total = selectedBytes()
        val any = Kind.entries.any { toggles[it]?.checked == true && toggles[it]?.isEnabled == true }
        val noAccess = total == 0L && needsAccess()
        hero.setMode(
            when {
                total > 0L -> HeroMode.READY
                noAccess -> HeroMode.NEED
                any -> HeroMode.READY
                else -> HeroMode.DONE
            },
        )
        hero.setBytes(total, true)
        hero.setTexts(
            getString(if (total > 0L || (any && !noAccess)) R.string.can_clean else if (noAccess) R.string.access_title else R.string.nothing),
            getString(R.string.hero_hint_fmt, usedPct()),
            when {
                total > 0L -> getString(R.string.clean_fmt, Fmt.size(total))
                noAccess -> getString(R.string.allow)
                any -> getString(R.string.clean_now)
                else -> getString(R.string.scan_again)
            },
            !busy,
            if (total > 0L || any) getString(R.string.review) else null,
        )
        stats()
    }

    private fun refresh() {
        if (busy) return
        busy = true
        val stale = selectedBytes()
        stats()
        for (kind in Kind.entries) sizeTxt[kind]?.let {
            it.text = "…"
            it.setTextColor(P.TEXT2)
            Noir.pulse(it, true)
        }
        hero.setMode(HeroMode.SCAN)
        hero.setTexts(getString(R.string.scanning), "", getString(R.string.scanning), false, null)
        Thread {
            val rep = try {
                Scanner.scan(applicationContext, { false }) { top, bytes ->
                    ui.post {
                        if (busy) {
                            hero.setBytes(maxOf(bytes, stale), false)
                            hero.setTexts(getString(R.string.scanning), top, getString(R.string.scanning), false, null)
                        }
                    }
                }
            } catch (e: Throwable) {
                android.util.Log.e("LiteClean", "scan failed", e)
                null
            }
            if (rep != null) prefs.saveSnapshot(rep.bytes, rep.counts)
            ui.post {
                busy = false
                if (rep != null) {
                    showReport(rep)
                } else {
                    for (kind in Kind.entries) applyKind(kind, kCounts[kind] ?: 0, kBytes[kind] ?: 0L)
                    updateHero()
                }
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
        if (selectedBytes() == 0L && needsAccess()) {
            Fs.requestAccess(this)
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
        hero.setMode(HeroMode.CLEAN)
        hero.setTexts(getString(R.string.cleaning), "", getString(R.string.cleaning), false, null)
        val wantSys = Kind.SYSCACHE in kinds
        Thread {
            val res = try {
                Engine.clean(applicationContext, r, kinds)
            } catch (e: Throwable) {
                android.util.Log.e("LiteClean", "clean failed", e)
                Outcome(0L, 0)
            }
            // The system only gives up cache above each app's quota. If a lot is left, Android's own
            // cleaner has to do the rest (one tap for the user).
            val protectedApps = prefs.cacheProtected
            val left = if (wantSys && SysCache.supported()) Apps.caches(applicationContext).filter { it.pkg !in protectedApps }.sumOf { it.bytes } else 0L
            prefs.saveLast(res.freed)
            ui.post {
                busy = false
                sessionFreed = res.freed
                report = null
                ReviewStore.report = null
                kCounts = emptyMap()
                kBytes = emptyMap()
                stats()
                val more = left >= CacheClear.WORTH
                if (!more) Noir.tick(hero)
                if (!more) {
                    hero.setMode(HeroMode.DONE)
                    hero.setBytes(res.freed, true)
                    hero.setTexts(getString(R.string.freed_label), getString(R.string.done_hint, res.removed), getString(R.string.done), false, null)
                    ui.postDelayed({ if (!busy) refresh() }, 2600)
                } else {
                    // App cache is still there: do not claim "all clean" until it has really been cleared.
                    offerAppCache(left)
                }
            }
        }.start()
    }

    /** App cache is what is left: Auto-clean when it is on, otherwise ask how to clear it. */
    private fun offerAppCache(left: Long) {
        if (CacheBot.ready(this)) {
            startBot()
            return
        }
        if (!CacheBot.supported()) {
            systemClean(left)
            return
        }
        CacheBot.offer(
            this,
            left,
            prefs.cacheProtected.isEmpty(),
            onBot = {
                wantBot = true
                CacheBot.openSettings(this)
            },
            onSystem = { systemClean(left) },
            onSkip = { if (!busy) refresh() },
        )
    }

    /** Android's own "clear cached data" prompt: no extra permission, but it keeps each app's quota. */
    private fun systemClean(left: Long) {
        cacheBefore = left
        if (!CacheClear.open(this)) {
            cacheBefore = -1L
            refresh()
        }
    }

    /** Clears the cache of every app through Auto-clean. Falls back to Android's cleaner if it cannot start. */
    private fun startBot() {
        busy = true
        hero.setMode(HeroMode.CLEAN)
        hero.setTexts(getString(R.string.cleaning), "", getString(R.string.cleaning), false, null)
        Thread {
            // Right after the user switches the service on, it can take a moment to attach.
            var waited = 0
            while (!CacheBot.ready(applicationContext) && waited < 3000) {
                Thread.sleep(200)
                waited += 200
            }
            val all = Apps.caches(applicationContext)
            // Apps the user unticked (App cache screen) or protected keep their cache.
            val protectedApps = prefs.cacheProtected
            val cleanable = all.filter { it.pkg !in protectedApps }
            val base = cleanable.sumOf { it.bytes }
            val todo = cleanable.filter { it.bytes >= CacheBot.MIN_APP }.map { it.pkg }
            ui.post {
                busy = false
                when {
                    todo.isEmpty() -> refresh()
                    CacheBot.start(todo) -> cacheBefore = base
                    // Android's own cleaner cannot skip apps, so it is only the fallback when none are kept.
                    protectedApps.isEmpty() -> systemClean(base)
                    else -> {
                        Ui.toast(this, getString(R.string.ac_unsupported))
                        refresh()
                    }
                }
            }
        }.start()
    }

    private fun onRam() {
        if (busy) return
        busy = true
        ram.sub.text = getString(R.string.working)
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

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) refresh()
    }
}
