package com.solene.app.data.partner

import android.app.job.JobParameters
import android.app.job.JobService
import com.solene.app.data.datastore.dataReadable
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Runs while the phone is charging on unmetered Wi-Fi. No notification, no foreground service.
 * Losing the charger or Wi-Fi stops the run and asks for another one.
 */
class PartnerOvernightJob : JobService() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Entry {
        fun partnerSync(): PartnerSync
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val gate = Any()
    private var book = OvernightBook()
    private var reported = false
    private var run: kotlinx.coroutines.Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        synchronized(gate) {
            book = onOvernightStart(book)
            reported = false
        }
        val sync = EntryPointAccessors.fromApplication(applicationContext, Entry::class.java).partnerSync()
        run = scope.launch {
            val cancelled = try {
                // Nothing to send or keep while the data can't be opened. Counts as a finished run.
                if (applicationContext.dataReadable()) sync.catchUp(PartnerOvernight.BUDGET_MS)
                false
            } catch (_: CancellationException) {
                true
            } catch (e: Exception) {
                PartnerSyncLog.event(null, "Overnight sync stopped: ${e.javaClass.simpleName}")
                false
            }
            if (cancelled) return@launch
            val finish = synchronized(gate) {
                if (reported) {
                    false
                } else {
                    reported = true
                    book = onOvernightFinished(book)
                    true
                }
            }
            if (finish) jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        val reschedule = synchronized(gate) {
            val (next, again) = onOvernightStop(book)
            book = next
            if (reported) {
                false
            } else {
                reported = true
                again
            }
        }
        run?.cancel()
        return reschedule
    }

    override fun onDestroy() {
        run?.cancel()
        scope.cancel()
        super.onDestroy()
    }
}
