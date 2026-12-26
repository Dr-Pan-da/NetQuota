package com.netquota.app.data

import android.content.Context
import android.content.SharedPreferences
import java.util.Calendar

class PrefsManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("netquota_prefs", Context.MODE_PRIVATE)

    fun loadConfig(): QuotaConfig {
        val modeName = prefs.getString(KEY_ACTION_MODE, EnforcementMode.THROTTLE.name)
        val mode = runCatching { EnforcementMode.valueOf(modeName ?: "") }
            .getOrDefault(EnforcementMode.THROTTLE)

        val baseline = prefs.getLong(KEY_BASELINE_MS, 0L)
        val effectiveBaseline = if (baseline <= 0L) {
            startOfTodayMs().also { prefs.edit().putLong(KEY_BASELINE_MS, it).apply() }
        } else {
            baseline
        }

        val blocked = prefs.getStringSet(KEY_BLOCKED_PKGS, null)
            ?.takeIf { it.isNotEmpty() }
            ?: EntertainmentPackages.defaultBlocked

        return QuotaConfig(
            dailyLimitBytes = prefs.getLong(KEY_LIMIT_BYTES, 1L * 1024 * 1024 * 1024),
            throttleKbps = prefs.getInt(KEY_THROTTLE_KBPS, 256).coerceIn(32, 10_000),
            quotaActionMode = mode,
            autoEnforce = prefs.getBoolean(KEY_AUTO_ENFORCE, true),
            resetBaselineTimeMs = effectiveBaseline,
            blockedPackages = blocked
        )
    }

    fun saveDailyLimitBytes(bytes: Long) {
        prefs.edit().putLong(KEY_LIMIT_BYTES, bytes.coerceAtLeast(10L * 1024 * 1024)).apply()
    }

    fun saveThrottleKbps(kbps: Int) {
        prefs.edit().putInt(KEY_THROTTLE_KBPS, kbps.coerceIn(32, 10_000)).apply()
    }

    fun saveActionMode(mode: EnforcementMode) {
        prefs.edit().putString(KEY_ACTION_MODE, mode.name).apply()
    }

    fun saveAutoEnforce(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_ENFORCE, enabled).apply()
    }

    fun resetBaselineNow(): Long {
        val now = System.currentTimeMillis()
        prefs.edit().putLong(KEY_BASELINE_MS, now).apply()
        return now
    }

    fun saveActiveManualMode(mode: EnforcementMode) {
        prefs.edit().putString(KEY_ACTIVE_MODE, mode.name).apply()
    }

    fun getActiveManualMode(): EnforcementMode {
        val name = prefs.getString(KEY_ACTIVE_MODE, EnforcementMode.OFF.name)
        return runCatching { EnforcementMode.valueOf(name ?: "") }
            .getOrDefault(EnforcementMode.OFF)
    }

    private fun startOfTodayMs(): Long {
        return Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    companion object {
        private const val KEY_LIMIT_BYTES = "limit_bytes"
        private const val KEY_THROTTLE_KBPS = "throttle_kbps"
        private const val KEY_ACTION_MODE = "action_mode"
        private const val KEY_AUTO_ENFORCE = "auto_enforce"
        private const val KEY_BASELINE_MS = "baseline_ms"
        private const val KEY_BLOCKED_PKGS = "blocked_pkgs"
        private const val KEY_ACTIVE_MODE = "active_mode"
    }
}
