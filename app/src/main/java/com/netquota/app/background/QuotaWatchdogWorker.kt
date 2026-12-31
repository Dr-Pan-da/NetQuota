package com.netquota.app.background

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.netquota.app.data.PrefsManager
import com.netquota.app.data.UserRole
import com.netquota.app.lan.AdminLanService
import java.util.concurrent.TimeUnit

class QuotaWatchdogWorker(
    context: Context,
    params: WorkerParameters
) : Worker(context, params) {

    override fun doWork(): Result {
        val session = PrefsManager(applicationContext).loadSession()
        when (session.role) {
            UserRole.ADMIN -> AdminLanService.start(applicationContext)
            UserRole.MEMBER -> MemberWatcherService.start(applicationContext)
            UserRole.NONE -> Unit
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "netquota_watchdog"

        fun enqueue(context: Context) {
            val req = PeriodicWorkRequestBuilder<QuotaWatchdogWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }
    }
}
