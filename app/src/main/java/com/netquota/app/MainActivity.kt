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
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.netquota.app.data.EnforcementMode
import com.netquota.app.data.PrefsManager
import com.netquota.app.network.UsageTracker
import com.netquota.app.ui.DashboardUiState
import com.netquota.app.ui.MainScreen
import com.netquota.app.ui.theme.NetQuotaTheme
import com.netquota.app.vpn.QuotaVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private lateinit var prefs: PrefsManager
    private var uiState by mutableStateOf(DashboardUiState())
    private var pendingVpnMode: EnforcementMode? = null

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val mode = pendingVpnMode ?: return@registerForActivityResult
            pendingVpnMode = null
            QuotaVpnService.applyMode(this, mode, uiState.config.throttleKbps)
        } else {
            pendingVpnMode = null
        }
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshNow()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PrefsManager(this)
        uiState = uiState.copy(config = prefs.loadConfig())

        setContent {
            NetQuotaTheme {
                val vpnRuntime by QuotaVpnService.state.collectAsState()

                LaunchedEffect(Unit) {
                    while (true) {
                        refreshSuspend()
                        delay(3000)
                    }
                }

                MainScreen(
                    state = uiState.copy(vpnState = vpnRuntime),
                    onRefresh = { refreshNow() },
                    onRequestUsagePermission = {
                        runCatching {
                            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                        }
                    },
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onRequestBatteryExemption = {
                        requestBatteryOptimizationExemption()
                    },
                    onApplyMode = { mode ->
                        ensureVpnAndApply(mode)
                    },
                    onStopVpn = {
                        QuotaVpnService.stop(this)
                    },
                    onThrottleKbpsChange = { kbps ->
                        prefs.saveThrottleKbps(kbps)
                        uiState = uiState.copy(config = uiState.config.copy(throttleKbps = kbps))
                        if (QuotaVpnService.state.value.activeMode == EnforcementMode.THROTTLE) {
                            QuotaVpnService.updateThrottleRate(this, kbps)
                        }
                    },
                    onQuotaActionChange = { mode ->
                        prefs.saveActionMode(mode)
                        uiState = uiState.copy(config = uiState.config.copy(quotaActionMode = mode))
                    },
                    onDailyLimitChange = { bytes ->
                        prefs.saveDailyLimitBytes(bytes)
                        uiState = uiState.copy(config = uiState.config.copy(dailyLimitBytes = bytes))
                    },
                    onAutoEnforceChange = { enabled ->
                        prefs.saveAutoEnforce(enabled)
                        uiState = uiState.copy(config = uiState.config.copy(autoEnforce = enabled))
                    },
                    onResetCounter = {
                        val newBaseline = prefs.resetBaselineNow()
                        uiState = uiState.copy(
                            config = uiState.config.copy(resetBaselineTimeMs = newBaseline),
                            usedBytes = 0L,
                            topApps = emptyList()
                        )
                        refreshNow()
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshNow()
    }

    private fun ensureVpnAndApply(mode: EnforcementMode) {
        if (mode == EnforcementMode.OFF) {
            QuotaVpnService.stop(this)
            return
        }
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            pendingVpnMode = mode
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            QuotaVpnService.applyMode(this, mode, uiState.config.throttleKbps)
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

    private fun refreshNow() {
        val cfg = prefs.loadConfig()
        val hasUsage = UsageTracker.hasUsageStatsPermission(this)
        val onWifi = UsageTracker.isOnWifi(this)
        val used = if (hasUsage) UsageTracker.getWifiUsageBytes(this, cfg.resetBaselineTimeMs) else 0L
        val top = if (hasUsage) UsageTracker.getTopWifiApps(this, cfg.resetBaselineTimeMs) else emptyList()

        uiState = uiState.copy(
            config = cfg,
            hasUsagePermission = hasUsage,
            hasNotificationPermission = hasNotificationPermission(),
            hasBatteryExemption = hasBatteryExemption(),
            isOnWifi = onWifi,
            usedBytes = used,
            topApps = top
        )

        // Auto-enforce when daily quota exceeded on Wi-Fi
        if (cfg.autoEnforce && onWifi && hasUsage && used >= cfg.dailyLimitBytes) {
            val active = QuotaVpnService.state.value.activeMode
            if (active == EnforcementMode.OFF && cfg.quotaActionMode != EnforcementMode.OFF) {
                if (VpnService.prepare(this) == null) {
                    QuotaVpnService.applyMode(this, cfg.quotaActionMode, cfg.throttleKbps)
                }
            }
        }
    }

    private suspend fun refreshSuspend() {
        withContext(Dispatchers.IO) {
            val cfg = prefs.loadConfig()
            val hasUsage = UsageTracker.hasUsageStatsPermission(this@MainActivity)
            val onWifi = UsageTracker.isOnWifi(this@MainActivity)
            val used = if (hasUsage) UsageTracker.getWifiUsageBytes(this@MainActivity, cfg.resetBaselineTimeMs) else 0L
            val top = if (hasUsage) UsageTracker.getTopWifiApps(this@MainActivity, cfg.resetBaselineTimeMs) else emptyList()
            val hasNotif = hasNotificationPermission()
            val hasBat = hasBatteryExemption()

            withContext(Dispatchers.Main) {
                uiState = uiState.copy(
                    config = cfg,
                    hasUsagePermission = hasUsage,
                    hasNotificationPermission = hasNotif,
                    hasBatteryExemption = hasBat,
                    isOnWifi = onWifi,
                    usedBytes = used,
                    topApps = top
                )
            }
        }
    }
}
