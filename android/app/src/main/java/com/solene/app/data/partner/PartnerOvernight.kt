package com.solene.app.data.partner

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context

/**
 * Both roles stay scheduled. The tracker sends, and the partner has to be listening
 * or the send has nowhere to land.
 */
fun overnightSchedule(paired: Boolean, enabled: Boolean, role: PartnerRole): Boolean = when (role) {
    PartnerRole.TRACKER, PartnerRole.PARTNER -> paired && enabled
}

data class OvernightBook(val running: Boolean = false)

fun onOvernightStart(book: OvernightBook): OvernightBook = book.copy(running = true)

/** The second value is true when a run was cut off and should be picked up again. */
fun onOvernightStop(book: OvernightBook): Pair<OvernightBook, Boolean> =
    OvernightBook(running = false) to book.running

fun onOvernightFinished(book: OvernightBook): OvernightBook = book.copy(running = false)

object PartnerOvernight {
    const val JOB_ID = 48151
    const val BUDGET_MS = 3 * 60 * 1000L

    /** JobScheduler's shortest period. The system may wait longer. */
    private const val PERIOD_MS = 15 * 60 * 1000L

    fun apply(context: Context, paired: Boolean, enabled: Boolean, role: PartnerRole) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (!overnightSchedule(paired, enabled, role)) {
            scheduler.cancel(JOB_ID)
            return
        }
        val info = JobInfo.Builder(JOB_ID, ComponentName(context, PartnerOvernightJob::class.java))
            .setRequiresCharging(true)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
            .setPersisted(true)
            .setPeriodic(PERIOD_MS)
            .build()
        val scheduled = runCatching { scheduler.schedule(info) }.getOrDefault(JobScheduler.RESULT_FAILURE)
        if (scheduled == JobScheduler.RESULT_FAILURE) {
            PartnerSyncLog.event(null, "Couldn't schedule overnight sync")
        }
    }
}
