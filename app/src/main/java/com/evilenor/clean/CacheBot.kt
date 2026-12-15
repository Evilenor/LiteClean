// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView
import java.util.ArrayDeque

/**
 * Auto-clean for app caches. Android only lets the user clear an app's cache from that app's page in
 * Settings, one app at a time. With the user's consent (the Accessibility switch), [CacheClearService]
 * does those taps in the same order a person would: App info > Storage > Clear cache, app after app.
 *
 * Guard rails: it only ever looks at the Settings app, it only presses a button whose text is exactly
 * Settings' own "Clear cache" label (never "Clear data"), and it gives up after three apps in a row that
 * do not behave as expected, so an unfamiliar Settings screen is left alone.
 */
object CacheBot {
    const val SETTINGS = "com.android.settings"
    const val TAG = "LiteClean"

    /** An app with less cache than this is not worth the few seconds each one takes. */
    const val MIN_APP = 1L * 1024 * 1024

    enum class Why { DONE, STOPPED, UNSUPPORTED }

    class Result(val cleaned: Int, val skipped: Int, val failed: Int, val why: Why)

    /** What the last run did. The home screen reads it once, when LiteClean comes back to the front. */
    @Volatile
    var result: Result? = null

    @Volatile
    var running = false

    /** The screen that started the run; it is brought back to the front when the run ends. */
    @Volatile
    var returnTo: Class<out Activity> = MainActivity::class.java

    /**
     * Set while the set-up screen waits for the user to switch the service on in Accessibility. The moment the
     * service connects it brings that screen back to the front, so nobody has to find their way back.
     */
    @Volatile
    var afterEnable: Class<out Activity>? = null

    fun supported(): Boolean = Build.VERSION.SDK_INT >= 26

