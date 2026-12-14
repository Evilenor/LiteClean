// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.Activity
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.media.MediaScannerConnection
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.util.Date

/** Two finders in one screen: the biggest files, and files that exist more than once. You pick what goes. */
class FilesActivity : Activity() {
    private lateinit var k: Kit
    private val ui = Handler(Looper.getMainLooper())
    private val root: File = Environment.getExternalStorageDirectory()

    private var tab = 0
    private var minMb = 50

    private lateinit var tabBig: TextView
    private lateinit var tabDup: TextView
    private lateinit var minRow: LinearLayout
    private lateinit var hintTxt: TextView
    private lateinit var status: LinearLayout
    private lateinit var statusTxt: TextView
    private lateinit var accessCard: View
    private lateinit var summaryTxt: TextView
    private lateinit var listBox: LinearLayout
    private lateinit var bar: LinearLayout
    private lateinit var delBtn: PillButton

    private var big: List<BigFile> = emptyList()
    private var dups: List<DupGroup> = emptyList()
    private val sel = HashSet<File>()
    private val sizeOf = HashMap<File, Long>()
    private val groupOf = HashMap<File, DupGroup>()
    private val boxes = HashMap<File, FrameLayout>()

    @Volatile
    private var scanId = 0
    private var hadAccess = false
    private var autoPick = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        k = Kit(this)
        tab = intent.getIntExtra("tab", 0).coerceIn(0, 1)
        Ui.edgeToEdge(this)
        setContentView(build())
        paintTabs()
    }

    override fun onResume() {
        super.onResume()
        if (!hadAccess || Fs.hasFileAccess(this) != hadAccess) scan()
    }

    override fun onDestroy() {
        scanId++
        super.onDestroy()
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
        col.addView(k.topBar(getString(R.string.files_title)) { finish() })

        val seg = k.row().apply {
            background = k.round(P.SURFACE, 16f, 1, P.a(P.WHITE, 0x10))
            setPadding(k.dp(4), k.dp(4), k.dp(4), k.dp(4))
        }
        tabBig = segText(getString(R.string.tab_big)) { setTab(0) }
        tabDup = segText(getString(R.string.tab_dups)) { setTab(1) }
        seg.addView(tabBig, LinearLayout.LayoutParams(0, k.dp(40), 1f))
        seg.addView(tabDup, LinearLayout.LayoutParams(0, k.dp(40), 1f))
        col.addView(seg, LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(16) })

        minRow = k.row().apply { setPadding(0, k.dp(14), 0, 0) }
        for (mb in intArrayOf(20, 50, 100, 500)) {
            val c = k.text(getString(R.string.min_fmt, mb), 13f, P.TEXT2, true).apply {
                setPadding(k.dp(14), k.dp(8), k.dp(14), k.dp(8))
                tag = mb
                isClickable = true
                setOnClickListener { setMin(mb) }
            }
            minRow.addView(c, LinearLayout.LayoutParams(k.wrap, k.wrap).apply { marginEnd = k.dp(8) })
        }
        col.addView(minRow)

        hintTxt = k.text("", 13f, P.TEXT2).apply { setPadding(0, k.dp(12), 0, 0) }
        col.addView(hintTxt)

        status = k.row().apply {
            gravity = Gravity.CENTER
            setPadding(0, k.dp(40), 0, 0)
        }
        status.addView(
            ProgressBar(this).apply { indeterminateTintList = ColorStateList.valueOf(P.ACCENT) },
            LinearLayout.LayoutParams(k.dp(24), k.dp(24)),
        )
        statusTxt = k.text("", 14f, P.TEXT2).apply { setPadding(k.dp(12), 0, 0, 0) }
        status.addView(statusTxt)
        status.visibility = View.GONE
        col.addView(status, LinearLayout.LayoutParams(k.match, k.wrap))

        val ac = k.card()
        ac.background = k.round(P.a(P.AMBER, 0x22), 20f, 1, P.a(P.AMBER, 0x55))
        ac.visibility = View.GONE
        ac.addView(k.text(getString(R.string.access_title), 15f, P.AMBER, true))
        ac.addView(k.text(getString(R.string.access_msg), 13f, P.TEXT2).apply { setPadding(0, k.dp(4), 0, k.dp(10)) })
        ac.addView(k.pill(getString(R.string.allow), 0, true) { Fs.requestAccess(this) }, LinearLayout.LayoutParams(k.match, k.dp(48)))
        accessCard = ac
        col.addView(ac)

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
        delBtn = k.pill("", 0, true) { askDelete() }
        delBtn.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(P.PINK, P.DANGER)).apply { cornerRadius = k.dp(16).toFloat() }
        delBtn.label.setTextColor(P.WHITE)
        bar.addView(delBtn, LinearLayout.LayoutParams(k.match, k.dp(52)))
        frame.addView(bar, FrameLayout.LayoutParams(k.match, k.wrap, Gravity.BOTTOM))

        Ui.padForBars(frame)
        return frame
    }

    private fun segText(label: String, onClick: () -> Unit): TextView = k.text(label, 14f, P.TEXT2, true).apply {
        gravity = Gravity.CENTER
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun paintTabs() {
        for ((v, on) in listOf(tabBig to (tab == 0), tabDup to (tab == 1))) {
            v.background = if (on) k.round(P.a(P.ACCENT, 0x30), 12f) else null
            v.setTextColor(if (on) P.ACCENT else P.TEXT2)
        }
        minRow.visibility = if (tab == 0) View.VISIBLE else View.GONE
        for (i in 0 until minRow.childCount) {
            val c = minRow.getChildAt(i) as TextView
            val on = c.tag == minMb
            c.background = k.round(if (on) P.a(P.ACCENT, 0x30) else P.SURFACE, 14f, 1, if (on) P.ACCENT else P.a(P.WHITE, 0x10))
            c.setTextColor(if (on) P.ACCENT else P.TEXT2)
        }
        hintTxt.text = getString(if (tab == 0) R.string.big_hint else R.string.dup_hint)
    }

    private fun setTab(t: Int) {
        if (t == tab) return
        tab = t
        paintTabs()
        scan()
    }

    private fun setMin(mb: Int) {
        if (mb == minMb) return
        minMb = mb
        paintTabs()
        scan()
    }

    // ---------------------------------------------------------------- Scan

    private fun scan() {
        val id = ++scanId
        sel.clear()
        boxes.clear()
        updateBar()
        listBox.removeAllViews()
        summaryTxt.text = ""
        hadAccess = Fs.hasFileAccess(this)
        accessCard.visibility = if (hadAccess) View.GONE else View.VISIBLE
        if (!hadAccess) {
            status.visibility = View.GONE
            return
        }
        status.visibility = View.VISIBLE
        statusTxt.text = getString(R.string.scanning)
        val t = tab
        val min = minMb * 1024L * 1024L
        Thread {
            val cancel = { id != scanId }
            val prog: (Int) -> Unit = { n ->
                ui.post { if (id == scanId) statusTxt.text = getString(R.string.files_scanning_fmt, n) }
            }
            try {
                if (t == 0) {
                    val r = Files.big(root, min, 300, cancel, prog)
                    ui.post { if (id == scanId) { big = r; render() } }
                } else {
                    val r = Files.duplicates(root, 512L * 1024L, 150, cancel, prog)
                    ui.post { if (id == scanId) { dups = r; autoPick = true; render() } }
                }
            } catch (_: Throwable) {
                ui.post { if (id == scanId) { big = emptyList(); dups = emptyList(); render() } }
            }
        }.start()
    }

    // ---------------------------------------------------------------- List

    private fun render() {
        status.visibility = View.GONE
        listBox.removeAllViews()
        boxes.clear()
        sizeOf.clear()
        groupOf.clear()
        if (tab == 0) {
            summaryTxt.text = if (big.isEmpty()) "" else getString(R.string.big_summary_fmt, big.size, Fmt.size(big.sumOf { it.size }))
            if (big.isEmpty()) emptyNote() else {
                val card = k.card()
                for (b in big) {
                    sizeOf[b.file] = b.size
                    card.addView(fileRow(b.file, b.size, b.modified, b.type, false))
                }
                listBox.addView(card)
            }
        } else {
            summaryTxt.text = if (dups.isEmpty()) "" else getString(R.string.dup_summary_fmt, dups.size, Fmt.size(dups.sumOf { it.wasted }))
            if (dups.isEmpty()) emptyNote() else {
                if (autoPick) {
                    autoPick = false
                    for (g in dups) sel.addAll(g.files.drop(1))
                }
                for (g in dups) {
                    val card = k.card()
                    val head = k.row()
                    head.addView(k.chip(R.drawable.i_copy, P.VIOLET, 36))
                    val ht = k.col().apply { layoutParams = LinearLayout.LayoutParams(0, k.wrap, 1f).apply { marginStart = k.dp(12) } }
                    ht.addView(k.text(g.files[0].name, 15f, P.TEXT, true).apply { isSingleLine = true; ellipsize = TextUtils.TruncateAt.MIDDLE })
                    ht.addView(k.text(getString(R.string.dup_group_fmt, g.files.size, Fmt.size(g.size)), 12f, P.TEXT2))
                    head.addView(ht)
                    head.addView(k.text(Fmt.size(g.wasted), 14f, P.VIOLET, true))
                    card.addView(head)
                    for ((i, f) in g.files.withIndex()) {
                        sizeOf[f] = g.size
                        groupOf[f] = g
                        card.addView(fileRow(f, g.size, f.lastModified(), Rules.fileType(f.name), true, i == 0))
                    }
                    listBox.addView(card)
                }
            }
        }
        updateBar()
    }

    private fun emptyNote() {
        listBox.addView(k.text(getString(R.string.files_none), 14f, P.TEXT2).apply {
            gravity = Gravity.CENTER
            setPadding(0, k.dp(32), 0, 0)
        }, LinearLayout.LayoutParams(k.match, k.wrap))
    }

    private fun typeIcon(t: FileType): Pair<Int, Int> = when (t) {
        FileType.VIDEO -> R.drawable.i_movie to P.VIOLET
        FileType.IMAGE -> R.drawable.i_image to P.PINK
        FileType.AUDIO -> R.drawable.i_music to P.AMBER
        FileType.APK -> R.drawable.i_android to P.GREEN
        FileType.ARCHIVE -> R.drawable.i_file to P.ORANGE
        FileType.DOC -> R.drawable.i_log to P.BLUE
        FileType.OTHER -> R.drawable.i_file to P.TEXT2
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
        val p = f.parentFile?.path ?: return "/"
        val base = root.path
        return if (p.startsWith(base)) p.removePrefix(base).trimStart('/').ifEmpty { "/" } else p
    }

    private fun fileRow(f: File, size: Long, modified: Long, type: FileType, dup: Boolean, keep: Boolean = false): View {
        val row = k.row().apply { setPadding(0, k.dp(8), 0, k.dp(8)) }
        val cb = checkBox(f in sel)
        boxes[f] = cb
        row.addView(cb)
        val (res, color) = typeIcon(type)
        row.addView(k.chip(res, color, 36).apply { (layoutParams as LinearLayout.LayoutParams).marginStart = k.dp(12) })
        val mid = k.col().apply { layoutParams = LinearLayout.LayoutParams(0, k.wrap, 1f).apply { marginStart = k.dp(12); marginEnd = k.dp(8) } }
        mid.addView(k.text(f.name, 14f, P.TEXT).apply { isSingleLine = true; ellipsize = TextUtils.TruncateAt.MIDDLE })
        val date = DateFormat.getMediumDateFormat(this).format(Date(modified))
        val sub = (if (keep) getString(R.string.dup_keep) + " · " else "") + relDir(f) + " · " + date
        mid.addView(k.text(sub, 11f, if (keep) P.GREEN else P.TEXT2).apply { isSingleLine = true; ellipsize = TextUtils.TruncateAt.MIDDLE })
        row.addView(mid)
        if (!dup) row.addView(k.text(Fmt.size(size), 13f, P.TEXT, true))
        row.isClickable = true
        row.setOnClickListener { toggle(f) }
        return row
    }

    private fun toggle(f: File) {
        if (f in sel) {
            sel.remove(f)
        } else {
            val g = groupOf[f]
            // Never let every copy of a file be ticked: one has to stay.
            if (g != null && g.files.count { it in sel } >= g.files.size - 1) {
                Ui.toast(this, getString(R.string.keep_one))
                return
            }
            sel.add(f)
        }
        boxes[f]?.let { paintBox(it, f in sel) }
        updateBar()
    }

    private fun updateBar() {
        if (sel.isEmpty()) {
            bar.visibility = View.GONE
            return
        }
        val bytes = sel.sumOf { sizeOf[it] ?: 0L }
        delBtn.label.text = getString(R.string.delete_fmt, sel.size, Fmt.size(bytes))
        bar.visibility = View.VISIBLE
    }

    // ---------------------------------------------------------------- Delete

    private fun askDelete() {
        if (sel.isEmpty()) return
        val bytes = sel.sumOf { sizeOf[it] ?: 0L }
        AlertDialog.Builder(this)
            .setTitle(R.string.confirm_title)
            .setMessage(getString(R.string.confirm_files_msg, sel.size, Fmt.size(bytes)))
            .setPositiveButton(R.string.confirm_yes) { _, _ -> doDelete() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun doDelete() {
        val targets = ArrayList(sel)
        bar.alpha = 0.5f
        Thread {
            var freed = 0L
            val gone = ArrayList<String>()
            for (f in targets) {
                val len = f.length()
                if (f.delete()) {
                    freed += len
                    gone.add(f.path)
                }
            }
            if (gone.isNotEmpty()) {
                try {
                    MediaScannerConnection.scanFile(applicationContext, gone.toTypedArray(), null, null)
                } catch (_: Exception) {
                }
            }
            ui.post {
                bar.alpha = 1f
                Ui.toast(this, getString(R.string.freed_fmt, Fmt.size(freed)))
                val deleted = gone.toHashSet()
                sel.removeAll { it.path in deleted }
                big = big.filter { it.file.path !in deleted }
                dups = dups.mapNotNull { g ->
                    val left = g.files.filter { it.path !in deleted }
                    if (left.size >= 2) DupGroup(g.size, left) else null
                }
                render()
            }
        }.start()
    }
}
