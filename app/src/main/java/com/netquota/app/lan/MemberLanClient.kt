package com.netquota.app.lan

import com.netquota.app.data.AppUsageItem
import com.netquota.app.data.CommandType
import com.netquota.app.data.EnforcementMode
import com.netquota.app.data.InstantCommand
import com.netquota.app.data.MemberPolicy
import com.netquota.app.data.NetworkInvite
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class HeartbeatResult(
    val connected: Boolean,
    val roomName: String = "",
    val policy: MemberPolicy? = null,
    val command: InstantCommand? = null,
    val error: String? = null
)

object MemberLanClient {

    fun joinRoom(
        invite: NetworkInvite,
        deviceId: String,
        displayName: String
    ): HeartbeatResult {
        val payload = JSONObject().apply {
            put("token", invite.token)
            put("deviceId", deviceId)
            put("name", displayName)
        }
        return postJson("http://${invite.hostIp}:${invite.port}/api/join", payload)
    }

    fun sendHeartbeat(
        invite: NetworkInvite,
        deviceId: String,
        displayName: String,
        usedBytes: Long,
        activeMode: EnforcementMode,
        isOnWifi: Boolean,
        hasUsagePermission: Boolean,
        hasVpnPermission: Boolean,
        topApps: List<AppUsageItem>
    ): HeartbeatResult {
        val appsArr = JSONArray()
        topApps.forEach { app ->
            appsArr.put(JSONObject().apply {
                put("pkg", app.packageName)
                put("name", app.appName)
                put("bytes", app.bytes)
            })
        }
        val payload = JSONObject().apply {
            put("token", invite.token)
            put("deviceId", deviceId)
            put("name", displayName)
            put("usedBytes", usedBytes)
            put("activeMode", activeMode.name)
            put("isOnWifi", isOnWifi)
            put("hasUsagePermission", hasUsagePermission)
            put("hasVpnPermission", hasVpnPermission)
            put("topApps", appsArr)
        }
        return postJson("http://${invite.hostIp}:${invite.port}/api/heartbeat", payload)
    }

    private fun postJson(urlStr: String, payload: JSONObject): HeartbeatResult {
        return runCatching {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 4_000
                readTimeout = 4_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            conn.outputStream.use { os ->
                os.write(payload.toString().toByteArray(Charsets.UTF_8))
                os.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: "{}"
            conn.disconnect()

            val obj = JSONObject(text)
            if (code !in 200..299 || !obj.optBoolean("ok", false)) {
                return HeartbeatResult(
                    connected = false,
                    error = obj.optString("error", "http_$code")
                )
            }

            val policy = obj.optJSONObject("policy")?.let { p ->
                MemberPolicy(
                    dailyLimitBytes = p.optLong("dailyLimitBytes", 1L * 1024 * 1024 * 1024),
                    throttleKbps = p.optInt("throttleKbps", 256),
                    actionOnLimit = runCatching {
                        EnforcementMode.valueOf(p.optString("actionOnLimit", EnforcementMode.THROTTLE.name))
                    }.getOrDefault(EnforcementMode.THROTTLE),
                    autoEnforce = p.optBoolean("autoEnforce", true)
                )
            }

            val cmd = obj.optJSONObject("command")?.let { c ->
                InstantCommand(
                    id = c.optLong("id", 0L),
                    type = runCatching {
                        CommandType.valueOf(c.optString("type", CommandType.NONE.name))
                    }.getOrDefault(CommandType.NONE),
                    message = c.optString("message", ""),
                    throttleKbps = c.optInt("throttleKbps", 256)
                )
            }

            HeartbeatResult(
                connected = true,
                roomName = obj.optString("roomName", ""),
                policy = policy,
                command = cmd
            )
        }.getOrElse {
            HeartbeatResult(connected = false, error = it.message ?: "network_error")
        }
    }
}
