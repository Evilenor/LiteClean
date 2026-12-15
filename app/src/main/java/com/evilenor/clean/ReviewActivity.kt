// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.Activity
import android.app.AlertDialog
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.media.MediaScannerConnection
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

/**
 * Advanced cleaning for one category: every item the scan found, untick what must stay, press and hold to
 * ignore something for good (the Ignore list). Safe categories start fully ticked, risky ones start empty.
 */
class ReviewActivity : Activity() {
    private class Row(val file: File, val size: Long, val found: Found?)

    private lateinit var k: Kit
    private lateinit var prefs: Prefs
    private lateinit var kind: Kind
    private val ui = Handler(Looper.getMainLooper())
    private val root: File = Environment.getExternalStorageDirectory()

    private val rows = ArrayList<Row>()
    private val sel = HashSet<File>()
    private val boxes = HashMap<File, FrameLayout>()
    private var hidden = 0
    private var busy = false

    private lateinit var summaryTxt: TextView
    private lateinit var listBox: LinearLayout
    private lateinit var bar: LinearLayout
    private lateinit var delBtn: PillButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        k = Kit(this)
        prefs = Prefs(this)
        val rep = ReviewStore.report
        val kd = Kind.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_KIND) }
        if (rep == null || kd == null) {
            finish()
            return
        }
        kind = kd
        Ui.edgeToEdge(this)
        setContentView(build())
        load(rep)
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ---------------------------------------------------------------- Data

    private fun load(rep: Report) {
        val ignored = prefs.ignored
        val all = ArrayList<Row>()
        if (kind == Kind.EMPTY) {
            // Children come before parents; that order is what makes the deletion work, so it is kept.
            for (d in rep.emptyDirs) if (d.path !in ignored) all.add(Row(d, 0L, null))
        } else {
            for (f in rep.items) if (f.kind == kind && f.file.path !in ignored) all.add(Row(f.file, f.size, f))
            all.sortByDescending { it.size }
        }
        hidden = (all.size - MAX_ROWS).coerceAtLeast(0)
        rows.addAll(all.take(MAX_ROWS))
        if (kind.safe) sel.addAll(rows.map { it.file })
        render()
    }

    // ---------------------------------------------------------------- UI

    private fun build(): View {
        val frame = FrameLayout(this).apply { setBackgroundColor(P.BG) }
        val scroll = ScrollView(this).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
        }
        val col = k.col().apply { setPaddingRelative(k.dp(16), k.dp(16), k.dp(16), k.dp(110)) }
        scroll.addView(col, ViewGroup.LayoutParams(k.match, k.wrap))
        col.addView(k.topBar(getString(intent.getIntExtra(EXTRA_TITLE, R.string.files_title))) { finish() })
        col.addView(k.text(getString(R.string.review_hint), 13f, P.TEXT2).apply { setPadding(0, k.dp(14), 0, 0) })
        summaryTxt = k.text("", 15f, P.TEXT, true).apply { setPadding(0, k.dp(16), 0, 0) }
        col.addView(summaryTxt)
        listBox = k.col()
        col.addView(listBox, LinearLayout.LayoutParams(k.match, k.wrap))
        frame.addView(scroll, FrameLayout.LayoutParams(k.match, k.match))

        bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = k.round(P.BG2, 0f)
            setPadding(k.dp(16), k.dp(10), k.dp(16), k.dp(12))
            visibility = View.GONE
        }
        delBtn = k.pill("", 0, true) { askClean() }
        if (!kind.safe) {
            delBtn.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(P.PINK, P.DANGER)).apply { cornerRadius = k.dp(16).toFloat() }
            delBtn.label.setTextColor(P.WHITE)
        }
        bar.addView(delBtn, LinearLayout.LayoutParams(k.match, k.dp(52)))
        frame.addView(bar, FrameLayout.LayoutParams(k.match, k.wrap, Gravity.BOTTOM))
        Ui.padForBars(frame)
        return frame
    }

    private fun render() {
        listBox.removeAllViews()
        boxes.clear()
        if (rows.isEmpty()) {
            summaryTxt.text = ""
            listBox.addView(k.text(getString(R.string.files_none), 14f, P.TEXT2).apply {
                gravity = Gravity.CENTER
                setPadding(0, k.dp(32), 0, 0)
            }, LinearLayout.LayoutParams(k.match, k.wrap))
            updateBar()
            return
        }
        val total = rows.sumOf { it.size }
        summaryTxt.text = getString(R.string.review_summary_fmt, rows.size + hidden, Fmt.size(total))
        val card = k.card()
        for (r in rows) card.addView(rowView(r))
        listBox.addView(card)
        if (hidden > 0) {
            listBox.addView(k.text(getString(R.string.review_more_fmt, rows.size), 12f, P.TEXT2).apply { setPadding(0, k.dp(12), 0, 0) })
        }
        updateBar()
    }

    private fun checkBox(on: Boolean): FrameLayout {
        val fl = FrameLayout(this)
        fl.layoutParams = LinearLayout.LayoutParams(k.dp(24), k.dp(24))
        val ic = ImageView(this).apply {
            setImageResource(R.drawable.i_check)
            setColorFilter(P.DARK, PorterDuff.Mode.SRC_IN)
        }
        fl.addView(ic, FrameLayout.LayoutParams(k.dp(16), k.dp(16), Gravity.CENTER))
        paintBox(fl, on)
        return fl
    }

    private fun paintBox(fl: FrameLayout, on: Boolean) {
        fl.background = if (on) k.round(P.ACCENT, 8f) else k.round(0x00000000, 8f, 2, P.OUTLINE)
        fl.getChildAt(0).visibility = if (on) View.VISIBLE else View.INVISIBLE
    }

    private fun relDir(f: File): String {
        val p = (if (kind == Kind.CACHEDIR) f.path else f.parentFile?.path) ?: return "/"
        val base = root.path
        return if (p.startsWith(base)) p.removePrefix(base).trimStart('/').ifEmpty { "/" } else p
    }

    /** An app's cache folder is always called "cache", so it is listed under the app's package name. */
    private fun nameOf(f: File): String = if (kind == Kind.CACHEDIR) f.parentFile?.name ?: f.name else f.name

    private fun rowView(r: Row): View {
        val row = k.row().apply { setPadding(0, k.dp(8), 0, k.dp(8)) }
        val cb = checkBox(r.file in sel)
        boxes[r.file] = cb
        row.addView(cb)
        row.addView(k.chip(R.drawable.i_file, P.ACCENT, 36).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = k.dp(12) })
        val mid = k.col().apply { layoutParams = LinearLayout.LayoutParams(0, k.wrap, 1f).apply { marginStart = k.dp(12); marginEnd = k.dp(8) } }
        mid.addView(k.text(nameOf(r.file), 14f, P.TEXT).apply { isSingleLine = true; ellipsize = TextUtils.TruncateAt.MIDDLE })
        mid.addView(k.text(relDir(r.file), 11f, P.TEXT2).apply { isSingleLine = true; ellipsize = TextUtils.TruncateAt.MIDDLE })
        row.addView(mid)
        if (r.size > 0L) row.addView(k.text(Fmt.size(r.size), 13f, P.TEXT, true))
        row.isClickable = true
        row.setOnClickListener { toggle(r.file) }
        row.setOnLongClickListener {
            askIgnore(r)
            true
        }
        return row
    }

    private fun toggle(f: File) {
        if (busy) return
        if (f in sel) sel.remove(f) else sel.add(f)
        boxes[f]?.let { paintBox(it, f in sel) }
        updateBar()
    }

    private fun selectedBytes(): Long = rows.filter { it.file in sel }.sumOf { it.size }

    private fun updateBar() {
        if (sel.isEmpty()) {
            bar.visibility = View.GONE
            return
        }
        delBtn.label.text = getString(R.string.review_clean_fmt, sel.size, Fmt.size(selectedBytes()))
        bar.visibility = View.VISIBLE
    }

    // ---------------------------------------------------------------- Ignore

    private fun askIgnore(r: Row) {
        if (busy) return
        AlertDialog.Builder(this)
            .setTitle(R.string.ignore_title)
            .setMessage(getString(R.string.ignore_msg, nameOf(r.file)))
            .setPositiveButton(R.string.ignore_yes) { _, _ ->
                prefs.ignored = prefs.ignored + r.file.path
                rows.remove(r)
                sel.remove(r.file)
                ReviewStore.markDirty()
                Ui.toast(this, getString(R.string.ignore_done))
                render()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    // ---------------------------------------------------------------- Clean

    private fun askClean() {
        if (sel.isEmpty() || busy) return
        if (kind.safe) {
            doClean()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.confirm_title)
            .setMessage(getString(R.string.confirm_files_msg, sel.size, Fmt.size(selectedBytes())))
            .setPositiveButton(R.string.confirm_yes) { _, _ -> doClean() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun doClean() {
        busy = true
        bar.alpha = 0.5f
        val picked = rows.filter { it.file in sel }
        val items = picked.mapNotNull { it.found }
        val dirs = picked.filter { it.found == null }.map { it.file }
        Thread {
            val res = try {
                Engine.cleanItems(applicationContext, items, dirs)
            } catch (e: Throwable) {
                android.util.Log.e("LiteClean", "review clean failed", e)
                Outcome(0L, 0)
            }
            val gone = items.filter { !it.file.isDirectory && !it.file.exists() }.map { it.file.path }
            if (gone.isNotEmpty()) {
                try {
                    MediaScannerConnection.scanFile(applicationContext, gone.toTypedArray(), null, null)
                } catch (_: Exception) {
                }
            }
            ui.post {
                busy = false
                if (res.freed > 0L) prefs.saveLast(res.freed)
                ReviewStore.markDirty()
                Ui.toast(this, getString(R.string.review_done_fmt, Fmt.size(res.freed)))
                finish()
            }
        }.start()
    }

    companion object {
        const val EXTRA_KIND = "kind"
        const val EXTRA_TITLE = "title"
        private const val MAX_ROWS = 500
    }
}
