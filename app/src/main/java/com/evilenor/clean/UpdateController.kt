// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.evilenor.clean.update.Updater
import java.io.File

/**
 * Finds, downloads and installs LiteClean updates from GitHub Releases, the same way LiteDocs and LiteQR do.
 * It holds no views: a screen listens to [onState] and draws the bar or the Settings row itself.
 *
 * Flow: a silent check when the screen opens (if "Check automatically" is on) -> the APK is fetched at once, checked
 * against its SHA-256 and kept in private storage -> the UI says "Install" and one tap hands it to Android.
 */
class UpdateController(private val act: Activity, private val onState: (State) -> Unit) {

    enum class Step { NONE, AVAILABLE, DOWNLOADING, READY, FAILED }

    class State(val step: Step, val info: Updater.Info? = null, val pct: Int = 0)

    private val ui = Handler(Looper.getMainLooper())
    private val prefs = Prefs(act)
    private val meta = act.getSharedPreferences("liteclean_update", Context.MODE_PRIVATE)

    private var info: Updater.Info? = null
    private var file: File? = null
    private var checking = false
    private var busy = false
    private var cancel = false
    private var retried = false
    private var pendingInstall = false
    private var gone = false

    var state: State = State(Step.NONE)
        private set

    private val silentCheck = Runnable { if (!gone && !act.isFinishing) check(false) }

    private fun emit(s: State) {
        state = s
        onState(s)
    }

    /** Call from onResume: shows what is already known, finishes a pending install, schedules the silent check. */
    fun resume() {
        gone = false
        try {
            Updater.cleanup(act)
        } catch (_: Throwable) {
        }
        if (!busy) Updater.loadPending(act)?.let { show(it) }
        val ready = file
        if (pendingInstall && ready != null && Updater.canInstall(act)) {
            pendingInstall = false
            install(ready)
        }
        ui.removeCallbacks(silentCheck)
        if (prefs.autoUpdate) ui.postDelayed(silentCheck, 1200)
    }

    /** Call from onPause: never check while the app is in the background. */
    fun pause() {
        ui.removeCallbacks(silentCheck)
    }

    fun destroy() {
        gone = true
        cancel = true
        ui.removeCallbacksAndMessages(null)
    }

    /** Looks for a newer release. Silent on open; tells the user the outcome when they asked ([manual]). */
    fun check(manual: Boolean) {
        if (busy || checking) return
        // Silent checks run at most every 10 minutes. A request is a few hundred bytes; a failed one does not count.
        if (!manual && System.currentTimeMillis() - meta.getLong("upd_check", 0L) < 10 * 60_000L) return
        checking = true
        Thread {
            var found: Updater.Info? = null
            var failed = false
            try {
                found = Updater.check(act)
            } catch (_: Throwable) {
                failed = true
            }
            if (!failed) {
                retried = false
                meta.edit().putLong("upd_check", System.currentTimeMillis()).apply()
                val f = found
                if (f != null) Updater.savePending(act, f) else Updater.clearPending(act)
            }
            val result = found
            ui.post {
                checking = false
                if (gone || act.isFinishing || busy) return@post
                if (failed && !manual && !retried) {
                    // Offline or a hiccup: one more try shortly instead of waiting for the next launch.
                    retried = true
                    ui.postDelayed(silentCheck, 30_000)
                }
                if (result != null) {
                    show(result)
                    if (file == null) download(result, autoInstall = false)
                } else if (!failed) {
                    info = null
                    file = null
                    emit(State(Step.NONE))
                }
                if (result == null && manual) {
                    Ui.toast(
                        act,
                        if (failed) act.getString(R.string.update_check_failed)
                        else act.getString(R.string.update_up_to_date, Updater.installedVersion(act)),
                    )
                }
            }
        }.start()
    }

    /** "Update" when it still has to be fetched, "Install" when the verified APK is already on the phone. */
    private fun show(i: Updater.Info) {
        if (info?.version != i.version || file == null) file = Updater.readyFile(act, i)
        info = i
        emit(State(if (file != null) Step.READY else Step.AVAILABLE, i))
    }

    /** The one button: install when ready, cancel while downloading, otherwise download and then install. */
    fun click() {
        val ready = file
        if (ready != null && ready.isFile) {
            install(ready)
            return
        }
        if (ready != null) {
            // The saved APK is gone (storage cleaned): fall back to "Update" and fetch it again.
            file = null
            info?.let { show(it) }
        }
        val i = info ?: return
        if (busy) {
            cancel = true
            return
        }
        download(i, autoInstall = true)
    }

    /** Release notes (Markdown) as plain, lightly cleaned text. */
    fun showWhatsNew() {
        val i = info ?: return
        if (i.notes.isEmpty()) return
        val text = i.notes.replace(Regex("(?m)^#+\\s*"), "").replace("**", "").replace("`", "")
            .replace(Regex("\\[([^\\]]+)\\]\\(([^)]+)\\)"), "$1")
        AlertDialog.Builder(act)
            .setTitle(act.getString(R.string.whats_new, i.version))
            .setMessage(text)
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun download(i: Updater.Info, autoInstall: Boolean) {
        // One download at a time for the whole app, even when two screens each have a controller.
        if (busy || running) return
        busy = true
        running = true
        cancel = false
        emit(State(Step.DOWNLOADING, i, 0))
        Thread {
            var out: File? = null
            try {
                // Two attempts: a flaky connection should not need a second tap.
                for (attempt in 0 until 2) {
                    try {
                        out = Updater.download(
                            act,
                            i,
                            { done, total ->
                                val pct = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
                                ui.post { if (!gone) emit(State(Step.DOWNLOADING, i, pct)) }
                            },
                            { gone || act.isFinishing || cancel },
                        )
                        break
                    } catch (t: Throwable) {
                        Log.w("LiteClean", "update download failed (attempt ${attempt + 1})", t)
                        if (gone || act.isFinishing || cancel) break
                        try {
                            Thread.sleep(1500)
                        } catch (_: InterruptedException) {
                            break
                        }
                    }
                }
            } finally {
                running = false
            }
            val done = out
            ui.post {
                busy = false
                if (gone || act.isFinishing) return@post
                if (done == null) {
                    // Silent background fetches stay quiet; a user-started one says it failed.
                    emit(State(if (cancel || !autoInstall) Step.AVAILABLE else Step.FAILED, i))
                } else {
                    file = done
                    emit(State(Step.READY, i))
                    if (autoInstall) install(done)
                }
                cancel = false
            }
        }.start()
    }

    private fun install(f: File) {
        if (!Updater.canInstall(act)) {
            // Android asks once, per app, for the right to install: send the user there; resume() carries on.
            pendingInstall = true
            Ui.toast(act, act.getString(R.string.update_allow))
            try {
                act.startActivity(Updater.unknownSourcesIntent(act))
            } catch (_: Exception) {
            }
            return
        }
        try {
            act.startActivity(Updater.installIntent(f))
        } catch (_: Exception) {
            Ui.toast(act, act.getString(R.string.update_install_failed))
        }
    }

    private companion object {
        /** True while any controller in the process is downloading. */
        @Volatile
        var running = false
    }
}
