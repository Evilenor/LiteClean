// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.evilenor.clean.update.Updater

/** Looks and behaviour in one place. Every change is saved at once; looks apply by rebuilding the screen. */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var k: Kit
    private val ui = Handler(Looper.getMainLooper())
    private var botOn = false
    private lateinit var updater: UpdateController
    private var checkSub: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        k = Kit(this)
        Ui.edgeToEdge(this)
        updater = UpdateController(this) { renderUpdate(it) }
        setContentView(build())
    }

    override fun onResume() {
        super.onResume()
        // Back from Accessibility settings: show the new on/off state.
        if (CacheBot.enabled(this) != botOn) {
            recreate()
            return
        }
        updater.resume()
        renderUpdate(updater.state)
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

    /** The "Check for updates" row doubles as the status line: up to date, available, downloading, ready. */
    private fun renderUpdate(s: UpdateController.State) {
        val v = s.info?.version ?: ""
        checkSub?.text = when (s.step) {
            UpdateController.Step.NONE -> getString(R.string.update_current_fmt, Updater.installedVersion(this))
            UpdateController.Step.AVAILABLE -> getString(R.string.update_available, v)
            UpdateController.Step.DOWNLOADING -> getString(R.string.update_downloading, s.pct)
            UpdateController.Step.READY -> getString(R.string.update_ready, v)
            UpdateController.Step.FAILED -> getString(R.string.update_failed)
        }
    }

    private fun groundNames(): Array<CharSequence> = arrayOf(
        getString(R.string.ground_black),
        getString(R.string.ground_carbon),
        getString(R.string.ground_ink),
    )

    private fun glowNames(): Array<CharSequence> = arrayOf(
        getString(R.string.glow_off),
        getString(R.string.glow_soft),
        getString(R.string.glow_strong),
    )

    private fun boardNames(): Array<CharSequence> = arrayOf(
        getString(R.string.board_flap),
        getString(R.string.board_plain),
    )

    private fun pick(title: Int, items: Array<CharSequence>, current: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(items, current) { d, i ->
                d.dismiss()
                onPick(i)
            }
            .show()
    }

    private fun toggleRow(icon: Int, tone: Tone, title: Int, sub: Int, on: Boolean, change: (Boolean) -> Unit): View {
        val tg = ToggleView(this).apply {
            set(on)
            onChange = change
        }
        return Noir.row(this, icon, tone, getString(title), getString(sub), tg) { tg.performClick() }
    }

    /** A live sample of the look: the split-flap board in the chosen accent on the chosen ground. */
    private fun previewCard(): View {
        val c = k.card()
        c.layoutParams = LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = 0 }
        c.setPadding(k.dp(16), k.dp(18), k.dp(16), k.dp(18))
        val board = FlapBoardView(this)
        c.addView(board, LinearLayout.LayoutParams(k.match, k.wrap))
        board.show("LITECLEAN", P.ACCENT)
        return c
    }

    /** Eight accent swatches in one row; the chosen one has a ring. */
    private fun accentRow(): View {
        val box = k.col().apply { setPaddingRelative(k.dp(14), k.dp(14), k.dp(14), k.dp(14)) }
        box.addView(k.text(getString(R.string.set_palette), 15f, P.TEXT, true))
        box.addView(
            k.text(Theme.PALETTES[prefs.palette.coerceIn(0, Theme.PALETTES.size - 1)].name, 12f, P.TEXT2),
            LinearLayout.LayoutParams(k.wrap, k.wrap).apply { bottomMargin = k.dp(12) },
        )
        val line = k.row()
        Theme.PALETTES.forEachIndexed { i, pal ->
            val on = i == prefs.palette
            val sw = FrameLayout(this).apply {
                contentDescription = pal.name
                isClickable = true
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(pal.accent.toInt())
                    if (on) setStroke(k.dp(3), P.TEXT)
                }
                setOnClickListener {
                    prefs.palette = i
                    recreate()
                }
            }
            Noir.press(sw, 0.9f)
            line.addView(sw, LinearLayout.LayoutParams(0, k.dp(30), 1f).apply {
                if (i > 0) marginStart = k.dp(6)
            })
        }
        box.addView(line)
        return box
    }

    /** Corner radius slider, 6..36 dp. Saved and applied when the finger lifts. */
    private fun cornerRow(): View {
        val box = k.col().apply { setPaddingRelative(k.dp(14), k.dp(14), k.dp(14), k.dp(10)) }
        val head = k.row()
        head.addView(k.text(getString(R.string.set_corners), 15f, P.TEXT, true), LinearLayout.LayoutParams(0, k.wrap, 1f))
        val value = k.text("${prefs.cornerDp} dp", 13f, P.TEXT2, true).apply { typeface = Noir.numberFace() }
        head.addView(value)
        box.addView(head)
        val bar = SeekBar(this).apply {
            max = Theme.MAX_CORNER - Theme.MIN_CORNER
            progress = prefs.cornerDp.coerceIn(Theme.MIN_CORNER, Theme.MAX_CORNER) - Theme.MIN_CORNER
            if (Build.VERSION.SDK_INT >= 21) {
                progressTintList = ColorStateList.valueOf(P.ACCENT)
                thumbTintList = ColorStateList.valueOf(P.ACCENT)
                progressBackgroundTintList = ColorStateList.valueOf(P.OUTLINE)
            }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    value.text = "${p + Theme.MIN_CORNER} dp"
                }

                override fun onStartTrackingTouch(s: SeekBar) {}

                override fun onStopTrackingTouch(s: SeekBar) {
                    prefs.cornerDp = s.progress + Theme.MIN_CORNER
                    recreate()
                }
            })
        }
        box.addView(bar, LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(6) })
        return box
    }

    private fun build(): View {
        val frame = FrameLayout(this)
        val scroll = ScrollView(this).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
        }
        val col = k.col().apply { setPaddingRelative(k.dp(16), k.dp(14), k.dp(16), k.dp(28)) }
        scroll.addView(col, ViewGroup.LayoutParams(k.match, k.wrap))
        frame.addView(scroll, FrameLayout.LayoutParams(k.match, k.match))

        col.addView(k.topBar(getString(R.string.settings_title)) { finish() })

        // Appearance
        col.addView(Noir.label(this, getString(R.string.sec_appearance)))
        col.addView(previewCard())
        col.addView(k.spacer(10))
        val groundRow = Noir.row(this, R.drawable.i_sparkle, Tone.BLUE, getString(R.string.set_theme), groundNames()[prefs.theme.coerceIn(0, 2)], null) {
            pick(R.string.set_theme, groundNames(), prefs.theme) {
                prefs.theme = it
                recreate()
            }
        }
        val glowRow = Noir.row(this, R.drawable.i_bolt, Tone.AMBER, getString(R.string.set_glow), glowNames()[prefs.glow.coerceIn(0, 2)], null) {
            pick(R.string.set_glow, glowNames(), prefs.glow) {
                prefs.glow = it
                recreate()
            }
        }
        val boardRow = Noir.row(this, R.drawable.i_log, Tone.CYAN, getString(R.string.set_board), boardNames()[prefs.board.coerceIn(0, 1)], null) {
            pick(R.string.set_board, boardNames(), prefs.board) {
                prefs.board = it
                recreate()
            }
        }
        val numRow = toggleRow(R.drawable.i_chip, Tone.VIOLET, R.string.set_numbers, R.string.set_numbers_sub, prefs.numbers) {
            prefs.numbers = it
            Theme.numbers = it
        }
        val motifRow = toggleRow(R.drawable.i_sweep, Tone.ROSE, R.string.set_motif, R.string.set_motif_sub, prefs.motif) {
            prefs.motif = it
            Theme.motif = it
        }
        val playRow = toggleRow(R.drawable.i_bolt, Tone.AMBER, R.string.set_playful, R.string.set_playful_sub, prefs.playful) {
            prefs.playful = it
            Theme.playful = it
        }
        val dockRow = toggleRow(R.drawable.i_home, Tone.CORAL, R.string.set_dock_labels, R.string.set_dock_labels_sub, prefs.dockLabels) {
            prefs.dockLabels = it
            Theme.dockLabels = it
        }
        col.addView(Noir.group(this, listOf(groundRow, accentRow(), cornerRow(), glowRow, boardRow, numRow, motifRow, playRow, dockRow)))

        // Cleaning
        col.addView(Noir.label(this, getString(R.string.sec_cleaning)))
        val autoRow = toggleRow(R.drawable.i_refresh, Tone.CYAN, R.string.auto_title, R.string.auto_sub, prefs.auto) {
            prefs.auto = it
            AutoCleanService.apply(this, it)
        }
        val keepRow = Noir.row(this, R.drawable.i_shield, Tone.BLUE, getString(R.string.keep_list), getString(R.string.keep_sub), null) { onKeep() }
        // Auto-clean presses "Clear cache" in Android's Settings for every app; it is switched on in Accessibility.
        botOn = CacheBot.enabled(this)
        val botRow = Noir.row(
            this,
            R.drawable.i_sweep,
            Tone.AMBER,
            getString(R.string.ac_title),
            getString(if (botOn) R.string.ac_on else R.string.ac_off),
            null,
        ) { CacheBot.openSettings(this) }
        val permRow = Noir.row(
            this,
            R.drawable.i_shield,
            Tone.VIOLET,
            getString(R.string.perm_title),
            getString(R.string.perm_sub),
            null,
        ) { startActivity(Intent(this, SetupActivity::class.java).putExtra(Setup.EXTRA_MANUAL, true)) }
        col.addView(Noir.group(this, if (CacheBot.supported()) listOf(permRow, botRow, autoRow, keepRow) else listOf(permRow, autoRow, keepRow)))

        // About
        col.addView(Noir.label(this, getString(R.string.sec_about)))
        val aboutRow = Noir.row(this, R.drawable.i_shield, Tone.CYAN, UpdateBar.versionLine(this), getString(R.string.about_sub), null, null)
        val autoUpdateRow = toggleRow(R.drawable.i_sparkle, Tone.BLUE, R.string.update_auto_title, R.string.update_auto_sub, prefs.autoUpdate) {
            prefs.autoUpdate = it
            if (it) updater.resume() else updater.pause()
        }
        val checkRow = Noir.row(this, R.drawable.i_refresh, Tone.CYAN, getString(R.string.check_update), getString(R.string.update_current_fmt, Updater.installedVersion(this)), null) {
            if (updater.state.step == UpdateController.Step.NONE) updater.check(true) else updater.click()
        }
        checkSub = (checkRow.getChildAt(1) as LinearLayout).getChildAt(1) as TextView
        val supportRow = Noir.row(this, R.drawable.i_heart, Tone.ROSE, getString(R.string.donate_title), getString(R.string.donate_settings_sub), null) { Support.open(this) }
        col.addView(Noir.group(this, listOf(aboutRow, autoUpdateRow, checkRow, supportRow)))

        Ui.padForBars(frame)
        return frame
    }

    private fun onKeep() {
        Thread {
            val apps = try {
                Ram.userApps(applicationContext)
            } catch (_: Throwable) {
                emptyList()
            }
            ui.post {
                if (isFinishing) return@post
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
}
