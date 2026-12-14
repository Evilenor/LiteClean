// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Every installed app with its cache, biggest first. Tap an app to open its own storage page. */
class AppsActivity : Activity() {
    private lateinit var k: Kit
    private val ui = Handler(Looper.getMainLooper())

    private lateinit var totalTxt: TextView
    private lateinit var subTxt: TextView
    private lateinit var cleanBtn: PillButton
    private lateinit var accessCard: View
    private lateinit var listBox: LinearLayout
    private lateinit var sortCache: TextView
    private lateinit var sortTotal: TextView

    private var rows: List<AppRow> = emptyList()
    private var estimate = 0L
    private var byCache = true

    @Volatile
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        k = Kit(this)
        Ui.edgeToEdge(this)
        setContentView(build())
    }

    override fun onResume() {
        super.onResume()
        load()
    }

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
        sum.addView(k.text(getString(R.string.apps_total_label), 13f, P.TEXT2))
        totalTxt = k.text("—", 34f, P.ACCENT, true)
        sum.addView(totalTxt)
        subTxt = k.text("", 13f, P.TEXT2)
        sum.addView(subTxt)
        cleanBtn = k.pill(getString(R.string.apps_clean), R.drawable.i_sparkle, true) { onClean() }
        sum.addView(cleanBtn, LinearLayout.LayoutParams(k.match, k.dp(52)).apply { topMargin = k.dp(14) })
        col.addView(sum)

        val ac = k.card()
        ac.background = k.round(P.a(P.AMBER, 0x22), 20f, 1, P.a(P.AMBER, 0x55))
        ac.visibility = View.GONE
        ac.addView(k.text(getString(R.string.apps_access_title), 15f, P.AMBER, true))
        ac.addView(k.text(getString(R.string.apps_access_msg), 13f, P.TEXT2).apply { setPadding(0, k.dp(4), 0, k.dp(10)) })
        ac.addView(k.pill(getString(R.string.allow), 0, true) { openUsageAccess() }, LinearLayout.LayoutParams(k.match, k.dp(48)))
        accessCard = ac
        col.addView(ac)

        val sort = k.row().apply { setPadding(0, k.dp(16), 0, k.dp(4)) }
        sortCache = chipText(getString(R.string.apps_sort_cache)) { setSort(true) }
        sortTotal = chipText(getString(R.string.apps_sort_total)) { setSort(false) }
        sort.addView(sortCache)
        sort.addView(sortTotal, LinearLayout.LayoutParams(k.wrap, k.wrap).apply { marginStart = k.dp(8) })
        col.addView(sort)
        paintSort()

        listBox = k.col()
        col.addView(listBox, LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(4) })
        Ui.padForBars(scroll)
        return scroll
    }

    private fun chipText(label: String, onClick: () -> Unit): TextView = k.text(label, 13f, P.TEXT2, true).apply {
        setPadding(k.dp(14), k.dp(8), k.dp(14), k.dp(8))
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

    private fun load() {
        if (busy) return
        busy = true
        listBox.removeAllViews()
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
            val est = SysCache.estimate(applicationContext)
            ui.post {
                busy = false
                rows = list
                estimate = est
                render()
            }
        }.start()
    }

    private fun render() {
        val access = Apps.hasUsageAccess(this)
        accessCard.visibility = if (Apps.statsSupported() && !access) View.VISIBLE else View.GONE
        cleanBtn.visibility = if (SysCache.supported()) View.VISIBLE else View.GONE
        val shown = if (access) rows.filter { it.cache > 0L } else rows.sortedBy { it.label.lowercase() }
        val sorted = if (!access) shown else if (byCache) shown.sortedByDescending { it.cache } else shown.sortedByDescending { it.total }
        val sumCache = rows.sumOf { it.cache.coerceAtLeast(0L) }
        if (access && sumCache > 0L) {
            totalTxt.text = Fmt.size(sumCache)
            subTxt.text = getString(R.string.apps_sub_fmt, shown.size)
        } else {
            totalTxt.text = if (estimate > 0L) Fmt.size(estimate) else "—"
            subTxt.text = getString(R.string.apps_sub_est)
        }
        listBox.removeAllViews()
        if (sorted.isEmpty()) {
            listBox.addView(k.text(getString(R.string.apps_none), 14f, P.TEXT2).apply {
                gravity = Gravity.CENTER
                setPadding(0, k.dp(32), 0, 0)
            }, LinearLayout.LayoutParams(k.match, k.wrap))
            return
        }
        val box = k.card()
        val max = if (access) sorted.maxOf { if (byCache) it.cache else it.total }.coerceAtLeast(1L) else 1L
        for (r in sorted) box.addView(appRow(r, access, max))
        listBox.addView(box)
    }

    private fun appRow(r: AppRow, access: Boolean, max: Long): View {
        val row = k.row().apply {
            setPadding(0, k.dp(8), 0, k.dp(8))
            isClickable = true
            setOnClickListener { openApp(r.pkg) }
        }
        val ic = android.widget.ImageView(this).apply { setImageDrawable(r.icon) }
        row.addView(ic, LinearLayout.LayoutParams(k.dp(40), k.dp(40)))
        val mid = k.col().apply { layoutParams = LinearLayout.LayoutParams(0, k.wrap, 1f).apply { marginStart = k.dp(12); marginEnd = k.dp(10) } }
        mid.addView(k.text(r.label, 15f, P.TEXT).apply { isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END })
        if (access) {
            val v = if (byCache) r.cache else r.total
            val f = (v.toFloat() / max).coerceIn(0.03f, 1f)
            val bar = k.row()
            bar.addView(View(this).apply { background = k.round(if (byCache) P.ACCENT else P.VIOLET, 3f) }, LinearLayout.LayoutParams(0, k.dp(4), f))
            bar.addView(View(this), LinearLayout.LayoutParams(0, k.dp(4), 1f - f + 0.0001f))
            mid.addView(bar, LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(6) })
            mid.addView(k.text(getString(R.string.apps_row_sub, Fmt.size(r.total)), 11f, P.TEXT2).apply { setPadding(0, k.dp(4), 0, 0) })
        }
        row.addView(mid)
        row.addView(k.text(if (access) Fmt.size(r.cache) else "—", 14f, if (access) P.ACCENT else P.TEXT2, true))
        return row
    }

    private fun onClean() {
        if (busy) return
        busy = true
        cleanBtn.alpha = 0.5f
        Thread {
            val freed = try {
                SysCache.trim(applicationContext)
            } catch (_: Throwable) {
                0L
            }
            ui.post {
                busy = false
                cleanBtn.alpha = 1f
                Ui.toast(this, getString(R.string.freed_fmt, Fmt.size(freed)))
                load()
            }
        }.start()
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
