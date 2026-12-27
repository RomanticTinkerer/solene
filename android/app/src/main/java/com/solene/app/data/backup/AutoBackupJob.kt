package com.solene.app.data.backup

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.solene.app.data.datastore.dataReadable
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** Wakes up once a day while automatic backup is on. [AutoBackup] decides if there's something to do. */
class AutoBackupJob : JobService() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Entry {
        fun autoBackup(): AutoBackup
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartJob(params: JobParameters): Boolean {
        val autoBackup = EntryPointAccessors.fromApplication(applicationContext, Entry::class.java).autoBackup()
        scope.launch {
            // Never a backup from an app that can't read its data. The next daily run tries again.
            if (applicationContext.dataReadable()) runCatching { autoBackup.run() }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val JOB_ID = 48152

        fun apply(context: Context, on: Boolean) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (!on) {
                scheduler.cancel(JOB_ID)
            } else if (scheduler.getPendingJob(JOB_ID) == null) {
                scheduler.schedule(
                    JobInfo.Builder(JOB_ID, ComponentName(context, AutoBackupJob::class.java))
                        .setPersisted(true)
                        .setPeriodic(TimeUnit.DAYS.toMillis(1))
                        .build(),
                )
            }
        }
    }
}