    /** True when the user has switched the service on in Accessibility settings. */
    fun enabled(ctx: Context): Boolean {
        if (!supported()) return false
        val flat = try {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        } catch (_: Exception) {
            null
        } ?: return false
        val me = ComponentName(ctx, CacheClearService::class.java)
        return flat.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    /** Switched on and alive, so a run can start right now. */
    fun ready(ctx: Context): Boolean = enabled(ctx) && CacheClearService.inst != null

    fun openSettings(a: Activity) {
        try {
            a.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (e: Exception) {
            Log.w(TAG, "accessibility settings unavailable: $e")
        }
    }

    /** Starts a run over [pkgs]. False when the service is not alive or the list is empty. [back] is the screen shown at the end. */
    fun start(pkgs: List<String>, back: Class<out Activity> = MainActivity::class.java): Boolean {
        val s = CacheClearService.inst ?: return false
        if (pkgs.isEmpty()) return false
        result = null
        returnTo = back
        return s.begin(pkgs)
    }

    fun take(): Result? {
        val r = result
        result = null
        return r
    }

    /**
     * Asks how to clear app caches when Auto-clean is not on yet. Nothing is switched on without a tap here.
     * With [allowSystem] false (some apps are unticked) Android's own cleaner is not offered, because it cannot skip apps.
     */
    fun offer(a: Activity, bytes: Long, allowSystem: Boolean, onBot: () -> Unit, onSystem: () -> Unit, onSkip: () -> Unit) {
        val b = AlertDialog.Builder(a)
            .setTitle(R.string.ac_enable_title)
            .setMessage(a.getString(if (allowSystem) R.string.ac_enable_msg else R.string.ac_enable_msg_sel, Fmt.size(bytes)))
            .setPositiveButton(R.string.ac_enable_go) { _, _ -> onBot() }
            .setNegativeButton(R.string.cancel) { _, _ -> onSkip() }
            .setOnCancelListener { onSkip() }
        if (allowSystem) b.setNeutralButton(R.string.ac_use_system) { _, _ -> onSystem() }
        b.show()
    }
}

class CacheClearService : AccessibilityService() {

    companion object {
        @Volatile
        var inst: CacheClearService? = null

        private const val TITLE_ID = "android:id/title"
        private const val CLEAR_ID = "com.android.settings:id/button2"
        private const val PAGE_MS = 7000L
        private const val NOTHING_MS = 2600L
        private const val MAX_RUN_MS = 12L * 60 * 1000
    }

    private enum class St { IDLE, OPEN, STORAGE, CLEARED }

    private val h = Handler(Looper.getMainLooper())
    private var queue: List<String> = emptyList()
    private var i = 0
    private var st = St.IDLE
    private var at = 0L
    private var lastScroll = 0L
    private var lastRetry = 0L
    private var deadline = 0L
    private var cleaned = 0
    private var skipped = 0
    private var failed = 0
    private var streak = 0
    private var why = CacheBot.Why.DONE
    private var storage: List<String> = emptyList()
    private var clear: List<String> = emptyList()

    private var overlay: View? = null
    private var countTxt: TextView? = null
    private var nameTxt: TextView? = null
    private var barDone: View? = null
    private var barLeft: View? = null

    private val tick = object : Runnable {
        override fun run() {
            if (st == St.IDLE) return
            try {
                step()
            } catch (e: Exception) {
                Log.w(CacheBot.TAG, "bot step failed: $e")
                fail("exception")
            }
            if (st != St.IDLE) h.postDelayed(this, 250)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        inst = this
        Log.i(CacheBot.TAG, "auto-clean service connected")
        CacheBot.afterEnable?.let { screen ->
            CacheBot.afterEnable = null
            try {
                startActivity(
                    Intent(this, screen)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )
            } catch (e: Exception) {
                Log.w(CacheBot.TAG, "cannot return to LiteClean: $e")
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Driven by a timer instead; the events only keep the service attached to the Settings app.
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        if (st != St.IDLE) {
            why = CacheBot.Why.STOPPED
            finish(openHome = false)
        }
        inst = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        inst = null
        h.removeCallbacksAndMessages(null)
        removeOverlay()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ Run

    fun begin(pkgs: List<String>): Boolean {
        if (st != St.IDLE) return false
        Theme.load(this)
        storage = settingsStrings(listOf("storage_settings", "storage_label", "storage_settings_2"), "Storage")
        clear = settingsStrings(listOf("clear_cache_btn_text"), "Clear cache")
        Log.i(CacheBot.TAG, "auto-clean: ${pkgs.size} apps, storage=$storage clear=$clear")
        queue = pkgs
        i = 0
        cleaned = 0
        skipped = 0
        failed = 0
        streak = 0
        why = CacheBot.Why.DONE
        deadline = SystemClock.uptimeMillis() + MAX_RUN_MS
        CacheBot.running = true
        showOverlay()
        open()
        h.postDelayed(tick, 400)
        return true
    }

    private fun open() {
        val pkg = queue[i]
        updateOverlay(pkg)
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        try {
            startActivity(intent)
            go(St.OPEN)
        } catch (e: Exception) {
            Log.w(CacheBot.TAG, "cannot open $pkg: $e")
            fail("open")
        }
    }

    private fun go(next: St) {
        st = next
        at = SystemClock.uptimeMillis()
    }

    private fun next() {
        i++
        if (i >= queue.size) finish(openHome = true) else open()
    }

    private fun fail(reason: String) {
        failed++
        streak++
        Log.w(CacheBot.TAG, "auto-clean skipped ${queue.getOrNull(i)}: $reason (streak $streak)")
        if (streak >= 3) {
            why = CacheBot.Why.UNSUPPORTED
            finish(openHome = true)
        } else {
            next()
        }
    }

    private fun step() {
        val now = SystemClock.uptimeMillis()
        if (now > deadline) {
            why = CacheBot.Why.STOPPED
            finish(openHome = true)
            return
        }
        when (st) {
            St.OPEN -> {
                val root = settingsRoot()
                val row = root?.let { findStorage(it) }
                if (row != null && clickUp(row)) {
                    go(St.STORAGE)
                    return
                }
                if (root != null && now - at > 1800 && now - lastScroll > 900) {
                    scroll(root)
                    lastScroll = now
                }
                if (now - at > PAGE_MS) fail("storage row not found")
            }

            St.STORAGE -> {
                val root = settingsRoot()
                val btn = root?.let { findClear(it) }
                if (btn != null) {
                    if (btn.isEnabled) {
                        if (btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                            cleaned++
                            streak = 0
                            go(St.CLEARED)
                            return
                        }
                    } else if (now - at > NOTHING_MS) {
                        // The button stays dim when this app has no cache at all.
                        skipped++
                        streak = 0
                        go(St.CLEARED)
                        return
                    }
                } else if (root != null && now - at > 2500 && now - lastRetry > 2000) {
                    // Still on the app page: the first tap on Storage was lost.
                    findStorage(root)?.let { clickUp(it) }
                    lastRetry = now
                }
                if (now - at > PAGE_MS) fail("clear cache button not found")
            }

            St.CLEARED -> if (now - at > 600) next()
            St.IDLE -> {}
        }
    }

    private fun finish(openHome: Boolean) {
        h.removeCallbacks(tick)
        st = St.IDLE
        removeOverlay()
        CacheBot.result = CacheBot.Result(cleaned, skipped, failed, why)
        CacheBot.running = false
        Log.i(CacheBot.TAG, "auto-clean finished: cleaned=$cleaned skipped=$skipped failed=$failed why=$why")
        if (openHome) {
            try {
                startActivity(
                    Intent(this, CacheBot.returnTo)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )
            } catch (e: Exception) {
                Log.w(CacheBot.TAG, "cannot return to LiteClean: $e")
            }
        }
    }

    // ------------------------------------------------------------------ Reading Settings

    /** The Settings window, or null. Nothing from any other app is ever read. */
    private fun settingsRoot(): AccessibilityNodeInfo? {
        val r = rootInActiveWindow ?: return null
        return if (r.packageName?.toString() == CacheBot.SETTINGS) r else null
    }

    private fun same(a: String, b: String): Boolean = a.trim().equals(b.trim(), ignoreCase = true)

    private fun findStorage(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val list = root.findAccessibilityNodeInfosByViewId(TITLE_ID) ?: return null
        for (n in list) {
            val t = n.text?.toString() ?: continue
            if (storage.any { same(it, t) }) return n
        }
        return null
    }

    /** Only a button whose text is exactly Settings' "Clear cache" counts; "Clear data" can never match. */
    private fun isClear(n: AccessibilityNodeInfo): Boolean {
        val t = n.text?.toString() ?: return false
        return clear.any { same(it, t) } && n.isClickable
    }

    private fun findClear(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        root.findAccessibilityNodeInfosByViewId(CLEAR_ID)?.forEach { if (isClear(it)) return it }
        for (label in clear) {
            root.findAccessibilityNodeInfosByText(label)?.forEach { if (isClear(it)) return it }
        }
        return null
    }

    private fun clickUp(n: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = n
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur.isClickable && cur.isEnabled) return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            cur = cur.parent
            depth++
        }
        return false
    }

    private fun scroll(root: AccessibilityNodeInfo): Boolean {
        val q = ArrayDeque<AccessibilityNodeInfo>()
        q.add(root)
        var seen = 0
        while (q.isNotEmpty() && seen < 80) {
            val n = q.poll() ?: break
            seen++
            if (n.isScrollable && n.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return true
            for (c in 0 until n.childCount) n.getChild(c)?.let { q.add(it) }
        }
        return false
    }

    /** Settings' own wording for this phone's language, with an English fallback. */
    private fun settingsStrings(names: List<String>, fallback: String): List<String> {
        val out = LinkedHashSet<String>()
        out.add(fallback)
        try {
            val res = packageManager.getResourcesForApplication(CacheBot.SETTINGS)
            for (n in names) {
                val id = res.getIdentifier(n, "string", CacheBot.SETTINGS)
                if (id != 0) out.add(res.getString(id).trim())
            }
        } catch (e: Exception) {
            Log.w(CacheBot.TAG, "settings strings unavailable: $e")
        }
        return out.toList()
    }

    // ------------------------------------------------------------------ Progress screen

    private fun showOverlay() {
        if (Build.VERSION.SDK_INT < 22) return
        val k = Kit(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(P.BG)
            setPadding(k.dp(28), k.dp(64), k.dp(28), k.dp(40))
            isClickable = true
        }
        root.addView(
            k.text("LITECLEAN", 13f, P.ACCENT, true).apply { letterSpacing = 0.18f },
            LinearLayout.LayoutParams(k.wrap, k.wrap).apply { gravity = Gravity.CENTER_HORIZONTAL },
        )
        val mid = k.col().apply { gravity = Gravity.CENTER }
        countTxt = k.text("0 / ${queue.size}", 54f, P.TEXT, true).apply { typeface = Noir.numberFace() }
        mid.addView(countTxt, LinearLayout.LayoutParams(k.wrap, k.wrap))
        mid.addView(
            k.text(getString(R.string.ac_overlay_title), 20f, P.TEXT, true),
            LinearLayout.LayoutParams(k.wrap, k.wrap).apply { topMargin = k.dp(12) },
        )
        nameTxt = k.text("", 15f, P.TEXT2).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
        }
        mid.addView(nameTxt, LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(8) })
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        barDone = View(this).apply { background = k.round(P.ACCENT, 3f) }
        barLeft = View(this).apply { background = k.round(P.OUTLINE, 3f) }
        bar.addView(barDone, LinearLayout.LayoutParams(0, k.dp(6), 0f))
        bar.addView(barLeft, LinearLayout.LayoutParams(0, k.dp(6), 1f))
        mid.addView(bar, LinearLayout.LayoutParams(k.match, k.dp(6)).apply { topMargin = k.dp(28) })
        mid.addView(
            k.text(getString(R.string.ac_overlay_sub), 13f, P.TEXT3).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(k.match, k.wrap).apply { topMargin = k.dp(22) },
        )
        root.addView(mid, LinearLayout.LayoutParams(k.match, 0, 1f))
        root.addView(
            k.pill(getString(R.string.ac_stop), 0, false) {
                why = CacheBot.Why.STOPPED
                finish(openHome = true)
            },
            LinearLayout.LayoutParams(k.match, k.dp(52)),
        )
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.OPAQUE,
        )
        try {
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).addView(root, lp)
            overlay = root
        } catch (e: Exception) {
            Log.w(CacheBot.TAG, "progress screen unavailable: $e")
        }
    }

    private fun updateOverlay(pkg: String) {
        val label = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) {
            pkg
        }
        countTxt?.text = "$i / ${queue.size}"
        nameTxt?.text = label
        (barDone?.layoutParams as? LinearLayout.LayoutParams)?.weight = i.toFloat()
        (barLeft?.layoutParams as? LinearLayout.LayoutParams)?.weight = (queue.size - i).toFloat().coerceAtLeast(0.01f)
        barDone?.requestLayout()
        barLeft?.requestLayout()
    }

    private fun removeOverlay() {
        val v = overlay ?: return
        overlay = null
        try {
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v)
        } catch (_: Exception) {
        }
    }
}
