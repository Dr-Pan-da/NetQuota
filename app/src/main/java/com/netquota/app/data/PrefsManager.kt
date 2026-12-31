package com.netquota.app.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.UUID

class PrefsManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("netquota_prefs", Context.MODE_PRIVATE)

    fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    fun loadSession(): RoomSession {
        val role = runCatching {
            UserRole.valueOf(prefs.getString(KEY_ROLE, UserRole.NONE.name) ?: UserRole.NONE.name)
        }.getOrDefault(UserRole.NONE)

        val inviteJson = prefs.getString(KEY_MEMBER_INVITE, null)
        val invite = inviteJson?.let { raw ->
            runCatching {
                val obj = JSONObject(raw)
                NetworkInvite(
                    roomName = obj.optString("roomName"),
                    joinCode = obj.optString("joinCode"),
                    hostIp = obj.optString("hostIp"),
                    port = obj.optInt("port", 8787),
                    token = obj.optString("token"),
                    wifiSsid = obj.optString("wifiSsid", ""),
                    wifiPassword = obj.optString("wifiPassword", "")
                )
            }.getOrNull()
        }

        val fps = prefs.getStringSet(KEY_ADMIN_ROUTER_FPS, emptySet())?.toSet() ?: emptySet()

        return RoomSession(
            displayName = prefs.getString(KEY_DISPLAY_NAME, "") ?: "",
            deviceId = getOrCreateDeviceId(),
            role = role,
            adminRoomName = prefs.getString(KEY_ADMIN_ROOM_NAME, "") ?: "",
            adminJoinCode = prefs.getString(KEY_ADMIN_JOIN_CODE, "") ?: "",
            adminToken = prefs.getString(KEY_ADMIN_TOKEN, "") ?: "",
            adminPort = prefs.getInt(KEY_ADMIN_PORT, 8787),
            adminRouterFingerprints = fps,
            adminEnforceOnlyAtHome = prefs.getBoolean(KEY_ADMIN_ENFORCE_HOME, false),
            adminWifiSsid = prefs.getString(KEY_ADMIN_WIFI_SSID, "") ?: "",
            adminWifiPassword = prefs.getString(KEY_ADMIN_WIFI_PASS, "") ?: "",
            memberInvite = invite
        )
    }

    fun saveDisplayName(name: String) {
        prefs.edit().putString(KEY_DISPLAY_NAME, name.trim()).apply()
    }

    fun saveAdminRoom(roomName: String, joinCode: String, token: String, port: Int = 8787) {
        prefs.edit()
            .putString(KEY_ROLE, UserRole.ADMIN.name)
            .putString(KEY_ADMIN_ROOM_NAME, roomName.trim())
            .putString(KEY_ADMIN_JOIN_CODE, joinCode)
            .putString(KEY_ADMIN_TOKEN, token)
            .putInt(KEY_ADMIN_PORT, port)
            .apply()
    }

    fun addAdminRouterFingerprint(fp: String) {
        val updated = (prefs.getStringSet(KEY_ADMIN_ROUTER_FPS, emptySet()) ?: emptySet()).toMutableSet()
        updated.add(fp)
        prefs.edit()
            .putStringSet(KEY_ADMIN_ROUTER_FPS, updated)
            .putBoolean(KEY_ADMIN_ENFORCE_HOME, true)
            .apply()
    }

    fun clearAdminRouterFingerprints() {
        prefs.edit()
            .putStringSet(KEY_ADMIN_ROUTER_FPS, emptySet())
            .putBoolean(KEY_ADMIN_ENFORCE_HOME, false)
            .apply()
    }

    fun saveAdminEnforceHome(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ADMIN_ENFORCE_HOME, enabled).apply()
    }

    fun saveAdminWifiCredentials(ssid: String, password: String) {
        prefs.edit()
            .putString(KEY_ADMIN_WIFI_SSID, ssid.trim())
            .putString(KEY_ADMIN_WIFI_PASS, password)
            .apply()
    }

    fun saveMemberInvite(invite: NetworkInvite) {
        val obj = JSONObject().apply {
            put("roomName", invite.roomName)
            put("joinCode", invite.joinCode)
            put("hostIp", invite.hostIp)
            put("port", invite.port)
            put("token", invite.token)
            put("wifiSsid", invite.wifiSsid)
            put("wifiPassword", invite.wifiPassword)
        }
        prefs.edit()
            .putString(KEY_ROLE, UserRole.MEMBER.name)
            .putString(KEY_MEMBER_INVITE, obj.toString())
            .apply()
    }

    fun clearRole() {
        prefs.edit()
            .putString(KEY_ROLE, UserRole.NONE.name)
            .remove(KEY_MEMBER_INVITE)
            .apply()
    }

    fun saveAdminMembers(members: List<RemoteMember>) {
        val arr = JSONArray()
        members.forEach { m ->
            val appsArr = JSONArray()
            m.topApps.forEach { a ->
                appsArr.put(JSONObject().apply {
                    put("pkg", a.packageName)
                    put("name", a.appName)
                    put("bytes", a.bytes)
                })
            }
            val blockedArr = JSONArray()
            m.policy.blockedPackages.forEach { blockedArr.put(it) }
            val fpsArr = JSONArray()
            m.policy.routerFingerprints.forEach { fpsArr.put(it) }

            val policyObj = JSONObject().apply {
                put("dailyLimitBytes", m.policy.dailyLimitBytes)
                put("throttleKbps", m.policy.throttleKbps)
                put("actionOnLimit", m.policy.actionOnLimit.name)
                put("autoEnforce", m.policy.autoEnforce)
                put("cycle", m.policy.cycle.name)
                put("resetHour", m.policy.resetHour)
                put("blockedPackages", blockedArr)
                put("routerFingerprints", fpsArr)
                put("enforceOnlyAtHome", m.policy.enforceOnlyAtHome)
            }
            arr.put(JSONObject().apply {
                put("deviceId", m.deviceId)
                put("name", m.name)
                put("usedBytes", m.usedBytes)
                put("activeMode", m.activeMode.name)
                put("isOnWifi", m.isOnWifi)
                put("isAtHome", m.isAtHome)
                put("tamperAlert", m.tamperAlert)
                put("hasUsagePermission", m.hasUsagePermission)
                put("hasVpnPermission", m.hasVpnPermission)
                put("lastSeenMs", m.lastSeenMs)
                put("topApps", appsArr)
                put("policy", policyObj)
            })
        }
        prefs.edit().putString(KEY_ADMIN_MEMBERS, arr.toString()).apply()
    }

    fun loadAdminMembers(): List<RemoteMember> {
        val raw = prefs.getString(KEY_ADMIN_MEMBERS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val p = o.optJSONObject("policy")
                    val policy = if (p != null) {
                        val bArr = p.optJSONArray("blockedPackages")
                        val blocked = if (bArr != null && bArr.length() > 0) {
                            buildSet { for (k in 0 until bArr.length()) add(bArr.getString(k)) }
                        } else EntertainmentPackages.defaultBlocked

                        val fArr = p.optJSONArray("routerFingerprints")
                        val fps = if (fArr != null) {
                            buildSet { for (k in 0 until fArr.length()) add(fArr.getString(k)) }
                        } else emptySet()

                        MemberPolicy(
                            dailyLimitBytes = p.optLong("dailyLimitBytes", 1L * 1024 * 1024 * 1024),
                            throttleKbps = p.optInt("throttleKbps", 256),
                            actionOnLimit = runCatching {
                                EnforcementMode.valueOf(p.optString("actionOnLimit", EnforcementMode.THROTTLE.name))
                            }.getOrDefault(EnforcementMode.THROTTLE),
                            autoEnforce = p.optBoolean("autoEnforce", true),
                            cycle = runCatching {
                                QuotaCycle.valueOf(p.optString("cycle", QuotaCycle.DAILY.name))
                            }.getOrDefault(QuotaCycle.DAILY),
                            resetHour = p.optInt("resetHour", 4).coerceIn(0, 23),
                            blockedPackages = blocked,
                            routerFingerprints = fps,
                            enforceOnlyAtHome = p.optBoolean("enforceOnlyAtHome", false)
                        )
                    } else MemberPolicy()

                    val appsArr = o.optJSONArray("topApps") ?: JSONArray()
                    val apps = buildList {
                        for (j in 0 until appsArr.length()) {
                            val a = appsArr.getJSONObject(j)
                            add(AppUsageItem(a.optString("pkg"), a.optString("name"), a.optLong("bytes")))
                        }
                    }

                    add(
                        RemoteMember(
                            deviceId = o.getString("deviceId"),
                            name = o.optString("name", "جهاز"),
                            usedBytes = o.optLong("usedBytes", 0L),
                            activeMode = runCatching {
                                EnforcementMode.valueOf(o.optString("activeMode", EnforcementMode.OFF.name))
                            }.getOrDefault(EnforcementMode.OFF),
                            isOnWifi = o.optBoolean("isOnWifi", true),
                            isAtHome = o.optBoolean("isAtHome", true),
                            tamperAlert = o.optBoolean("tamperAlert", false),
                            hasUsagePermission = o.optBoolean("hasUsagePermission", false),
                            hasVpnPermission = o.optBoolean("hasVpnPermission", false),
                            topApps = apps,
                            policy = policy,
                            lastSeenMs = o.optLong("lastSeenMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun appendEvent(type: String, title: String, detail: String): List<EventEntry> {
        val current = loadEvents().toMutableList()
        current.add(
            0,
            EventEntry(
                id = System.currentTimeMillis(),
                type = type,
                title = title,
                detail = detail,
                timestampMs = System.currentTimeMillis()
            )
        )
        val trimmed = current.take(120)
        saveEvents(trimmed)
        return trimmed
    }

    fun loadEvents(): List<EventEntry> {
        val raw = prefs.getString(KEY_EVENTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        EventEntry(
                            id = o.optLong("id", i.toLong()),
                            type = o.optString("type", "info"),
                            title = o.optString("title", ""),
                            detail = o.optString("detail", ""),
                            timestampMs = o.optLong("timestampMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun clearEvents() {
        prefs.edit().remove(KEY_EVENTS).apply()
    }

    private fun saveEvents(events: List<EventEntry>) {
        val arr = JSONArray()
        events.forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.id)
                put("type", e.type)
                put("title", e.title)
                put("detail", e.detail)
                put("timestampMs", e.timestampMs)
            })
        }
        prefs.edit().putString(KEY_EVENTS, arr.toString()).apply()
    }

    fun loadConfig(): QuotaConfig {
        val modeName = prefs.getString(KEY_ACTION_MODE, EnforcementMode.THROTTLE.name)
        val mode = runCatching { EnforcementMode.valueOf(modeName ?: "") }
            .getOrDefault(EnforcementMode.THROTTLE)
        val cycle = runCatching {
            QuotaCycle.valueOf(prefs.getString(KEY_CYCLE, QuotaCycle.DAILY.name) ?: QuotaCycle.DAILY.name)
        }.getOrDefault(QuotaCycle.DAILY)

        val baseline = prefs.getLong(KEY_BASELINE_MS, 0L)
        val effectiveBaseline = if (baseline <= 0L) {
            startOfTodayMs().also { prefs.edit().putLong(KEY_BASELINE_MS, it).apply() }
        } else {
            baseline
        }

        val blocked = prefs.getStringSet(KEY_BLOCKED_PKGS, null)
            ?.takeIf { it.isNotEmpty() }
            ?: EntertainmentPackages.defaultBlocked

        val fps = prefs.getStringSet(KEY_ROUTER_FPS, emptySet())?.toSet() ?: emptySet()

        return QuotaConfig(
            dailyLimitBytes = prefs.getLong(KEY_LIMIT_BYTES, 1L * 1024 * 1024 * 1024),
            throttleKbps = prefs.getInt(KEY_THROTTLE_KBPS, 256).coerceIn(32, 10_000),
            quotaActionMode = mode,
            autoEnforce = prefs.getBoolean(KEY_AUTO_ENFORCE, true),
            cycle = cycle,
            resetHour = prefs.getInt(KEY_RESET_HOUR, 4).coerceIn(0, 23),
            resetBaselineTimeMs = effectiveBaseline,
            blockedPackages = blocked,
            routerFingerprints = fps,
            enforceOnlyAtHome = prefs.getBoolean(KEY_ENFORCE_HOME, false)
        )
    }

    fun applyRemotePolicy(policy: MemberPolicy) {
        prefs.edit()
            .putLong(KEY_LIMIT_BYTES, policy.dailyLimitBytes.coerceAtLeast(10L * 1024 * 1024))
            .putInt(KEY_THROTTLE_KBPS, policy.throttleKbps.coerceIn(32, 10_000))
            .putString(KEY_ACTION_MODE, policy.actionOnLimit.name)
            .putBoolean(KEY_AUTO_ENFORCE, policy.autoEnforce)
            .putString(KEY_CYCLE, policy.cycle.name)
            .putInt(KEY_RESET_HOUR, policy.resetHour.coerceIn(0, 23))
            .putStringSet(KEY_BLOCKED_PKGS, policy.blockedPackages)
            .putStringSet(KEY_ROUTER_FPS, policy.routerFingerprints)
            .putBoolean(KEY_ENFORCE_HOME, policy.enforceOnlyAtHome)
            .apply()
    }

    fun saveThrottleKbps(kbps: Int) {
        prefs.edit().putInt(KEY_THROTTLE_KBPS, kbps.coerceIn(32, 10_000)).apply()
    }

    fun resetBaselineNow(): Long {
        val now = System.currentTimeMillis()
        prefs.edit().putLong(KEY_BASELINE_MS, now).apply()
        return now
    }

    fun saveActiveManualMode(mode: EnforcementMode) {
        prefs.edit().putString(KEY_ACTIVE_MODE, mode.name).apply()
    }

    fun saveLastHandledCommandId(id: Long) {
        prefs.edit().putLong(KEY_LAST_CMD_ID, id).apply()
    }

    fun getLastHandledCommandId(): Long = prefs.getLong(KEY_LAST_CMD_ID, 0L)

    private fun startOfTodayMs(): Long {
        return Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    companion object {
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_ROLE = "user_role"
        private const val KEY_ADMIN_ROOM_NAME = "admin_room_name"
        private const val KEY_ADMIN_JOIN_CODE = "admin_join_code"
        private const val KEY_ADMIN_TOKEN = "admin_token"
        private const val KEY_ADMIN_PORT = "admin_port"
        private const val KEY_ADMIN_ROUTER_FPS = "admin_router_fps"
        private const val KEY_ADMIN_ENFORCE_HOME = "admin_enforce_home"
        private const val KEY_ADMIN_WIFI_SSID = "admin_wifi_ssid"
        private const val KEY_ADMIN_WIFI_PASS = "admin_wifi_pass"
        private const val KEY_ADMIN_MEMBERS = "admin_members"
        private const val KEY_EVENTS = "event_log"
        private const val KEY_MEMBER_INVITE = "member_invite"
        private const val KEY_LAST_CMD_ID = "last_cmd_id"

        private const val KEY_LIMIT_BYTES = "limit_bytes"
        private const val KEY_THROTTLE_KBPS = "throttle_kbps"
        private const val KEY_ACTION_MODE = "action_mode"
        private const val KEY_AUTO_ENFORCE = "auto_enforce"
        private const val KEY_CYCLE = "quota_cycle"
        private const val KEY_RESET_HOUR = "reset_hour"
        private const val KEY_BASELINE_MS = "baseline_ms"
        private const val KEY_BLOCKED_PKGS = "blocked_pkgs"
        private const val KEY_ROUTER_FPS = "router_fps"
        private const val KEY_ENFORCE_HOME = "enforce_home"
        private const val KEY_ACTIVE_MODE = "active_mode"
    }
}
