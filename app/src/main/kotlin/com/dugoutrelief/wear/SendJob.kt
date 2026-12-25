package com.dugoutrelief.wear

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Sends what's left once the app is closed and there's a signal: the watch
 * freezes a closed app, so its own retries stop. If it fails, Android tries
 * again, waiting longer each time. It runs in the app's own process and uses
 * its one [WatchApp.mound], so nothing is sent out of order.
 */
class SendJob : JobService() {
    private var sending: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as WatchApp
        sending = app.scope.launch { jobFinished(params, !app.mound.sendAll()) }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        sending?.cancel()
        return true
    }

    companion object {
        private const val ID = 1

        fun schedule(context: Context) {
            val job =
                JobInfo
                    .Builder(ID, ComponentName(context, SendJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .build()
            context.getSystemService(JobScheduler::class.java).schedule(job)
        }

        fun cancel(context: Context) = context.getSystemService(JobScheduler::class.java).cancel(ID)
    }
}
