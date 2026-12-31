package com.netquota.app.lan

import com.netquota.app.data.AppUsageItem
import com.netquota.app.data.CommandType
import com.netquota.app.data.EnforcementMode
import com.netquota.app.data.InstantCommand
import com.netquota.app.data.MemberPolicy
import com.netquota.app.data.NetworkInvite
import org.json.JSONArray
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

data class HeartbeatResult(
    val connected: Boolean,
    val roomName: String = "",
    val policy: MemberPolicy? = null,
    val command: InstantCommand? = null,
    val resolvedInvite: NetworkInvite? = null,
    val error: String? = null
)

object MemberLanClient {

    /**
     * Broadcasts a UDP discovery packet on the local Wi-Fi network so the Member
     * only has to type the 4-digit room code (e.g. NQ-4821 or 4821).
     */
    fun discoverAdminByCode(joinCode: String, timeoutMs: Int = 2_500): NetworkInvite? {
        return runCatching {
            val clean = joinCode.trim().uppercase()
            val msg = "${AdminLanService.DISCOVERY_PREFIX}$clean".toByteArray(Charsets.UTF_8)
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = timeoutMs
                val targets = listOf("255.255.255.255")
                for (ip in targets) {
                    val pkt = DatagramPacket(
                        msg,
                        msg.size,
                        InetAddress.getByName(ip),
                        AdminLanService.DISCOVERY_PORT
                    )
                    runCatching { socket.send(pkt) }
                }
                val buf = ByteArray(2048)
                val respPkt = DatagramPacket(buf, buf.size)
                socket.receive(respPkt)
                val obj = JSONObject(String(respPkt.data, 0, respPkt.length, Charsets.UTF_8))
                if (!obj.optBoolean("ok", false)) return null
                val hostIp = obj.optString("hostIp").ifBlank { respPkt.address.hostAddress.orEmpty() }
                val port = obj.optInt("port", 8787)
                val token = obj.optString("token")
                if (hostIp.isBlank() || token.isBlank()) return null
                NetworkInvite(
                    roomName = obj.optString("roomName", "شبكة المنزل"),
                    joinCode = obj.optString("joinCode", clean),
                    hostIp = hostIp,
                    port = port,
                    token = token
                )
            }
        }.getOrNull()
    }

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
        return postJson("http://${invite.hostIp}:${invite.port}/api/join", payload, invite)
    }

    fun joinByCode(
        hostIp: String,
        port: Int,
        joinCode: String,
        deviceId: String,
        displayName: String
    ): HeartbeatResult {
        val payload = JSONObject().apply {
            put("joinCode", joinCode.trim())
            put("deviceId", deviceId)
            put("name", displayName)
        }
        val base = NetworkInvite(
            roomName = "شبكة المنزل",
            joinCode = joinCode.trim().uppercase(),
            hostIp = hostIp.trim(),
            port = port,
            token = ""
        )
        return postJson("http://${hostIp.trim()}:$port/api/join-by-code", payload, base)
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

    private fun postJson(
        urlStr: String,
        payload: JSONObject,
        baseInvite: NetworkInvite? = null
    ): HeartbeatResult {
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

            val resolved = if (baseInvite != null) {
                val returnedToken = obj.optString("token").ifBlank { baseInvite.token }
                val returnedRoom = obj.optString("roomName").ifBlank { baseInvite.roomName }
                val returnedCode = obj.optString("joinCode").ifBlank { baseInvite.joinCode }
                baseInvite.copy(
                    roomName = returnedRoom,
                    joinCode = returnedCode,
                    token = returnedToken
                )
            } else null

            HeartbeatResult(
                connected = true,
                roomName = obj.optString("roomName", ""),
                policy = policy,
                command = cmd,
                resolvedInvite = resolved
            )
        }.getOrElse {
            HeartbeatResult(connected = false, error = it.message ?: "network_error")
        }
    }
}
