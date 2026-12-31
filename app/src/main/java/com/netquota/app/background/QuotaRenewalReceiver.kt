package com.netquota.app.background

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.netquota.app.data.PrefsManager
import com.netquota.app.vpn.QuotaVpnService

class QuotaRenewalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val prefs = PrefsManager(context)
        prefs.resetBaselineNow()
        val cfg = prefs.loadConfig()
        QuotaVpnService.stop(context)
        QuotaRenewalScheduler.scheduleNext(context, cfg.cycle, cfg.resetHour)
    }
}
