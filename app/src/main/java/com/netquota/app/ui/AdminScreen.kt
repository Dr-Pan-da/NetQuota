package com.netquota.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netquota.app.data.CommandType
import com.netquota.app.data.EnforcementMode
import com.netquota.app.data.EntertainmentPackages
import com.netquota.app.data.EventEntry
import com.netquota.app.data.MemberPolicy
import com.netquota.app.data.NetworkInvite
import com.netquota.app.data.QuotaCycle
import com.netquota.app.data.RemoteMember
import com.netquota.app.lan.AdminServerState
import com.netquota.app.lan.QrHelper
import com.netquota.app.ui.theme.AccentPrimary
import com.netquota.app.ui.theme.BgDark
import com.netquota.app.ui.theme.BorderSubtle
import com.netquota.app.ui.theme.StatusDanger
import com.netquota.app.ui.theme.StatusHealthy
import com.netquota.app.ui.theme.StatusWarning
import com.netquota.app.ui.theme.SurfaceCard
import com.netquota.app.ui.theme.SurfaceElevated
import com.netquota.app.ui.theme.TextPrimary
import com.netquota.app.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun AdminScreen(
    adminName: String,
    serverState: AdminServerState,
    members: List<RemoteMember>,
    events: List<EventEntry>,
    onUpdatePolicy: (deviceId: String, policy: MemberPolicy) -> Unit,
    onSendCommand: (deviceId: String, type: CommandType, message: String, throttleKbps: Int) -> Unit,
    onRemoveMember: (deviceId: String) -> Unit,
    onAddRouterFingerprint: () -> Unit,
    onClearRouterFingerprints: () -> Unit,
    onToggleEnforceHome: (Boolean) -> Unit,
    onSaveWifiCredentials: (ssid: String, password: String) -> Unit,
    onClearEvents: () -> Unit,
    onRestartServer: () -> Unit,
    onExitRole: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedMemberId by remember { mutableStateOf<String?>(null) }
    val selectedMember = members.firstOrNull { it.deviceId == selectedMemberId }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = serverState.roomName.ifBlank { "غرفة الأدمن" },
                        color = TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "الأدمن: $adminName • كود: ${serverState.joinCode} • v1.0",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
                Row {
                    IconButton(onClick = onRestartServer) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "تحديث الخادم", tint = TextSecondary)
                    }
                    IconButton(onClick = onExitRole) {
                        Icon(Icons.Rounded.Logout, contentDescription = "تغيير الدور", tint = TextSecondary)
                    }
                }
            }

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = SurfaceCard,
                contentColor = AccentPrimary
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("الأجهزة (${members.size})", fontSize = 13.sp) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("الراوتر و QR", fontSize = 13.sp) }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("الأحداث (${events.size})", fontSize = 13.sp) }
                )
            }

            when (selectedTab) {
                0 -> AdminMembersTab(
                    serverState = serverState,
                    members = members,
                    onShowQr = { selectedTab = 1 },
                    onSelectMember = { selectedMemberId = it }
                )
                1 -> AdminRouterAndQrTab(
                    serverState = serverState,
                    onAddRouterFingerprint = onAddRouterFingerprint,
                    onClearRouterFingerprints = onClearRouterFingerprints,
                    onToggleEnforceHome = onToggleEnforceHome,
                    onSaveWifiCredentials = onSaveWifiCredentials
                )
                2 -> AdminEventsTab(
                    events = events,
                    onClearEvents = onClearEvents
                )
            }
        }

        if (selectedMember != null) {
            MemberControlDialog(
                member = selectedMember,
                onDismiss = { selectedMemberId = null },
                onSavePolicy = { policy -> onUpdatePolicy(selectedMember.deviceId, policy) },
                onSendCommand = { type, msg, kbps -> onSendCommand(selectedMember.deviceId, type, msg, kbps) },
                onRemove = {
                    onRemoveMember(selectedMember.deviceId)
                    selectedMemberId = null
                }
            )
        }
    }
}

