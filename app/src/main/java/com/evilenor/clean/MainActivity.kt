// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/** One screen: the ring, a Clean button, storage and RAM, and the list of what will be cleaned. */
class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var ring: RingView
    private lateinit var cleanBtn: TextView
    private lateinit var storageBar: BarView
    private lateinit var storageTxt: TextView
    private lateinit var ramBar: BarView
    private lateinit var ramTxt: TextView
    private lateinit var ramBtn: TextView
    private lateinit var lastTxt: TextView
    private lateinit var accessCard: View

    private val boxes = HashMap<Kind, CheckBox>()
    private val sizeTxt = HashMap<Kind, TextView>()
    private val rows = HashMap<Kind, View>()

    private var report: Report? = null
    private var hadAccess = false

    @Volatile
    private var busy = false

    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        Ui.edgeToEdge(this)
        setContentView(build())
        AutoCleanService.apply(this, prefs.auto)
    }

    override fun onResume() {
        super.onResume()
        if (report == null || Fs.hasFileAccess(this) != hadAccess) refresh() else stats()
    }

    // ---------------------------------------------------------------- UI

    private fun dp(v: Int): Int = Ui.dp(this, v.toFloat())

    private fun bg(color: Int, radius: Float): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = Ui.dp(this@MainActivity, radius).toFloat()
    }

    private fun tv(text: CharSequence, sp: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text
        textSize = sp
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = bg(P.SURFACE, 16f)
        setPaddingRelative(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(12) }
    }

    private fun button(label: Int, filled: Boolean, onClick: () -> Unit): TextView =
        tv(getString(label), 15f, if (filled) P.WHITE else P.ACCENT, true).apply {
            gravity = Gravity.CENTER
            background = bg(if (filled) P.ACCENT else P.SURFACE_HI, 14f)
            setPadding(dp(16), 0, dp(16), 0)
            minHeight = dp(46)
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun titleOf(k: Kind): Int = when (k) {
        Kind.SYSCACHE -> R.string.cat_syscache
        Kind.CACHEDIR -> R.string.cat_cachedir
        Kind.TEMP -> R.string.cat_temp
        Kind.LOG -> R.string.cat_log
        Kind.EMPTY -> R.string.cat_empty
        Kind.TRASH -> R.string.cat_trash
        Kind.APK -> R.string.cat_apk
    }

    private fun hintOf(k: Kind): Int = when (k) {
        Kind.SYSCACHE -> R.string.cat_syscache_hint
        Kind.CACHEDIR -> R.string.cat_cachedir_hint
        Kind.TEMP -> R.string.cat_temp_hint
        Kind.LOG -> R.string.cat_log_hint
        Kind.EMPTY -> R.string.cat_empty_hint
        Kind.TRASH -> R.string.cat_trash_hint
        Kind.APK -> R.string.cat_apk_hint
    }

    private fun catRow(k: Kind): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        val cb = CheckBox(this).apply {
            isChecked = prefs.kindOn(k)
            setOnCheckedChangeListener { _, on ->
                prefs.setKind(k, on)
                updateRing()
            }
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, wrap, 1f)
        }
        texts.addView(tv(getString(titleOf(k)), 15f, P.TEXT))
        texts.addView(tv(getString(hintOf(k)), 12f, P.TEXT2))
        val size = tv("—", 14f, P.TEXT2, true)
        row.addView(cb)
        row.addView(texts)
        row.addView(size)
        row.setOnClickListener { if (cb.isEnabled) cb.toggle() }
        boxes[k] = cb
        sizeTxt[k] = size
        rows[k] = row
        return row
    }

    private fun build(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(P.BG)
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPaddingRelative(dp(16), dp(16), dp(16), dp(28))
        }
        scroll.addView(col, ViewGroup.LayoutParams(match, wrap))

        col.addView(tv(getString(R.string.app_name), 24f, P.TEXT, true))
        col.addView(tv(getString(R.string.tagline), 13f, P.TEXT2))

        ring = RingView(this)
        col.addView(ring, LinearLayout.LayoutParams(dp(230), dp(230)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(12)
        })

        cleanBtn = button(R.string.clean_now, true) { onClean() }
        col.addView(cleanBtn, LinearLayout.LayoutParams(match, dp(54)).apply { topMargin = dp(8) })

        // File access request (only shown while access is missing).
        val ac = card()
        ac.background = bg(0x26F5B942, 16f)
        ac.visibility = View.GONE
        ac.addView(tv(getString(R.string.access_title), 15f, P.WARN, true))
        ac.addView(tv(getString(R.string.access_msg), 13f, P.TEXT2).apply { setPadding(0, dp(4), 0, dp(10)) })
        ac.addView(button(R.string.allow, true) { requestAccess() }, LinearLayout.LayoutParams(match, dp(46)))
        accessCard = ac
        col.addView(ac)

        // Storage
        val sc = card()
        sc.addView(tv(getString(R.string.storage_title), 15f, P.TEXT, true))
        storageBar = BarView(this)
        sc.addView(storageBar, LinearLayout.LayoutParams(match, dp(8)).apply {
            topMargin = dp(10)
            bottomMargin = dp(8)
        })
        storageTxt = tv("", 13f, P.TEXT2)
        sc.addView(storageTxt)
        col.addView(sc)

        // RAM
        val rc = card()
        rc.addView(tv(getString(R.string.ram_title), 15f, P.TEXT, true))
        ramBar = BarView(this)
        rc.addView(ramBar, LinearLayout.LayoutParams(match, dp(8)).apply {
            topMargin = dp(10)
            bottomMargin = dp(8)
        })
        ramTxt = tv("", 13f, P.TEXT2)
        rc.addView(ramTxt)
        val br = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        ramBtn = button(R.string.free_ram, true) { onRam() }
        br.addView(ramBtn, LinearLayout.LayoutParams(0, dp(46), 1f))
        br.addView(button(R.string.keep_list, false) { onKeep() }, LinearLayout.LayoutParams(0, dp(46), 1f).apply {
            marginStart = dp(10)
        })
        rc.addView(br)
        col.addView(rc)

        // What to clean
        val cc = card()
        cc.addView(tv(getString(R.string.cat_title), 15f, P.TEXT, true).apply { setPadding(0, 0, 0, dp(4)) })
        for (k in Kind.entries) cc.addView(catRow(k))
        col.addView(cc)

        // Auto-clean
        val auto = card()
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, wrap, 1f)
        }
        texts.addView(tv(getString(R.string.auto_title), 15f, P.TEXT, true))
        texts.addView(tv(getString(R.string.auto_sub), 12f, P.TEXT2))
        val sw = Switch(this).apply {
            isChecked = prefs.auto
            setOnCheckedChangeListener { _, on ->
                prefs.auto = on
                AutoCleanService.apply(this@MainActivity, on)
            }
        }
        line.addView(texts)
        line.addView(sw)
        auto.addView(line)
        col.addView(auto)

        lastTxt = tv("", 12f, P.TEXT2).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(14), 0, 0)
        }
        col.addView(lastTxt, LinearLayout.LayoutParams(match, wrap))

        Ui.padForBars(scroll)
        return scroll
    }

    // ---------------------------------------------------------------- State

    private fun stats() {
        val total = Fs.totalBytes()
        val free = Fs.freeBytes()
        val used = (total - free).coerceAtLeast(0L)
        storageBar.set(if (total > 0) used.toFloat() / total else 0f)
        storageTxt.text = getString(R.string.storage_fmt, Fmt.size(used), Fmt.size(total), Fmt.size(free))

        val ram = Ram.info(this)
        val ramUsed = (ram.total - ram.avail).coerceAtLeast(0L)
        ramBar.set(if (ram.total > 0) ramUsed.toFloat() / ram.total else 0f)
        ramTxt.text = getString(R.string.ram_fmt, Fmt.size(ramUsed), Fmt.size(ram.total), Fmt.size(ram.avail))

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

    private fun usedFraction(): Float {
        val total = Fs.totalBytes()
        return if (total > 0) (total - Fs.freeBytes()).toFloat() / total else 0f
    }

    private fun setBusy(label: String) {
        ring.show("", label, 0f, true)
        cleanBtn.alpha = 0.5f
    }

    private fun showReport(r: Report) {
        report = r
        hadAccess = r.fileAccess
        accessCard.visibility = if (r.fileAccess || Build.VERSION.SDK_INT < 23) View.GONE else View.VISIBLE
        for (k in Kind.entries) {
            val n = r.counts[k] ?: 0
            val b = r.bytes[k] ?: 0L
            rows[k]?.visibility = if (k == Kind.SYSCACHE && !SysCache.supported()) View.GONE else View.VISIBLE
            sizeTxt[k]?.text = when {
                n == 0 -> "—"
                k == Kind.EMPTY -> getString(R.string.n_folders, n)
                else -> Fmt.size(b)
            }
            boxes[k]?.isEnabled = n > 0
        }
        updateRing()
    }

    /** Total of everything that is ticked and present. */
    private fun selectedBytes(r: Report): Long {
        var sum = 0L
        for (k in Kind.entries) {
            if (boxes[k]?.isChecked == true && (r.counts[k] ?: 0) > 0) sum += r.bytes[k] ?: 0L
        }
        return sum
    }

    private fun updateRing() {
        val r = report ?: return
        cleanBtn.alpha = 1f
        val total = selectedBytes(r)
        if (total > 0L) {
            ring.show(Fmt.size(total), getString(R.string.can_clean), usedFraction(), false)
        } else {
            ring.show("✓", getString(R.string.nothing), usedFraction(), false)
        }
    }

    private fun refresh() {
        stats()
        if (busy) return
        busy = true
        setBusy(getString(R.string.scanning))
        Thread {
            val rep = try {
                Scanner.scan(applicationContext)
            } catch (_: Throwable) {
                null
            }
            ui.post {
                busy = false
                if (rep != null) showReport(rep) else updateRing()
            }
        }.start()
    }

    // ---------------------------------------------------------------- Actions

    private fun onClean() {
        val r = report ?: return
        if (busy) return
        val kinds = Kind.entries.filter { boxes[it]?.isChecked == true && boxes[it]?.isEnabled == true }.toSet()
        if (kinds.isEmpty()) {
            Ui.toast(this, getString(R.string.nothing))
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
        setBusy(getString(R.string.cleaning))
        Thread {
            val res = try {
                Engine.clean(applicationContext, r, kinds)
            } catch (_: Throwable) {
                Outcome(0L, 0)
            }
            prefs.saveLast(res.freed)
            ui.post {
                busy = false
                Ui.toast(this, getString(R.string.freed_fmt, Fmt.size(res.freed)))
                refresh()
            }
        }.start()
    }

    private fun onRam() {
        if (busy) return
        busy = true
        ramBtn.alpha = 0.5f
        Thread {
            val freed = try {
                Ram.boost(applicationContext, prefs.keep)
            } catch (_: Throwable) {
                0L
            }
            ui.post {
                busy = false
                ramBtn.alpha = 1f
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

    private fun requestAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
                )
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(
                arrayOf(
                    android.Manifest.permission.READ_EXTERNAL_STORAGE,
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ),
                1,
            )
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) refresh()
    }
}
