package com.netquota.app.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.netquota.app.data.PrefsManager
import com.netquota.app.data.UserRole
import com.netquota.app.lan.AdminLanService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val prefs = PrefsManager(context)
        val session = prefs.loadSession()
        val cfg = prefs.loadConfig()
        when (session.role) {
            UserRole.ADMIN -> {
                AdminLanService.loadPersistedMembers(context)
                AdminLanService.start(context)
            }
            UserRole.MEMBER -> {
                MemberWatcherService.start(context)
                QuotaRenewalScheduler.scheduleNext(context, cfg.cycle, cfg.resetHour)
            }
            UserRole.NONE -> Unit
        }
        QuotaWatchdogWorker.enqueue(context)
    }
}