@Composable
private fun AdminMembersTab(
    serverState: AdminServerState,
    members: List<RemoteMember>,
    onShowQr: () -> Unit,
    onSelectMember: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionCard {
                StatusBadge(
                    text = if (serverState.isRunning && serverState.hostIp != "0.0.0.0") {
                        "متاح على الواي فاي (${serverState.hostIp}:${serverState.port})"
                    } else {
                        "تأكد من اتصال الواي فاي"
                    },
                    color = if (serverState.isRunning && serverState.hostIp != "0.0.0.0") StatusHealthy else StatusWarning
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "متصل الآن: ${members.count { it.isOnline }} من ${members.size} • بصمات الراوتر: ${serverState.routerFingerprints.size}",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onShowQr,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentPrimary)
                ) {
                    Icon(Icons.Rounded.QrCode2, null, tint = Color(0xFF06101C))
                    Spacer(Modifier.width(8.dp))
                    Text("إضافة جهاز جديد (QR / كود)", color = Color(0xFF06101C), fontWeight = FontWeight.Bold)
                }
            }
        }

        if (members.isEmpty()) {
            item {
                SectionCard {
                    Text(
                        "لسه مفيش أجهزة انضمت. افتح تبويب «الراوتر و QR» وامسح الكود من موبايل العضو.",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            items(members, key = { it.deviceId }) { member ->
                MemberSummaryCard(member = member, onClick = { onSelectMember(member.deviceId) })
            }
        }
    }
}

@Composable
private fun AdminRouterAndQrTab(
    serverState: AdminServerState,
    onAddRouterFingerprint: () -> Unit,
    onClearRouterFingerprints: () -> Unit,
    onToggleEnforceHome: (Boolean) -> Unit,
    onSaveWifiCredentials: (String, String) -> Unit
) {
    var wifiSsid by remember(serverState.wifiSsid) { mutableStateOf(serverState.wifiSsid) }
    var wifiPass by remember(serverState.wifiPassword) { mutableStateOf(serverState.wifiPassword) }

    val invite = remember(serverState) {
        NetworkInvite(
            roomName = serverState.roomName,
            joinCode = serverState.joinCode,
            hostIp = serverState.hostIp,
            port = serverState.port,
            token = serverState.token
        )
    }
    val qrBitmap = remember(invite) {
        QrHelper.generateQrBitmap(QrHelper.encodeInvite(invite), sizePx = 900)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionCard(title = "بوابة الانضمام (QR وكود الغرفة)") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "QR Code",
                            modifier = Modifier
                                .size(240.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .padding(10.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("كود الغرفة: ${serverState.joinCode}", color = AccentPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("IP الأدمن: ${serverState.hostIp}:${serverState.port}", color = TextSecondary, fontSize = 12.sp)
                }
            }
        }

        item {
            SectionCard(title = "بصمة راوتر المنزل (دعم 2.4G و 5G)") {
                Text(
                    "بفضل البصمة، القيود بتقف تلقائي أول ما العضو يطلع بره البيت (Mobile Data أو واي فاي تاني). اتصل بـ 2.4G واضغط إضافة، وبعدها لو عندك 5G اتصل بيها واضغط إضافة تاني!",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("تطبيق القيود على راوتر المنزل فقط", color = TextPrimary, fontSize = 13.sp)
                    Switch(
                        checked = serverState.enforceOnlyAtHome,
                        onCheckedChange = onToggleEnforceHome
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "عدد البصمات المسجلة: ${serverState.routerFingerprints.size} ${if (serverState.routerFingerprints.isNotEmpty()) "(${serverState.routerFingerprints.joinToString(", ")})" else ""}",
                    color = AccentPrimary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onAddRouterFingerprint,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentPrimary)
                    ) {
                        Icon(Icons.Rounded.Fingerprint, null, tint = Color(0xFF06101C), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("ربط الشبكة الحالية", color = Color(0xFF06101C), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(onClick = onClearRouterFingerprints) {
                        Text("مسح", fontSize = 12.sp)
                    }
                }
            }
        }

        item {
            SectionCard(title = "مشاركة الواي فاي بدون كشف الباسورد (اختياري)") {
                Text(
                    "لو كتبت اسم وباسورد الواي فاي هنا، موبايل العضو هيقترح الاتصال تلقائي عبر Android WifiNetworkSuggestion، ولو مسح التطبيق الشبكة بتتشال معاه.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = wifiSsid,
                    onValueChange = { wifiSsid = it },
                    label = { Text("اسم شبكة الواي فاي (SSID)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = wifiPass,
                    onValueChange = { wifiPass = it },
                    label = { Text("باسورد الواي فاي") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onSaveWifiCredentials(wifiSsid, wifiPass) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = StatusHealthy)
                ) {
                    Text("حفظ بيانات بوابة الواي فاي", color = Color(0xFF06150C), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun AdminEventsTab(
    events: List<EventEntry>,
    onClearEvents: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("سجل الأحداث والتنبيهات", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                if (events.isNotEmpty()) {
                    TextButton(onClick = onClearEvents) {
                        Text("مسح السجل", color = StatusDanger, fontSize = 12.sp)
                    }
                }
            }
        }
        if (events.isEmpty()) {
            item {
                SectionCard {
                    Text("لا توجد أحداث مسجلة حتى الآن.", color = TextSecondary, fontSize = 13.sp)
                }
            }
        } else {
            item {
                SectionCard {
                    events.forEachIndexed { idx, ev ->
                        EventLogRow(ev)
                        if (idx < events.lastIndex) {
                            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemberSummaryCard(member: RemoteMember, onClick: () -> Unit) {
    val limit = member.policy.dailyLimitBytes.coerceAtLeast(1L)
    val ratio = (member.usedBytes.toFloat() / limit.toFloat()).coerceIn(0f, 1f)
    val exceeded = member.usedBytes >= limit
    val statusColor = modeColor(member.activeMode, exceeded)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(1.dp, if (member.tamperAlert) StatusDanger else BorderSubtle, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (member.isOnline) StatusHealthy else TextSecondary)
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(member.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${formatBytes(member.usedBytes)} / ${formatBytes(limit)} • ${member.policy.cycle.labelAr}",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
            StatusBadge(
                text = if (!member.isAtHome) "خارج البيت" else member.activeMode.labelAr,
                color = if (!member.isAtHome) TextSecondary else statusColor
            )
        }

        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { ratio },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = statusColor,
            trackColor = SurfaceElevated
        )

        if (member.tamperAlert) {
            Spacer(Modifier.height(6.dp))
            Text("⚠ تنبيه: تم سحب صلاحية الحماية على هذا الجهاز!", color = StatusDanger, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        } else if (member.topApps.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            val top = member.topApps.first()
            Text("أكثر استهلاك: ${top.appName} (${formatBytes(top.bytes)}) • اضغط للتحكم", color = TextSecondary, fontSize = 11.sp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemberControlDialog(
    member: RemoteMember,
    onDismiss: () -> Unit,
    onSavePolicy: (MemberPolicy) -> Unit,
    onSendCommand: (CommandType, String, Int) -> Unit,
    onRemove: () -> Unit
) {
    var limitBytes by remember(member.deviceId) { mutableLongStateOf(member.policy.dailyLimitBytes) }
    var throttleKbps by remember(member.deviceId) { mutableIntStateOf(member.policy.throttleKbps) }
    var actionMode by remember(member.deviceId) { mutableStateOf(member.policy.actionOnLimit) }
    var autoEnforce by remember(member.deviceId) { mutableStateOf(member.policy.autoEnforce) }
    var cycle by remember(member.deviceId) { mutableStateOf(member.policy.cycle) }
    var resetHour by remember(member.deviceId) { mutableIntStateOf(member.policy.resetHour) }
    var blockedPackages by remember(member.deviceId) { mutableStateOf(member.policy.blockedPackages) }
    var alertText by remember { mutableStateOf("قربت تخلص حصتك!") }

    val limitOptions = listOf(
        100L * 1024 * 1024 to "100 MB",
        500L * 1024 * 1024 to "500 MB",
        1L * 1024 * 1024 * 1024 to "1 GB",
        2L * 1024 * 1024 * 1024 to "2 GB",
        3L * 1024 * 1024 * 1024 to "3 GB",
        5L * 1024 * 1024 * 1024 to "5 GB",
        10L * 1024 * 1024 * 1024 to "10 GB"
    )
    val speedPresets = listOf(64, 128, 256, 512, 1024, 2048, 3072)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(member.name, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("${formatBytes(member.usedBytes)} / ${formatBytes(member.policy.dailyLimitBytes)}", color = TextSecondary, fontSize = 12.sp)
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "إزالة", tint = StatusDanger)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("تحكم فوري عن بُعد:", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { onSendCommand(CommandType.RESTORE, "", throttleKbps) },
                        colors = ButtonDefaults.buttonColors(containerColor = StatusHealthy),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Restore, null, tint = Color(0xFF06150C), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("استعادة", color = Color(0xFF06150C), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onSendCommand(CommandType.THROTTLE, "", throttleKbps) },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentPrimary),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Speed, null, tint = Color(0xFF06101C), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("تهدئة", color = Color(0xFF06101C), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onSendCommand(CommandType.BLOCK_ENTERTAINMENT, "", throttleKbps) },
                        colors = ButtonDefaults.buttonColors(containerColor = StatusWarning),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.WifiOff, null, tint = Color(0xFF1A1002), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("قفل الترفيه", color = Color(0xFF1A1002), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { onSendCommand(CommandType.BLOCK_ALL, "", throttleKbps) },
                        colors = ButtonDefaults.buttonColors(containerColor = StatusDanger),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Block, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("قطع كامل", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                OutlinedTextField(
                    value = alertText,
                    onValueChange = { alertText = it },
                    label = { Text("رسالة تنبيه للعضو", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onSendCommand(CommandType.ALERT, alertText, throttleKbps) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("إرسال تنبيه", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { onSendCommand(CommandType.RESET_COUNTER, "", throttleKbps) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("تصفير العداد", fontSize = 12.sp)
                    }
                }

                HorizontalDivider(color = BorderSubtle)

                Text("دورة التجديد التلقائي:", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuotaCycle.entries.forEach { c ->
                        FilterChip(
                            selected = cycle == c,
                            onClick = { cycle = c },
                            label = { Text(c.labelAr, fontSize = 11.sp) }
                        )
                    }
                }
                Text("ساعة التصفير: $resetHour:00", color = TextSecondary, fontSize = 12.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0, 4, 8, 12, 18).forEach { h ->
                        FilterChip(
                            selected = resetHour == h,
                            onClick = { resetHour = h },
                            label = { Text("$h:00", fontSize = 11.sp) }
                        )
                    }
                }

                Text("الحد الأقصى للباقة:", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    limitOptions.forEach { (bytes, label) ->
                        FilterChip(
                            selected = limitBytes == bytes,
                            onClick = { limitBytes = bytes },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }

                Text("سرعة التهدئة: ${formatKbps(throttleKbps)}", color = AccentPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Slider(
                    value = throttleKbps.toFloat().coerceIn(64f, 4096f),
                    onValueChange = { throttleKbps = it.roundToInt() },
                    valueRange = 64f..4096f
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    speedPresets.forEach { k ->
                        FilterChip(
                            selected = throttleKbps == k,
                            onClick = { throttleKbps = k },
                            label = { Text(formatKbps(k), fontSize = 11.sp) }
                        )
                    }
                }

                Text("الإجراء عند انتهاء الكوتة:", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        EnforcementMode.ALERT_ONLY,
                        EnforcementMode.THROTTLE,
                        EnforcementMode.BLOCK_ENTERTAINMENT,
                        EnforcementMode.BLOCK_ALL
                    ).forEach { m ->
                        FilterChip(
                            selected = actionMode == m,
                            onClick = { actionMode = m },
                            label = { Text(m.labelAr, fontSize = 11.sp) }
                        )
                    }
                }

                Text("تطبيقات الترفيه المحظورة (عند قفل الترفيه):", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                EntertainmentPackages.catalog.forEach { app ->
                    val checked = blockedPackages.contains(app.packageName)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                blockedPackages = if (checked) blockedPackages - app.packageName else blockedPackages + app.packageName
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                blockedPackages = if (isChecked) blockedPackages + app.packageName else blockedPackages - app.packageName
                            }
                        )
                        Text(app.labelAr, color = TextPrimary, fontSize = 12.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("تطبيق تلقائي عند تجاوز الحد", color = TextPrimary, fontSize = 12.sp)
                    Switch(checked = autoEnforce, onCheckedChange = { autoEnforce = it })
                }

                Button(
                    onClick = {
                        onSavePolicy(
                            member.policy.copy(
                                dailyLimitBytes = limitBytes,
                                throttleKbps = throttleKbps,
                                actionOnLimit = actionMode,
                                autoEnforce = autoEnforce,
                                cycle = cycle,
                                resetHour = resetHour,
                                blockedPackages = blockedPackages
                            )
                        )
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentPrimary)
                ) {
                    Text("حفظ السياسة للعضو", color = Color(0xFF06101C), fontWeight = FontWeight.Bold)
                }

                HorizontalDivider(color = BorderSubtle)

                Text("أكثر التطبيقات استهلاكاً عند العضو:", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                if (member.topApps.isEmpty()) {
                    Text("لا توجد بيانات تطبيقات بعد.", color = TextSecondary, fontSize = 12.sp)
                } else {
                    member.topApps.forEach { app ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(app.appName, color = TextPrimary, fontSize = 12.sp)
                            Text(formatBytes(app.bytes), color = AccentPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق", color = TextSecondary) }
        }
    )
}
