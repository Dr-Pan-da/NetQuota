package com.netquota.app.network

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Process
import com.netquota.app.data.AppUsageItem

object UsageTracker {

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isOnWifi(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun getWifiUsageBytes(context: Context, startTimeMs: Long, endTimeMs: Long = System.currentTimeMillis()): Long {
        if (!hasUsageStatsPermission(context) || endTimeMs <= startTimeMs) return 0L
        return runCatching {
            val nsm = context.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
            val bucket = nsm.querySummaryForDevice(
                ConnectivityManager.TYPE_WIFI,
                null,
                startTimeMs,
                endTimeMs
            )
            (bucket.rxBytes + bucket.txBytes).coerceAtLeast(0L)
        }.getOrDefault(0L)
    }

    fun getTopWifiApps(
        context: Context,
        startTimeMs: Long,
        endTimeMs: Long = System.currentTimeMillis(),
        limit: Int = 8
    ): List<AppUsageItem> {
        if (!hasUsageStatsPermission(context) || endTimeMs <= startTimeMs) return emptyList()
        return runCatching {
            val nsm = context.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
            val pm = context.packageManager
            val uidTotals = mutableMapOf<Int, Long>()

            val stats = nsm.querySummary(
                ConnectivityManager.TYPE_WIFI,
                null,
                startTimeMs,
                endTimeMs
            )
            val bucket = NetworkStats.Bucket()
            while (stats.hasNextBucket()) {
                stats.getNextBucket(bucket)
                val total = bucket.rxBytes + bucket.txBytes
                if (total > 0 && bucket.uid >= 0) {
                    uidTotals[bucket.uid] = (uidTotals[bucket.uid] ?: 0L) + total
                }
            }
            stats.close()

            uidTotals.entries
                .sortedByDescending { it.value }
                .mapNotNull { (uid, bytes) ->
                    val pkgs = pm.getPackagesForUid(uid)
                    val pkg = pkgs?.firstOrNull() ?: return@mapNotNull null
                    val label = runCatching {
                        val ai = pm.getApplicationInfo(pkg, 0)
                        pm.getApplicationLabel(ai).toString()
                    }.getOrDefault(pkg.substringAfterLast('.'))
                    AppUsageItem(pkg, label, bytes)
                }
                .take(limit)
        }.getOrDefault(emptyList())
    }
}
