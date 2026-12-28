package org.chromium.chrome.browser.verve.update

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class VerveUpdateJobService : JobService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var runningJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        runningJob = serviceScope.launch {
            val result = VerveUpdateRepository(applicationContext).fetchAvailableUpdate()
            val needsRetry = result.fold(
                onSuccess = { manifest ->
                    if (manifest != null) {
                        VerveUpdateNotificationHelper.showUpdateAvailableNotification(
                            applicationContext,
                            manifest,
                        )
                    } else {
                        VerveUpdateNotificationHelper.cancelUpdateNotification(applicationContext)
                    }
                    false
                },
                onFailure = { true },
            )
            jobFinished(params, needsRetry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        runningJob?.cancel()
        return true
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val JOB_ID = 40920
        private const val INTERVAL_MS = 2L * 60L * 60L * 1000L // 2 hours

        @JvmStatic
        fun schedule(context: Context) {
            val app = context.applicationContext
            val scheduler = app.getSystemService(JobScheduler::class.java) ?: return
            if (scheduler.getPendingJob(JOB_ID) != null) return

            val component = ComponentName(app, VerveUpdateJobService::class.java)
            val info = JobInfo.Builder(JOB_ID, component)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(INTERVAL_MS)
                .build()
            scheduler.schedule(info)
        }
    }
}