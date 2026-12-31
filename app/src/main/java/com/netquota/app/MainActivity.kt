package com.netquota.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.netquota.app.data.CommandType
import com.netquota.app.data.EnforcementMode
import com.netquota.app.data.InstantCommand
import com.netquota.app.data.NetworkInvite
import com.netquota.app.data.PrefsManager
import com.netquota.app.data.RoomSession
import com.netquota.app.data.UserRole
import com.netquota.app.lan.AdminLanService
import com.netquota.app.lan.MemberLanClient
import com.netquota.app.lan.QrHelper
import com.netquota.app.network.UsageTracker
import com.netquota.app.ui.AdminScreen
import com.netquota.app.ui.MemberScreen
import com.netquota.app.ui.MemberUiState
import com.netquota.app.ui.OnboardingScreen
import com.netquota.app.ui.QrScannerScreen
import com.netquota.app.ui.theme.NetQuotaTheme
import com.netquota.app.vpn.QuotaVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.random.Random

class MainActivity : ComponentActivity() {

    private lateinit var prefs: PrefsManager
    private var session by mutableStateOf(RoomSession())
    private var memberUi by mutableStateOf(MemberUiState())
    private var joinError by mutableStateOf<String?>(null)
    private var isJoining by mutableStateOf(false)
    private var showQrScanner by mutableStateOf(false)
    private var showManualJoinInitial by mutableStateOf(false)
    private var pendingDisplayNameForScan: String = ""

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshMemberLocalState()
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshMemberLocalState()
    }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            joinError = null
            showQrScanner = true
        } else {
            joinError = "لم يتم منح صلاحية الكاميرا. يمكنك إدخال كود الغرفة يدوياً."
            showManualJoinInitial = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PrefsManager(this)
        ensureAlertChannel()
        session = prefs.loadSession()

        when (session.role) {
            UserRole.ADMIN -> {
                AdminLanService.loadPersistedMembers(this)
                AdminLanService.start(this)
            }
            UserRole.MEMBER -> {
                memberUi = memberUi.copy(
                    displayName = session.displayName,
                    roomName = session.memberInvite?.roomName.orEmpty(),
                    config = prefs.loadConfig()
                )
            }
            UserRole.NONE -> Unit
        }

        setContent {
            NetQuotaTheme {
                when {
                    showQrScanner -> {
                        QrScannerScreen(
                            onQrDetected = { raw ->
                                showQrScanner = false
                                handleScannedQr(raw)
                            },
                            onSwitchToManual = {
                                showQrScanner = false
                                showManualJoinInitial = true
                            },
                            onClose = {
                                showQrScanner = false
                            }
                        )
                    }

                    session.role == UserRole.NONE -> {
                        OnboardingScreen(
                            initialName = session.displayName,
                            joinError = joinError,
                            isJoining = isJoining,
                            initialShowManualJoin = showManualJoinInitial,
                            onCreateAdminRoom = { displayName, roomName ->
                                val code = "NQ-${Random.nextInt(1000, 9999)}"
                                val token = UUID.randomUUID().toString().replace("-", "").take(12)
                                prefs.saveDisplayName(displayName)
                                prefs.saveAdminRoom(roomName = roomName, joinCode = code, token = token)
                                AdminLanService.loadPersistedMembers(this)
                                AdminLanService.start(this)
                                session = prefs.loadSession()
                            },
                            onScanQrAsMember = { displayName ->
                                pendingDisplayNameForScan = displayName
                                prefs.saveDisplayName(displayName)
                                if (ContextCompat.checkSelfPermission(
                                        this,
                                        Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                ) {
                                    joinError = null
                                    showQrScanner = true
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            onJoinByCode = { displayName, joinCode, manualIp ->
                                handleManualJoin(displayName, joinCode, manualIp)
                            }
                        )
                    }

                    session.role == UserRole.ADMIN -> {
                        val serverState by AdminLanService.serverState.collectAsState()
                        val members by AdminLanService.members.collectAsState()
                        AdminScreen(
                            adminName = session.displayName,
                            serverState = serverState,
                            members = members,
                            onUpdatePolicy = { deviceId, policy ->
                                AdminLanService.updateMemberPolicy(this, deviceId, policy)
                            },
                            onSendCommand = { deviceId, type, msg, kbps ->
                                AdminLanService.sendCommand(this, deviceId, type, msg, kbps)
                            },
                            onRemoveMember = { deviceId ->
                                AdminLanService.removeMember(this, deviceId)
                            },
                            onRestartServer = {
                                AdminLanService.start(this)
                            },
                            onExitRole = {
                                AdminLanService.stop(this)
                                prefs.clearRole()
                                session = prefs.loadSession()
                            }
                        )
                    }

                    else -> {
                        val vpnRuntime by QuotaVpnService.state.collectAsState()

                        LaunchedEffect(session.memberInvite) {
                            while (session.role == UserRole.MEMBER) {
                                memberSyncTick()
                                delay(3_000)
                            }
                        }

                        MemberScreen(
                            state = memberUi.copy(vpnState = vpnRuntime),
                            onRefresh = { lifecycleScope.launch { memberSyncTick() } },
                            onRequestUsagePermission = {
                                runCatching { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                            },
                            onRequestVpnPermission = { requestVpnPermission() },
                            onRequestNotificationPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onRequestBatteryExemption = { requestBatteryOptimizationExemption() },
                            onLeaveRoom = {
                                QuotaVpnService.stop(this)
                                prefs.clearRole()
                                session = prefs.loadSession()
                                joinError = null
                                showManualJoinInitial = false
                            }
                        )
                    }
                }
            }
        }
    }

    private fun handleScannedQr(raw: String) {
        val invite = QrHelper.decodeInvite(raw)
        if (invite == null) {
            joinError = "كود الـ QR غير صالح. تأكد إنك بتمسح كود من تطبيق NetQuota أو أدخل الكود يدوياً."
            showManualJoinInitial = true
            return
        }
        val cleanName = pendingDisplayNameForScan.trim().ifBlank { session.displayName.ifBlank { "عضو" } }
        prefs.saveDisplayName(cleanName)
        joinWithInvite(invite, cleanName)
    }

    private fun handleManualJoin(displayName: String, joinCode: String, manualIp: String) {
        val cleanName = displayName.trim()
        val cleanCode = joinCode.trim()
        prefs.saveDisplayName(cleanName)
        joinError = null
        isJoining = true

        lifecycleScope.launch(Dispatchers.IO) {
            val res = if (manualIp.isNotBlank()) {
                MemberLanClient.joinByCode(
                    hostIp = manualIp,
                    port = 8787,
                    joinCode = cleanCode,
                    deviceId = prefs.getOrCreateDeviceId(),
                    displayName = cleanName
                )
            } else {
                val discovered = MemberLanClient.discoverAdminByCode(cleanCode)
                if (discovered == null) {
                    withContext(Dispatchers.Main) {
                        isJoining = false
                        joinError = "لم يتم العثور على غرفة بالكود ($cleanCode) على الواي فاي. تأكد أن الأدمن مفتوح وعلى نفس الشبكة، أو اضغط «أدخل IP الأدمن»."
                    }
                    return@launch
                }
                MemberLanClient.joinRoom(
                    invite = discovered,
                    deviceId = prefs.getOrCreateDeviceId(),
                    displayName = cleanName
                )
            }

            withContext(Dispatchers.Main) {
                isJoining = false
                if (res.connected && res.resolvedInvite != null) {
                    onJoinSuccess(res.resolvedInvite, cleanName, res.policy)
                } else if (res.error == "invalid_code") {
                    joinError = "كود الغرفة غير صحيح. تأكد من الكود الظاهر على موبايل الأدمن."
                } else {
                    joinError = "تعذّر الاتصال بالأدمن. تأكد إن الجهازين على نفس الواي فاي وإن الكود و IP صحيحان."
                }
            }
        }
    }

    private fun joinWithInvite(invite: NetworkInvite, cleanName: String) {
        joinError = null
        isJoining = true
        lifecycleScope.launch(Dispatchers.IO) {
            val res = MemberLanClient.joinRoom(
                invite = invite,
                deviceId = prefs.getOrCreateDeviceId(),
                displayName = cleanName
            )
            withContext(Dispatchers.Main) {
                isJoining = false
                if (res.connected) {
                    val finalInvite = res.resolvedInvite ?: invite
                    onJoinSuccess(finalInvite, cleanName, res.policy)
                } else {
                    joinError = "تعذّر الاتصال بموبايل الأدمن (${invite.hostIp}:${invite.port}). تأكد إن الجهازين على نفس الواي فاي."
                    showManualJoinInitial = true
                }
            }
        }
    }

    private fun onJoinSuccess(
        invite: NetworkInvite,
        cleanName: String,
        policy: com.netquota.app.data.MemberPolicy?
    ) {
        policy?.let { prefs.applyRemotePolicy(it) }
        prefs.saveMemberInvite(invite)
        session = prefs.loadSession()
        showManualJoinInitial = false
        memberUi = memberUi.copy(
            displayName = cleanName,
            roomName = invite.roomName,
            connectedToAdmin = true,
            config = prefs.loadConfig()
        )
        if (VpnService.prepare(this@MainActivity) != null) {
            requestVpnPermission()
        }
    }

    override fun onResume() {
        super.onResume()
        if (session.role == UserRole.MEMBER) {
            refreshMemberLocalState()
        } else if (session.role == UserRole.ADMIN) {
            AdminLanService.start(this)
        }
    }

    private fun requestVpnPermission() {
        val intent = VpnService.prepare(this)
        if (intent != null) {
            vpnPermissionLauncher.launch(intent)
        }
    }

    @SuppressLint("BatteryLife")
    private fun requestBatteryOptimizationExemption() {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(intent) }
    }

    private fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun hasBatteryExemption(): Boolean {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun refreshMemberLocalState() {
        val cfg = prefs.loadConfig()
        val hasUsage = UsageTracker.hasUsageStatsPermission(this)
        val hasVpn = VpnService.prepare(this) == null
        val onWifi = UsageTracker.isOnWifi(this)
        val used = if (hasUsage) UsageTracker.getWifiUsageBytes(this, cfg.resetBaselineTimeMs) else 0L
        val top = if (hasUsage) UsageTracker.getTopWifiApps(this, cfg.resetBaselineTimeMs) else emptyList()

        memberUi = memberUi.copy(
            config = cfg,
            hasUsagePermission = hasUsage,
            hasVpnPermission = hasVpn,
            hasNotificationPermission = hasNotificationPermission(),
            hasBatteryExemption = hasBatteryExemption(),
            isOnWifi = onWifi,
            usedBytes = used,
            topApps = top
        )
    }

    private suspend fun memberSyncTick() {
        val invite = session.memberInvite ?: return
        withContext(Dispatchers.IO) {
            val cfg = prefs.loadConfig()
            val hasUsage = UsageTracker.hasUsageStatsPermission(this@MainActivity)
            val hasVpn = VpnService.prepare(this@MainActivity) == null
            val onWifi = UsageTracker.isOnWifi(this@MainActivity)
            val used = if (hasUsage) UsageTracker.getWifiUsageBytes(this@MainActivity, cfg.resetBaselineTimeMs) else 0L
            val top = if (hasUsage) UsageTracker.getTopWifiApps(this@MainActivity, cfg.resetBaselineTimeMs) else emptyList()
            val activeMode = QuotaVpnService.state.value.activeMode

            val res = MemberLanClient.sendHeartbeat(
                invite = invite,
                deviceId = session.deviceId,
                displayName = session.displayName,
                usedBytes = used,
                activeMode = activeMode,
                isOnWifi = onWifi,
                hasUsagePermission = hasUsage,
                hasVpnPermission = hasVpn,
                topApps = top
            )

            withContext(Dispatchers.Main) {
                var effectiveCfg = cfg
                if (res.connected && res.policy != null) {
                    prefs.applyRemotePolicy(res.policy)
                    effectiveCfg = prefs.loadConfig()
                    if (QuotaVpnService.state.value.activeMode == EnforcementMode.THROTTLE &&
                        QuotaVpnService.state.value.throttleKbps != effectiveCfg.throttleKbps
                    ) {
                        QuotaVpnService.updateThrottleRate(this@MainActivity, effectiveCfg.throttleKbps)
                    }
                }

                memberUi = memberUi.copy(
                    displayName = session.displayName,
                    roomName = res.roomName.ifBlank { invite.roomName },
                    connectedToAdmin = res.connected,
                    config = effectiveCfg,
                    hasUsagePermission = hasUsage,
                    hasVpnPermission = hasVpn,
                    hasNotificationPermission = hasNotificationPermission(),
                    hasBatteryExemption = hasBatteryExemption(),
                    isOnWifi = onWifi,
                    usedBytes = used,
                    topApps = top
                )

                val cmd = res.command
                if (cmd != null && cmd.id != 0L && cmd.id != prefs.getLastHandledCommandId()) {
                    prefs.saveLastHandledCommandId(cmd.id)
                    handleAdminCommand(cmd)
                }

                if (effectiveCfg.autoEnforce && onWifi && hasUsage && hasVpn && used >= effectiveCfg.dailyLimitBytes) {
                    if (QuotaVpnService.state.value.activeMode == EnforcementMode.OFF &&
                        effectiveCfg.quotaActionMode != EnforcementMode.OFF
                    ) {
                        QuotaVpnService.applyMode(this@MainActivity, effectiveCfg.quotaActionMode, effectiveCfg.throttleKbps)
                    }
                }
            }
        }
    }

    private fun handleAdminCommand(cmd: InstantCommand) {
        val kbps = cmd.throttleKbps.coerceIn(32, 10_000)
        when (cmd.type) {
            CommandType.RESTORE -> QuotaVpnService.stop(this)
            CommandType.THROTTLE -> {
                prefs.saveThrottleKbps(kbps)
                if (VpnService.prepare(this) == null) {
                    QuotaVpnService.applyMode(this, EnforcementMode.THROTTLE, kbps)
                }
            }
            CommandType.BLOCK_ENTERTAINMENT -> {
                if (VpnService.prepare(this) == null) {
                    QuotaVpnService.applyMode(this, EnforcementMode.BLOCK_ENTERTAINMENT, kbps)
                }
            }
            CommandType.BLOCK_ALL -> {
                if (VpnService.prepare(this) == null) {
                    QuotaVpnService.applyMode(this, EnforcementMode.BLOCK_ALL, kbps)
                }
            }
            CommandType.ALERT -> {
                val msg = cmd.message.ifBlank { "تنبيه من الأدمن بخصوص استهلاك الباقة." }
                memberUi = memberUi.copy(lastAdminMessage = msg)
                showAdminAlertNotification(msg)
            }
            CommandType.RESET_COUNTER -> {
                val newBase = prefs.resetBaselineNow()
                memberUi = memberUi.copy(
                    config = memberUi.config.copy(resetBaselineTimeMs = newBase),
                    usedBytes = 0L,
                    topApps = emptyList()
                )
            }
            CommandType.NONE -> Unit
        }
    }

    private fun showAdminAlertNotification(message: String) {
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

    private fun ensureAlertChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(ALERT_CHANNEL_ID, "تنبيهات الأدمن", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    companion object {
        private const val ALERT_CHANNEL_ID = "netquota_admin_alerts"
    }
}
