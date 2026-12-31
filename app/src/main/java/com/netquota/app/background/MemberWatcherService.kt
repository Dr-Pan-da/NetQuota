package com.netquota.app.background

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.netquota.app.MainActivity
import com.netquota.app.data.CommandType
import com.netquota.app.data.EnforcementMode
import com.netquota.app.data.InstantCommand
import com.netquota.app.data.PrefsManager
import com.netquota.app.lan.MemberLanClient
import com.netquota.app.network.NetworkFingerprintHelper
import com.netquota.app.network.UsageTracker
import com.netquota.app.vpn.QuotaVpnService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class MemberSyncSnapshot(
    val connectedToAdmin: Boolean = false,
    val roomName: String = "",
    val isAtHome: Boolean = true,
    val usedBytes: Long = 0L,
    val lastAdminMessage: String? = null
)

class MemberWatcherService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var prefs: PrefsManager

    override fun onCreate() {
        super.onCreate()
        prefs = PrefsManager(this)
        ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val session = prefs.loadSession()
        if (session.memberInvite == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground("مراقبة الكوتة والاتصال بغرفة «${session.memberInvite.roomName}»")
        scope.launch {
            while (isActive) {
                runSyncTick()
                delay(4_000)
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun runSyncTick() {
        val session = prefs.loadSession()
        val invite = session.memberInvite ?: return
        val cfg = prefs.loadConfig()

        val hasUsage = UsageTracker.hasUsageStatsPermission(this)
        val hasVpn = VpnService.prepare(this) == null
        val onWifi = UsageTracker.isOnWifi(this)
        val atHome = NetworkFingerprintHelper.isHomeNetwork(this, cfg.routerFingerprints, cfg.enforceOnlyAtHome)
        val tamper = onWifi && atHome && (!hasUsage || !hasVpn)
        val used = if (hasUsage) UsageTracker.getWifiUsageBytes(this, cfg.resetBaselineTimeMs) else 0L
        val top = if (hasUsage) UsageTracker.getTopWifiApps(this, cfg.resetBaselineTimeMs) else emptyList()
        val activeMode = QuotaVpnService.state.value.activeMode

        // Auto-pause VPN immediately if leaving home router
        if (!atHome && activeMode != EnforcementMode.OFF) {
            QuotaVpnService.stop(this)
        }

        val res = MemberLanClient.sendHeartbeat(
            invite = invite,
            deviceId = session.deviceId,
            displayName = session.displayName,
            usedBytes = used,
            activeMode = activeMode,
            isOnWifi = onWifi,
            isAtHome = atHome,
            tamperAlert = tamper,
            hasUsagePermission = hasUsage,
            hasVpnPermission = hasVpn,
            topApps = top
        )

        var effectiveCfg = cfg
        if (res.connected && res.policy != null) {
            prefs.applyRemotePolicy(res.policy)
            effectiveCfg = prefs.loadConfig()
            QuotaRenewalScheduler.scheduleNext(this, effectiveCfg.cycle, effectiveCfg.resetHour)
            if (QuotaVpnService.state.value.activeMode == EnforcementMode.THROTTLE &&
                QuotaVpnService.state.value.throttleKbps != effectiveCfg.throttleKbps
            ) {
                QuotaVpnService.updateThrottleRate(this, effectiveCfg.throttleKbps)
            }
        }

        _snapshot.value = _snapshot.value.copy(
            connectedToAdmin = res.connected,
            roomName = res.roomName.ifBlank { invite.roomName },
            isAtHome = atHome,
            usedBytes = used
        )

        val cmd = res.command
        if (cmd != null && cmd.id != 0L && cmd.id != prefs.getLastHandledCommandId()) {
            prefs.saveLastHandledCommandId(cmd.id)
            handleCommand(cmd, atHome, hasVpn)
        }

        if (effectiveCfg.autoEnforce && atHome && onWifi && hasUsage && hasVpn && used >= effectiveCfg.dailyLimitBytes) {
            if (QuotaVpnService.state.value.activeMode == EnforcementMode.OFF &&
                effectiveCfg.quotaActionMode != EnforcementMode.OFF
            ) {
                QuotaVpnService.applyMode(this, effectiveCfg.quotaActionMode, effectiveCfg.throttleKbps)
            }
        }
    }

    private fun handleCommand(cmd: InstantCommand, atHome: Boolean, hasVpn: Boolean) {
        val kbps = cmd.throttleKbps.coerceIn(32, 10_000)
        when (cmd.type) {
            CommandType.RESTORE -> QuotaVpnService.stop(this)
            CommandType.THROTTLE -> {
                prefs.saveThrottleKbps(kbps)
                if (atHome && hasVpn) QuotaVpnService.applyMode(this, EnforcementMode.THROTTLE, kbps)
            }
            CommandType.BLOCK_ENTERTAINMENT -> {
                if (atHome && hasVpn) QuotaVpnService.applyMode(this, EnforcementMode.BLOCK_ENTERTAINMENT, kbps)
            }
            CommandType.BLOCK_ALL -> {
                if (atHome && hasVpn) QuotaVpnService.applyMode(this, EnforcementMode.BLOCK_ALL, kbps)
            }
            CommandType.ALERT -> {
                val msg = cmd.message.ifBlank { "تنبيه من الأدمن بخصوص استهلاك الباقة." }
                _snapshot.value = _snapshot.value.copy(lastAdminMessage = msg)
                showAlertNotification(msg)
            }
            CommandType.RESET_COUNTER -> {
                prefs.resetBaselineNow()
                _snapshot.value = _snapshot.value.copy(usedBytes = 0L)
                QuotaVpnService.stop(this)
            }
            CommandType.NONE -> Unit
        }
    }

    private fun showAlertNotification(message: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val n = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setContentTitle("تنبيه من الأدمن — NetQuota")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify((System.currentTimeMillis() and 0xFFFF).toInt(), n)
    }

    private fun startAsForeground(text: String) {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("NetQuota — مراقبة الباقة")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun ensureChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "مراقبة الباقة في الخلفية", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(ALERT_CHANNEL_ID, "تنبيهات الأدمن", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    companion object {
        private const val CHANNEL_ID = "netquota_member_watcher"
        private const val ALERT_CHANNEL_ID = "netquota_admin_alerts"
        private const val NOTIF_ID = 2002
        const val ACTION_START = "com.netquota.app.WATCHER_START"
        const val ACTION_STOP = "com.netquota.app.WATCHER_STOP"

        private val _snapshot = MutableStateFlow(MemberSyncSnapshot())
        val snapshot: StateFlow<MemberSyncSnapshot> = _snapshot.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, MemberWatcherService::class.java).apply { action = ACTION_START }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, MemberWatcherService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }
    }
}
