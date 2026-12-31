package com.netquota.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.netquota.app.background.MemberWatcherService
import com.netquota.app.background.QuotaRenewalScheduler
import com.netquota.app.background.QuotaWatchdogWorker
import com.netquota.app.data.MemberPolicy
import com.netquota.app.data.NetworkInvite
import com.netquota.app.data.PrefsManager
import com.netquota.app.data.RoomSession
import com.netquota.app.data.UserRole
import com.netquota.app.lan.AdminLanService
import com.netquota.app.lan.MemberLanClient
import com.netquota.app.lan.QrHelper
import com.netquota.app.network.NetworkFingerprintHelper
import com.netquota.app.network.UsageTracker
import com.netquota.app.network.WifiProvisioner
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
    ) { refreshMemberLocalState() }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { refreshMemberLocalState() }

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
        session = prefs.loadSession()
        QuotaWatchdogWorker.enqueue(this)

        when (session.role) {
            UserRole.ADMIN -> {
                AdminLanService.loadPersistedMembers(this)
                AdminLanService.start(this)
            }
            UserRole.MEMBER -> {
                val cfg = prefs.loadConfig()
                MemberWatcherService.start(this)
                QuotaRenewalScheduler.scheduleNext(this, cfg.cycle, cfg.resetHour)
                memberUi = memberUi.copy(
                    displayName = session.displayName,
                    roomName = session.memberInvite?.roomName.orEmpty(),
                    config = cfg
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
                            onClose = { showQrScanner = false }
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
                                AdminLanService.logEvent(this, "join", "إنشاء غرفة", "تم إنشاء غرفة «$roomName» بكود $code")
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
                        val events by AdminLanService.events.collectAsState()
                        AdminScreen(
                            adminName = session.displayName,
                            serverState = serverState,
                            members = members,
                            events = events,
                            onUpdatePolicy = { deviceId, policy ->
                                AdminLanService.updateMemberPolicy(this, deviceId, policy)
                            },
                            onSendCommand = { deviceId, type, msg, kbps ->
                                AdminLanService.sendCommand(this, deviceId, type, msg, kbps)
                            },
                            onRemoveMember = { deviceId ->
                                AdminLanService.removeMember(this, deviceId)
                            },
                            onAddRouterFingerprint = {
                                val fp = NetworkFingerprintHelper.getCurrentWifiFingerprint(this)
                                if (fp != null) {
                                    prefs.addAdminRouterFingerprint(fp)
                                    AdminLanService.refreshServerMetadata(this)
                                    AdminLanService.logEvent(this, "router", "ربط راوتر منزل", "تم حفظ بصمة الشبكة: $fp")
                                    Toast.makeText(this, "تم حفظ بصمة الراوتر ($fp)", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(this, "تأكد إنك متصل بواي فاي المنزل الأول", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onClearRouterFingerprints = {
                                prefs.clearAdminRouterFingerprints()
                                AdminLanService.refreshServerMetadata(this)
                                AdminLanService.logEvent(this, "router", "مسح البصمات", "تم مسح بصمات راوتر المنزل")
                            },
                            onToggleEnforceHome = { enabled ->
                                prefs.saveAdminEnforceHome(enabled)
                                AdminLanService.refreshServerMetadata(this)
                            },
                            onSaveWifiCredentials = { ssid, pass ->
                                prefs.saveAdminWifiCredentials(ssid, pass)
                                AdminLanService.refreshServerMetadata(this)
                                Toast.makeText(this, "تم حفظ بيانات بوابة الواي فاي", Toast.LENGTH_SHORT).show()
                            },
                            onClearEvents = {
                                AdminLanService.clearEvents(this)
                            },
                            onRestartServer = {
                                AdminLanService.start(this)
                                AdminLanService.refreshServerMetadata(this)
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
                        val watcherSnap by MemberWatcherService.snapshot.collectAsState()

                        LaunchedEffect(session.memberInvite) {
                            while (session.role == UserRole.MEMBER) {
                                refreshMemberLocalStateSuspend()
                                delay(4_000)
                            }
                        }

                        MemberScreen(
                            state = memberUi.copy(
                                vpnState = vpnRuntime,
                                connectedToAdmin = watcherSnap.connectedToAdmin,
                                roomName = watcherSnap.roomName.ifBlank { memberUi.roomName },
                                isAtHome = watcherSnap.isAtHome,
                                usedBytes = watcherSnap.usedBytes.takeIf { it > 0 } ?: memberUi.usedBytes,
                                lastAdminMessage = watcherSnap.lastAdminMessage ?: memberUi.lastAdminMessage
                            ),
                            onRefresh = { lifecycleScope.launch { refreshMemberLocalStateSuspend() } },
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
                                MemberWatcherService.stop(this)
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
                    onJoinSuccess(res.resolvedInvite ?: invite, cleanName, res.policy)
                } else {
                    joinError = "تعذّر الاتصال بموبايل الأدمن (${invite.hostIp}:${invite.port}). تأكد إن الجهازين على نفس الواي فاي."
                    showManualJoinInitial = true
                }
            }
        }
    }

    private fun onJoinSuccess(invite: NetworkInvite, cleanName: String, policy: MemberPolicy?) {
        policy?.let { prefs.applyRemotePolicy(it) }
        prefs.saveMemberInvite(invite)
        if (invite.wifiSsid.isNotBlank()) {
            WifiProvisioner.suggestHomeWifi(this, invite.wifiSsid, invite.wifiPassword)
        }
        val cfg = prefs.loadConfig()
        QuotaRenewalScheduler.scheduleNext(this, cfg.cycle, cfg.resetHour)
        MemberWatcherService.start(this)
        session = prefs.loadSession()
        showManualJoinInitial = false
        memberUi = memberUi.copy(
            displayName = cleanName,
            roomName = invite.roomName,
            connectedToAdmin = true,
            config = cfg
        )
        if (VpnService.prepare(this) != null) {
            requestVpnPermission()
        }
    }

    override fun onResume() {
        super.onResume()
        if (session.role == UserRole.MEMBER) {
            refreshMemberLocalState()
        } else if (session.role == UserRole.ADMIN) {
            AdminLanService.start(this)
            AdminLanService.refreshServerMetadata(this)
        }
    }

    private fun requestVpnPermission() {
        val intent = VpnService.prepare(this)
        if (intent != null) vpnPermissionLauncher.launch(intent)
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
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
    }

    private fun hasBatteryExemption(): Boolean {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun refreshMemberLocalState() {
        lifecycleScope.launch { refreshMemberLocalStateSuspend() }
    }

    private suspend fun refreshMemberLocalStateSuspend() {
        withContext(Dispatchers.IO) {
            val cfg = prefs.loadConfig()
            val hasUsage = UsageTracker.hasUsageStatsPermission(this@MainActivity)
            val hasVpn = VpnService.prepare(this@MainActivity) == null
            val onWifi = UsageTracker.isOnWifi(this@MainActivity)
            val used = if (hasUsage) UsageTracker.getWifiUsageBytes(this@MainActivity, cfg.resetBaselineTimeMs) else 0L
            val top = if (hasUsage) UsageTracker.getTopWifiApps(this@MainActivity, cfg.resetBaselineTimeMs) else emptyList()
            val h7 = if (hasUsage) UsageTracker.getDailyUsageHistory(this@MainActivity, 7) else emptyList()
            val h30 = if (hasUsage) UsageTracker.getDailyUsageHistory(this@MainActivity, 30) else emptyList()

            withContext(Dispatchers.Main) {
                memberUi = memberUi.copy(
                    config = cfg,
                    hasUsagePermission = hasUsage,
                    hasVpnPermission = hasVpn,
                    hasNotificationPermission = hasNotificationPermission(),
                    hasBatteryExemption = hasBatteryExemption(),
                    isOnWifi = onWifi,
                    usedBytes = used,
                    topApps = top,
                    history7Days = h7,
                    history30Days = h30
                )
            }
        }
    }
}
