package com.netquota.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import com.netquota.app.MainActivity
import com.netquota.app.data.EnforcementMode
import com.netquota.app.data.EntertainmentPackages
import com.netquota.app.data.PrefsManager
import com.netquota.app.network.LocalSocks5Server
import hev.htproxy.TProxyService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.atomic.AtomicBoolean

data class VpnRuntimeState(
    val activeMode: EnforcementMode = EnforcementMode.OFF,
    val throttleKbps: Int = 256,
    val isTunnelRunning: Boolean = false,
    val rxBytesPerSec: Long = 0L,
    val txBytesPerSec: Long = 0L
)

class QuotaVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    private var socks5Server: LocalSocks5Server? = null
    private var dropThread: Thread? = null
    private var statsThread: Thread? = null
    private val running = AtomicBoolean(false)
    private lateinit var prefs: PrefsManager

    override fun onCreate() {
        super.onCreate()
        prefs = PrefsManager(this)
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_APPLY_MODE
        when (action) {
            ACTION_STOP -> {
                stopAllEngines()
                updateState(EnforcementMode.OFF, prefs.loadConfig().throttleKbps, false)
                prefs.saveActiveManualMode(EnforcementMode.OFF)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_UPDATE_RATE -> {
                val kbps = intent?.getIntExtra(EXTRA_KBPS, 256) ?: 256
                prefs.saveThrottleKbps(kbps)
                socks5Server?.updateRateKbps(kbps)
                val current = _state.value
                _state.value = current.copy(throttleKbps = kbps)
                if (current.activeMode == EnforcementMode.THROTTLE && current.isTunnelRunning) {
                    updateNotification("تهدئة السرعة مفعلة: $kbps Kbps")
                }
                return START_STICKY
            }

            ACTION_APPLY_MODE -> {
                val modeName = intent?.getStringExtra(EXTRA_MODE) ?: EnforcementMode.OFF.name
                val mode = runCatching { EnforcementMode.valueOf(modeName) }
                    .getOrDefault(EnforcementMode.OFF)
                val kbps = intent?.getIntExtra(EXTRA_KBPS, prefs.loadConfig().throttleKbps)
                    ?: prefs.loadConfig().throttleKbps

                prefs.saveThrottleKbps(kbps)
                prefs.saveActiveManualMode(mode)

                when (mode) {
                    EnforcementMode.OFF -> {
                        stopAllEngines()
                        updateState(EnforcementMode.OFF, kbps, false)
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return START_NOT_STICKY
                    }
                    EnforcementMode.ALERT_ONLY -> {
                        stopAllEngines()
                        startAsForeground("تنبيه الكوتة مفعل — لا يوجد تقييد على السرعة")
                        updateState(EnforcementMode.ALERT_ONLY, kbps, false)
                    }
                    EnforcementMode.THROTTLE -> {
                        startAsForeground("تهدئة السرعة مفعلة: $kbps Kbps")
                        startThrottleTunnel(kbps)
                    }
                    EnforcementMode.BLOCK_ENTERTAINMENT -> {
                        startAsForeground("قفل تطبيقات الترفيه مفعل (واتساب والمذاكرة تعمل)")
                        startDropTunnel(blockEntertainmentOnly = true)
                    }
                    EnforcementMode.BLOCK_ALL -> {
                        startAsForeground("تم قطع الإنترنت بالكامل على الواي فاي")
                        startDropTunnel(blockEntertainmentOnly = false)
                    }
                }
                return START_STICKY
            }
        }
        return START_STICKY
    }

    override fun onRevoke() {
        stopAllEngines()
        updateState(EnforcementMode.OFF, prefs.loadConfig().throttleKbps, false)
        prefs.saveActiveManualMode(EnforcementMode.OFF)
        super.onRevoke()
    }

    override fun onDestroy() {
        stopAllEngines()
        super.onDestroy()
    }

    private fun startThrottleTunnel(kbps: Int) {
        stopAllEngines()

        val server = LocalSocks5Server(kbps)
        val port = runCatching { server.start() }.getOrElse {
            Log.e(TAG, "Failed to start local SOCKS5 server", it)
            return
        }
        socks5Server = server

        val builder = Builder()
            .setSession("NetQuota Throttle")
            .setMtu(8500)
            .addAddress("198.18.0.1", 32)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("8.8.8.8")
            .addDnsServer("1.1.1.1")

        // Critical: exclude our own app so SOCKS5 outbound sockets never loop back into VPN
        runCatching { builder.addDisallowedApplication(packageName) }

        val pfd = builder.establish() ?: run {
            Log.e(TAG, "VPN establish() returned null")
            server.stop()
            socks5Server = null
            return
        }
        vpnInterface = pfd
        running.set(true)

        val configFile = File(cacheDir, "hev_socks5_config.yml")
        configFile.writeText(
            """
            tunnel:
              mtu: 8500
              ipv4: 198.18.0.1

            socks5:
              port: $port
              address: 127.0.0.1
              udp: 'udp'
            """.trimIndent()
        )

        val started = runCatching {
            TProxyService.TProxyStartService(configFile.absolutePath, pfd.fd)
        }.getOrElse {
            Log.e(TAG, "TProxyStartService threw exception", it)
            false
        }

        if (!started) {
            Log.e(TAG, "TProxyStartService returned false")
            stopAllEngines()
            return
        }

        startStatsMonitor(server)
        updateState(EnforcementMode.THROTTLE, kbps, true)
    }

    private fun startDropTunnel(blockEntertainmentOnly: Boolean) {
        stopAllEngines()

        val builder = Builder()
            .setSession(if (blockEntertainmentOnly) "NetQuota Entertainment Block" else "NetQuota Block All")
            .setMtu(1500)
            .addAddress("10.88.0.1", 32)
            .addRoute("0.0.0.0", 0)

        if (blockEntertainmentOnly) {
            var addedCount = 0
            val targets = prefs.loadConfig().blockedPackages.ifEmpty { EntertainmentPackages.defaultBlocked }
            targets.forEach { pkg ->
                if (isPackageInstalled(pkg)) {
                    runCatching {
                        builder.addAllowedApplication(pkg)
                        addedCount++
                    }
                }
            }
            if (addedCount == 0) {
                Log.w(TAG, "No target entertainment apps installed; nothing to block")
                updateState(EnforcementMode.BLOCK_ENTERTAINMENT, prefs.loadConfig().throttleKbps, false)
                updateNotification("لا توجد تطبيقات ترفيه مثبّتة من القائمة لحظرها")
                return
            }
        } else {
            runCatching { builder.addDisallowedApplication(packageName) }
        }

        val pfd = builder.establish() ?: run {
            Log.e(TAG, "VPN establish() returned null for drop tunnel")
            return
        }
        vpnInterface = pfd
        running.set(true)

        // Drain and silently drop captured packets without spinning CPU
        dropThread = Thread({
            val buffer = ByteArray(4096)
            try {
                FileInputStream(pfd.fileDescriptor).use { input ->
                    while (running.get() && !Thread.currentThread().isInterrupted) {
                        val n = input.read(buffer)
                        if (n < 0) break
                    }
                }
            } catch (_: Exception) {
                // Closed on stop
            }
        }, "NetQuotaDropLoop").apply {
            isDaemon = true
            start()
        }

        val mode = if (blockEntertainmentOnly) EnforcementMode.BLOCK_ENTERTAINMENT else EnforcementMode.BLOCK_ALL
        updateState(mode, prefs.loadConfig().throttleKbps, true)
    }

    private fun startStatsMonitor(server: LocalSocks5Server) {
        statsThread = Thread({
            var lastRx = server.rxBytes.get()
            var lastTx = server.txBytes.get()
            while (running.get() && !Thread.currentThread().isInterrupted) {
                try {
                    Thread.sleep(1000)
                } catch (_: InterruptedException) {
                    break
                }
                val nowRx = server.rxBytes.get()
                val nowTx = server.txBytes.get()
                val dRx = (nowRx - lastRx).coerceAtLeast(0L)
                val dTx = (nowTx - lastTx).coerceAtLeast(0L)
                lastRx = nowRx
                lastTx = nowTx
                _state.value = _state.value.copy(
                    rxBytesPerSec = dRx,
                    txBytesPerSec = dTx
                )
            }
        }, "NetQuotaStatsMonitor").apply {
            isDaemon = true
            start()
        }
    }

    private fun stopAllEngines() {
        running.set(false)
        statsThread?.interrupt()
        statsThread = null
        dropThread?.interrupt()
        dropThread = null

        runCatching {
            if (TProxyService.TProxyIsRunning()) {
                TProxyService.TProxyStopService()
            }
        }
        runCatching { socks5Server?.stop() }
        socks5Server = null
        runCatching { vpnInterface?.close() }
        vpnInterface = null
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        return runCatching {
            packageManager.getPackageInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS)
            true
        }.getOrDefault(false)
    }

    private fun startAsForeground(contentText: String) {
        val notification = buildNotification(contentText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun updateNotification(contentText: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification(contentText))
    }

    private fun buildNotification(contentText: String): Notification {
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("NetQuota — حارس باقة الواي فاي")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "حماية باقة الواي فاي",
            NotificationManager.IMPORTANCE_LOW
        )
        nm.createNotificationChannel(channel)
    }

    private fun updateState(mode: EnforcementMode, kbps: Int, tunnelRunning: Boolean) {
        _state.value = VpnRuntimeState(
            activeMode = mode,
            throttleKbps = kbps,
            isTunnelRunning = tunnelRunning,
            rxBytesPerSec = 0L,
            txBytesPerSec = 0L
        )
    }

    companion object {
        private const val TAG = "QuotaVpnService"
        private const val CHANNEL_ID = "netquota_vpn_channel"
        private const val NOTIF_ID = 1001

        const val ACTION_APPLY_MODE = "com.netquota.app.APPLY_MODE"
        const val ACTION_UPDATE_RATE = "com.netquota.app.UPDATE_RATE"
        const val ACTION_STOP = "com.netquota.app.STOP"

        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_KBPS = "extra_kbps"

        private val _state = MutableStateFlow(VpnRuntimeState())
        val state: StateFlow<VpnRuntimeState> = _state.asStateFlow()

        fun applyMode(context: Context, mode: EnforcementMode, kbps: Int) {
            val intent = Intent(context, QuotaVpnService::class.java).apply {
                action = ACTION_APPLY_MODE
                putExtra(EXTRA_MODE, mode.name)
                putExtra(EXTRA_KBPS, kbps)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun updateThrottleRate(context: Context, kbps: Int) {
            val intent = Intent(context, QuotaVpnService::class.java).apply {
                action = ACTION_UPDATE_RATE
                putExtra(EXTRA_KBPS, kbps)
            }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, QuotaVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
