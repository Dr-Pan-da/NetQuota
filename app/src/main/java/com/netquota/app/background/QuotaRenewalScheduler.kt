package com.netquota.app.background

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.netquota.app.data.QuotaCycle
import java.util.Calendar

object QuotaRenewalScheduler {

    private const val REQ_CODE = 4401

    fun scheduleNext(context: Context, cycle: QuotaCycle, resetHour: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, QuotaRenewalReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, resetHour.coerceIn(0, 23))
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            when (cycle) {
                QuotaCycle.DAILY -> {
                    if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
                }
                QuotaCycle.WEEKLY -> {
                    add(Calendar.DAY_OF_YEAR, 7)
                }
                QuotaCycle.MONTHLY -> {
                    add(Calendar.MONTH, 1)
                }
            }
        }

        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
    }
}
