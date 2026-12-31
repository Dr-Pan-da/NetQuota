package com.netquota.app.lan

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.netquota.app.MainActivity
import com.netquota.app.data.AppUsageItem
import com.netquota.app.data.CommandType
import com.netquota.app.data.EnforcementMode
import com.netquota.app.data.EntertainmentPackages
import com.netquota.app.data.EventEntry
import com.netquota.app.data.InstantCommand
import com.netquota.app.data.MemberPolicy
import com.netquota.app.data.PrefsManager
import com.netquota.app.data.QuotaCycle
import com.netquota.app.data.RemoteMember
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class AdminServerState(
    val isRunning: Boolean = false,
    val hostIp: String = "",
    val port: Int = 8787,
    val roomName: String = "",
    val joinCode: String = "",
    val token: String = "",
    val routerFingerprints: Set<String> = emptySet(),
    val enforceOnlyAtHome: Boolean = false,
    val wifiSsid: String = "",
    val wifiPassword: String = ""
)

class AdminLanService : Service() {

    private var serverSocket: ServerSocket? = null
    private var discoverySocket: DatagramSocket? = null
    private val running = AtomicBoolean(false)
    private val executor = Executors.newCachedThreadPool()
    private lateinit var prefs: PrefsManager

    override fun onCreate() {
        super.onCreate()
        prefs = PrefsManager(this)
        ensureChannel()
        loadPersistedMembers(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopServer()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val session = prefs.loadSession()
        if (session.adminToken.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground("غرفة «${session.adminRoomName}» متاحة على الواي فاي")
        startServer(session)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopServer()
        super.onDestroy()
    }

    private fun startServer(session: com.netquota.app.data.RoomSession) {
        if (running.get()) {
            val ip = getLocalWifiIpv4()
            _serverState.value = _serverState.value.copy(
                hostIp = ip,
                roomName = session.adminRoomName,
                joinCode = session.adminJoinCode,
                token = session.adminToken,
                routerFingerprints = session.adminRouterFingerprints,
                enforceOnlyAtHome = session.adminEnforceOnlyAtHome,
                wifiSsid = session.adminWifiSsid,
                wifiPassword = session.adminWifiPassword
            )
            return
        }

        val ss = runCatching { ServerSocket(session.adminPort) }.getOrElse { ServerSocket(0) }
        serverSocket = ss
        running.set(true)
        val actualPort = ss.localPort
        val ip = getLocalWifiIpv4()

        _serverState.value = AdminServerState(
            isRunning = true,
            hostIp = ip,
            port = actualPort,
            roomName = session.adminRoomName,
            joinCode = session.adminJoinCode,
            token = session.adminToken,
            routerFingerprints = session.adminRouterFingerprints,
            enforceOnlyAtHome = session.adminEnforceOnlyAtHome,
            wifiSsid = session.adminWifiSsid,
            wifiPassword = session.adminWifiPassword
        )

        executor.execute {
            while (running.get()) {
                try {
                    val client = ss.accept()
                    client.soTimeout = 10_000
                    executor.execute { handleHttpClient(client, session.adminRoomName, session.adminJoinCode, session.adminToken) }
                } catch (_: Exception) {
                    if (running.get()) Log.w(TAG, "LAN server accept error")
                }
            }
        }
        startDiscoveryResponder(session.adminRoomName, session.adminJoinCode, actualPort, session.adminToken)
        Log.i(TAG, "Admin LAN Server running on $ip:$actualPort (discovery UDP:$DISCOVERY_PORT)")
    }

    private fun startDiscoveryResponder(roomName: String, joinCode: String, httpPort: Int, token: String) {
        val ds = runCatching {
            DatagramSocket(DISCOVERY_PORT).apply { broadcast = true }
        }.getOrNull() ?: return
        discoverySocket = ds

        val normalizedCode = normalizeCode(joinCode)
        executor.execute {
            val buf = ByteArray(1024)
            while (running.get()) {
                try {
                    val pkt = DatagramPacket(buf, buf.size)
                    ds.receive(pkt)
                    val msg = String(pkt.data, 0, pkt.length, Charsets.UTF_8).trim()
                    if (msg.startsWith(DISCOVERY_PREFIX)) {
                        val requestedCode = normalizeCode(msg.removePrefix(DISCOVERY_PREFIX))
                        if (requestedCode == normalizedCode || requestedCode == "ANY") {
                            val replyObj = JSONObject().apply {
                                put("ok", true)
                                put("roomName", roomName)
                                put("joinCode", joinCode)
                                put("hostIp", getLocalWifiIpv4())
                                put("port", httpPort)
                                put("token", token)
                            }
                            val replyBytes = replyObj.toString().toByteArray(Charsets.UTF_8)
                            ds.send(DatagramPacket(replyBytes, replyBytes.size, pkt.address, pkt.port))
                        }
                    }
                } catch (_: Exception) {
                    if (!running.get()) break
                }
            }
        }
    }

    private fun stopServer() {
        if (!running.compareAndSet(true, false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { discoverySocket?.close() }
        discoverySocket = null
        executor.shutdownNow()
        _serverState.value = _serverState.value.copy(isRunning = false)
    }

    private fun handleHttpClient(socket: Socket, roomName: String, expectedJoinCode: String, expectedToken: String) {
        socket.use { s ->
            val input = BufferedInputStream(s.getInputStream())
            val output = s.getOutputStream()

            val req = readHttpRequest(input) ?: return
            when (req.path) {
                "/api/ping" -> {
                    sendJson(output, 200, JSONObject().put("ok", true).put("roomName", roomName))
                }

                "/api/join" -> {
                    val body = runCatching { JSONObject(req.body) }.getOrNull()
                    if (body == null || body.optString("token") != expectedToken) {
                        sendJson(output, 403, JSONObject().put("ok", false).put("error", "invalid_token"))
                        return
                    }
                    handleJoinSuccess(output, roomName, expectedJoinCode, expectedToken, body)
                }

                "/api/join-by-code" -> {
                    val body = runCatching { JSONObject(req.body) }.getOrNull()
                    val code = normalizeCode(body?.optString("joinCode").orEmpty())
                    if (body == null || code != normalizeCode(expectedJoinCode)) {
                        sendJson(output, 403, JSONObject().put("ok", false).put("error", "invalid_code"))
                        return
                    }
                    handleJoinSuccess(output, roomName, expectedJoinCode, expectedToken, body)
                }

                "/api/heartbeat" -> {
                    val body = runCatching { JSONObject(req.body) }.getOrNull()
                    if (body == null || body.optString("token") != expectedToken) {
                        sendJson(output, 403, JSONObject().put("ok", false).put("error", "invalid_token"))
                        return
                    }
                    val deviceId = body.optString("deviceId").trim()
                    if (deviceId.isBlank()) {
                        sendJson(output, 400, JSONObject().put("ok", false).put("error", "missing_device_id"))
                        return
                    }

                    val existing = membersMap[deviceId] ?: RemoteMember(
                        deviceId = deviceId,
                        name = body.optString("name", "عضو").trim().ifBlank { "عضو" }
                    )

                    val topAppsArr = body.optJSONArray("topApps") ?: JSONArray()
                    val topApps = buildList {
                        for (i in 0 until topAppsArr.length()) {
                            val a = topAppsArr.optJSONObject(i) ?: continue
                            add(AppUsageItem(a.optString("pkg"), a.optString("name"), a.optLong("bytes", 0L)))
                        }
                    }

                    val activeMode = runCatching {
                        EnforcementMode.valueOf(body.optString("activeMode", EnforcementMode.OFF.name))
                    }.getOrDefault(EnforcementMode.OFF)

                    val usedBytes = body.optLong("usedBytes", existing.usedBytes)
                    val tamperAlert = body.optBoolean("tamperAlert", false)
                    val isAtHome = body.optBoolean("isAtHome", true)

                    // Log tamper or quota hit transitions
                    if (tamperAlert && !existing.tamperAlert) {
                        logEvent(this, "tamper", "تنبيه سحب صلاحيات", "${existing.name} أوقف صلاحية الحماية أو الاستهلاك أثناء الاتصال بالمنزل")
                    }
                    if (usedBytes >= existing.policy.dailyLimitBytes && existing.usedBytes < existing.policy.dailyLimitBytes) {
                        logEvent(this, "quota_hit", "تجاوز الكوتة", "${existing.name} استهلك حصته المحددة")
                    }

                    val commandToSend = existing.pendingCommand
                    val updated = existing.copy(
                        name = body.optString("name", existing.name).trim().ifBlank { existing.name },
                        usedBytes = usedBytes,
                        activeMode = activeMode,
                        isOnWifi = body.optBoolean("isOnWifi", true),
                        isAtHome = isAtHome,
                        tamperAlert = tamperAlert,
                        hasUsagePermission = body.optBoolean("hasUsagePermission", false),
                        hasVpnPermission = body.optBoolean("hasVpnPermission", false),
                        topApps = topApps,
                        pendingCommand = null,
                        lastSeenMs = System.currentTimeMillis()
                    )
                    membersMap[deviceId] = updated
                    persistAndEmit()

                    val session = prefs.loadSession()
                    val effectivePolicy = updated.policy.copy(
                        routerFingerprints = session.adminRouterFingerprints,
                        enforceOnlyAtHome = session.adminEnforceOnlyAtHome
                    )

                    val resp = JSONObject().apply {
                        put("ok", true)
                        put("roomName", roomName)
                        put("policy", policyToJson(effectivePolicy))
                        if (commandToSend != null && commandToSend.type != CommandType.NONE) {
                            put("command", JSONObject().apply {
                                put("id", commandToSend.id)
                                put("type", commandToSend.type.name)
                                put("message", commandToSend.message)
                                put("throttleKbps", commandToSend.throttleKbps)
                            })
                        }
                    }
                    sendJson(output, 200, resp)
                }

                else -> sendJson(output, 404, JSONObject().put("ok", false).put("error", "not_found"))
            }
        }
    }

    private fun handleJoinSuccess(
        output: OutputStream,
        roomName: String,
        joinCode: String,
        token: String,
        body: JSONObject
    ) {
        val deviceId = body.optString("deviceId").trim()
        val name = body.optString("name", "عضو").trim().ifBlank { "عضو" }
        if (deviceId.isBlank()) {
            sendJson(output, 400, JSONObject().put("ok", false).put("error", "missing_device_id"))
            return
        }
        val isNew = !membersMap.containsKey(deviceId)
        val existing = membersMap[deviceId]
        val member = (existing ?: RemoteMember(deviceId = deviceId, name = name)).copy(
            name = name,
            lastSeenMs = System.currentTimeMillis(),
            isOnWifi = true
        )
        membersMap[deviceId] = member
        persistAndEmit()
        if (isNew) {
            logEvent(this, "join", "انضمام جهاز جديد", "انضم «$name» إلى شبكة «$roomName»")
        }

        val session = prefs.loadSession()
        val effectivePolicy = member.policy.copy(
            routerFingerprints = session.adminRouterFingerprints,
            enforceOnlyAtHome = session.adminEnforceOnlyAtHome
        )

        val resp = JSONObject().apply {
            put("ok", true)
            put("roomName", roomName)
            put("joinCode", joinCode)
            put("token", token)
            put("wifiSsid", session.adminWifiSsid)
            put("wifiPassword", session.adminWifiPassword)
            put("policy", policyToJson(effectivePolicy))
        }
        sendJson(output, 200, resp)
    }

    private fun normalizeCode(raw: String): String =
        raw.trim().uppercase().replace("NQ-", "").replace("NQ", "").replace("-", "").replace(" ", "")

    private data class HttpReq(val method: String, val path: String, val body: String)

    private fun readHttpRequest(input: BufferedInputStream): HttpReq? {
        val headerOut = ByteArrayOutputStream()
        var prev1 = 0
        var prev2 = 0
        var prev3 = 0
        while (true) {
            val b = input.read()
            if (b < 0) return null
            headerOut.write(b)
            if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) break
            if (headerOut.size() > 16_384) return null
            prev3 = prev2
            prev2 = prev1
            prev1 = b
        }

        val headerStr = headerOut.toString(Charsets.UTF_8.name())
        val lines = headerStr.split("\r\n")
        val requestLine = lines.firstOrNull()?.split(" ") ?: return null
        if (requestLine.size < 2) return null
        val path = requestLine[1].substringBefore('?')

        var contentLength = 0
        for (i in 1 until lines.size) {
            val line = lines[i]
            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
            }
        }

        val bodyBytes = ByteArray(contentLength.coerceIn(0, 262_144))
        var offset = 0
        while (offset < bodyBytes.size) {
            val n = input.read(bodyBytes, offset, bodyBytes.size - offset)
            if (n < 0) break
            offset += n
        }
        return HttpReq(requestLine[0], path, String(bodyBytes, 0, offset, Charsets.UTF_8))
    }

    private fun sendJson(output: OutputStream, status: Int, json: JSONObject) {
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        val reason = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            403 -> "Forbidden"
            else -> "Not Found"
        }
        val headers = "HTTP/1.1 $status $reason\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        output.write(headers.toByteArray(Charsets.US_ASCII))
        output.write(bytes)
        output.flush()
    }

    private fun policyToJson(p: MemberPolicy): JSONObject = JSONObject().apply {
        put("dailyLimitBytes", p.dailyLimitBytes)
        put("throttleKbps", p.throttleKbps)
        put("actionOnLimit", p.actionOnLimit.name)
        put("autoEnforce", p.autoEnforce)
        put("cycle", p.cycle.name)
        put("resetHour", p.resetHour)
        put("blockedPackages", JSONArray().apply { p.blockedPackages.forEach { put(it) } })
        put("routerFingerprints", JSONArray().apply { p.routerFingerprints.forEach { put(it) } })
        put("enforceOnlyAtHome", p.enforceOnlyAtHome)
    }

    private fun persistAndEmit() {
        val list = membersMap.values.sortedByDescending { it.lastSeenMs }
        prefs.saveAdminMembers(list)
        _members.value = list
    }

    private fun startAsForeground(text: String) {
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("NetQuota — لوحة الأدمن")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_share)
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

    private fun ensureChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "خادم الأدمن المحلي", NotificationManager.IMPORTANCE_LOW)
        )
    }

    companion object {
        private const val TAG = "AdminLanService"
        private const val CHANNEL_ID = "netquota_admin_lan"
        private const val NOTIF_ID = 2001
        const val ACTION_START = "com.netquota.app.ADMIN_START"
        const val ACTION_STOP = "com.netquota.app.ADMIN_STOP"
        const val DISCOVERY_PORT = 8788
        const val DISCOVERY_PREFIX = "NETQUOTA_DISCOVER|"

        private val cmdSeq = AtomicLong(System.currentTimeMillis())
        private val membersMap = ConcurrentHashMap<String, RemoteMember>()

        private val _members = MutableStateFlow<List<RemoteMember>>(emptyList())
        val members: StateFlow<List<RemoteMember>> = _members.asStateFlow()

        private val _events = MutableStateFlow<List<EventEntry>>(emptyList())
        val events: StateFlow<List<EventEntry>> = _events.asStateFlow()

        private val _serverState = MutableStateFlow(AdminServerState())
        val serverState: StateFlow<AdminServerState> = _serverState.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, AdminLanService::class.java).apply { action = ACTION_START }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, AdminLanService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }

        fun loadPersistedMembers(context: Context) {
            val prefs = PrefsManager(context)
            if (membersMap.isEmpty()) {
                prefs.loadAdminMembers().forEach { membersMap[it.deviceId] = it }
                _members.value = membersMap.values.sortedByDescending { it.lastSeenMs }
            }
            if (_events.value.isEmpty()) {
                _events.value = prefs.loadEvents()
            }
            val s = prefs.loadSession()
            _serverState.value = _serverState.value.copy(
                roomName = s.adminRoomName,
                joinCode = s.adminJoinCode,
                token = s.adminToken,
                routerFingerprints = s.adminRouterFingerprints,
                enforceOnlyAtHome = s.adminEnforceOnlyAtHome,
                wifiSsid = s.adminWifiSsid,
                wifiPassword = s.adminWifiPassword
            )
        }

        fun updateMemberPolicy(context: Context, deviceId: String, policy: MemberPolicy) {
            val existing = membersMap[deviceId] ?: return
            membersMap[deviceId] = existing.copy(policy = policy)
            val list = membersMap.values.sortedByDescending { it.lastSeenMs }
            PrefsManager(context).saveAdminMembers(list)
            _members.value = list
            logEvent(context, "policy", "تعديل سياسة", "تم تحديث كوتة وسرعة «${existing.name}» (${policy.cycle.labelAr} / ${policy.actionOnLimit.labelAr})")
        }

        fun sendCommand(
            context: Context,
            deviceId: String,
            type: CommandType,
            message: String = "",
            throttleKbps: Int = 256
        ) {
            val existing = membersMap[deviceId] ?: return
            val cmd = InstantCommand(
                id = cmdSeq.incrementAndGet(),
                type = type,
                message = message,
                throttleKbps = throttleKbps
            )
            membersMap[deviceId] = existing.copy(pendingCommand = cmd)
            val list = membersMap.values.sortedByDescending { it.lastSeenMs }
            PrefsManager(context).saveAdminMembers(list)
            _members.value = list
            logEvent(context, "command", "أمر فوري", "تم إرسال «${type.labelAr}» إلى «${existing.name}»")
        }

        fun removeMember(context: Context, deviceId: String) {
            val name = membersMap.remove(deviceId)?.name ?: "جهاز"
            val list = membersMap.values.sortedByDescending { it.lastSeenMs }
            PrefsManager(context).saveAdminMembers(list)
            _members.value = list
            logEvent(context, "policy", "إزالة جهاز", "تمت إزالة «$name» من الغرفة")
        }

        fun logEvent(context: Context, type: String, title: String, detail: String) {
            _events.value = PrefsManager(context).appendEvent(type, title, detail)
        }

        fun clearEvents(context: Context) {
            PrefsManager(context).clearEvents()
            _events.value = emptyList()
        }

        fun refreshServerMetadata(context: Context) {
            val s = PrefsManager(context).loadSession()
            _serverState.value = _serverState.value.copy(
                hostIp = getLocalWifiIpv4(),
                routerFingerprints = s.adminRouterFingerprints,
                enforceOnlyAtHome = s.adminEnforceOnlyAtHome,
                wifiSsid = s.adminWifiSsid,
                wifiPassword = s.adminWifiPassword
            )
        }

        fun getLocalWifiIpv4(): String {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces().toList()
                val preferred = interfaces.filter {
                    it.isUp && !it.isLoopback && (it.name.startsWith("wlan") || it.name.startsWith("ap"))
                } + interfaces.filter { it.isUp && !it.isLoopback }

                for (iface in preferred) {
                    for (addr in iface.inetAddresses.toList()) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                            return addr.hostAddress ?: continue
                        }
                    }
                }
                "0.0.0.0"
            }.getOrDefault("0.0.0.0")
        }
    }
}
