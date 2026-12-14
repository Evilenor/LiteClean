// Copyright (c) 2026 Evilenor. All rights reserved. See LICENSE.
package com.evilenor.clean

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context

/**
 * Daily auto-clean. Runs only while the phone is charging and idle, so it never competes with you.
 * Cleans the safe items only (cache, thumbnails, temporary files, logs, empty folders).
 */
class AutoCleanService : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        Thread {
            try {
                val r = Engine.quick(app)
                Prefs(app).saveLast(r.freed)
            } catch (_: Throwable) {
                // Never crash in the background; the next run will try again.
            }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        private const val JOB_ID = 7101

        /** Turns the schedule on or off. An already scheduled job is left alone so opening the app never resets its timer. */
        fun apply(ctx: Context, on: Boolean) {
            val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (!on) {
                js.cancel(JOB_ID)
                return
            }
            if (js.allPendingJobs.any { it.id == JOB_ID }) return
            val info = JobInfo.Builder(JOB_ID, ComponentName(ctx, AutoCleanService::class.java))
                .setPeriodic(12 * 3_600_000L)
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(true)
                .setPersisted(true)
                .build()
            js.schedule(info)
        }
    }
}
