package com.netquota.app.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netquota.app.data.AppUsageItem
import com.netquota.app.data.EnforcementMode
import com.netquota.app.data.QuotaConfig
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
import com.netquota.app.vpn.VpnRuntimeState
import kotlin.math.roundToInt

data class DashboardUiState(
    val config: QuotaConfig = QuotaConfig(),
    val usedBytes: Long = 0L,
    val isOnWifi: Boolean = false,
    val hasUsagePermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val hasBatteryExemption: Boolean = false,
    val vpnState: VpnRuntimeState = VpnRuntimeState(),
    val topApps: List<AppUsageItem> = emptyList()
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainScreen(
    state: DashboardUiState,
    onRefresh: () -> Unit,
    onRequestUsagePermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onApplyMode: (EnforcementMode) -> Unit,
    onStopVpn: () -> Unit,
    onThrottleKbpsChange: (Int) -> Unit,
    onQuotaActionChange: (EnforcementMode) -> Unit,
    onDailyLimitChange: (Long) -> Unit,
    onAutoEnforceChange: (Boolean) -> Unit,
    onResetCounter: () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(AccentPrimary.copy(alpha = 0.16f))
                                .border(1.dp, AccentPrimary.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = AccentPrimary)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "NetQuota",
                                color = TextPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "حارس وتحديد سرعة الواي فاي (نسخة محلية)",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "تحديث", tint = TextSecondary)
                    }
                }
            }

            // Permissions Checklist (shown prominently if anything missing)
            if (!state.hasUsagePermission || !state.hasNotificationPermission || !state.hasBatteryExemption) {
                item {
                    SectionCard(title = "الصلاحيات المطلوبة") {
                        if (!state.hasUsagePermission) {
                            PermissionRow(
                                title = "قراءة استهلاك البيانات (Usage Access)",
                                subtitle = "مطلوبة لقراءة عداد الواي فاي. في أندرويد 13–16 اسمح بالإعدادات المقيّدة من معلومات التطبيق (⋮).",
                                granted = false,
                                onClick = onRequestUsagePermission
                            )
                        }
                        if (!state.hasNotificationPermission) {
                            PermissionRow(
                                title = "إشعارات الخدمة",
                                subtitle = "لعرض حالة التهدئة والتنبيه عند نفاد الكوتة.",
                                granted = false,
                                onClick = onRequestNotificationPermission
                            )
                        }
                        if (!state.hasBatteryExemption) {
                            PermissionRow(
                                title = "استثناء توفير البطارية",
                                subtitle = "لضمان عدم إغلاق التطبيق في الخلفية.",
                                granted = false,
                                onClick = onRequestBatteryExemption
                            )
                        }
                    }
                }
            }

            // Usage Arc Gauge Card
            item {
                val limit = state.config.dailyLimitBytes.coerceAtLeast(1L)
                val ratio = (state.usedBytes.toFloat() / limit.toFloat()).coerceIn(0f, 1f)
                val exceeded = state.usedBytes >= limit
                val statusColor = when (state.vpnState.activeMode) {
                    EnforcementMode.BLOCK_ALL -> StatusDanger
                    EnforcementMode.BLOCK_ENTERTAINMENT -> StatusWarning
                    EnforcementMode.THROTTLE -> AccentPrimary
                    EnforcementMode.ALERT_ONLY -> StatusWarning
                    EnforcementMode.OFF -> if (exceeded) StatusDanger else StatusHealthy
                }

                SectionCard {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusBadge(
                                text = if (state.isOnWifi) "متصل بواي فاي" else "خارج الواي فاي",
                                color = if (state.isOnWifi) StatusHealthy else TextSecondary
                            )
                            StatusBadge(
                                text = state.vpnState.activeMode.labelAr,
                                color = statusColor
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(190.dp)) {
                            QuotaArcGauge(progress = ratio, color = statusColor)
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = formatBytes(state.usedBytes),
                                    color = TextPrimary,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "من ${formatBytes(limit)}",
                                    color = TextSecondary,
                                    fontSize = 13.sp
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "${(ratio * 100).roundToInt()}%",
                                    color = statusColor,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        if (state.vpnState.activeMode == EnforcementMode.THROTTLE && state.vpnState.isTunnelRunning) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(SurfaceElevated)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "السرعة المحددة: ${formatKbps(state.vpnState.throttleKbps)}",
                                    color = AccentPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "↓ ${formatRate(state.vpnState.rxBytesPerSec)}  ↑ ${formatRate(state.vpnState.txBytesPerSec)}",
                                    color = TextPrimary,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onResetCounter,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("تصفير العداد", fontSize = 13.sp)
                            }
                            if (state.vpnState.activeMode != EnforcementMode.OFF) {
                                Button(
                                    onClick = onStopVpn,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = StatusHealthy)
                                ) {
                                    Text("استعادة كاملة", color = Color(0xFF06150C), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Instant Control Buttons (Test right away!)
            item {
                SectionCard(title = "التحكم الفوري (للاختبار المباشر)") {
                    Text(
                        text = "تقدر تجرّب أي وضع دلوقتي فوراً من غير ما تستنى الكوتة تخلص:",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onApplyMode(EnforcementMode.THROTTLE) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.vpnState.activeMode == EnforcementMode.THROTTLE) AccentPrimary else SurfaceElevated,
                                contentColor = if (state.vpnState.activeMode == EnforcementMode.THROTTLE) Color(0xFF06101C) else TextPrimary
                            )
                        ) {
                            Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("تهدئة", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = { onApplyMode(EnforcementMode.BLOCK_ENTERTAINMENT) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.vpnState.activeMode == EnforcementMode.BLOCK_ENTERTAINMENT) StatusWarning else SurfaceElevated,
                                contentColor = if (state.vpnState.activeMode == EnforcementMode.BLOCK_ENTERTAINMENT) Color(0xFF1A1002) else TextPrimary
                            )
                        ) {
                            Icon(Icons.Rounded.Wifi, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("قفل الترفيه", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { onApplyMode(EnforcementMode.BLOCK_ALL) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.vpnState.activeMode == EnforcementMode.BLOCK_ALL) StatusDanger else SurfaceElevated,
                            contentColor = if (state.vpnState.activeMode == EnforcementMode.BLOCK_ALL) Color.White else StatusDanger
                        )
                    ) {
                        Icon(Icons.Rounded.Block, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("قطع الإنترنت بالكامل", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Speed Limit Card
            item {
                val presets = listOf(64, 128, 256, 512, 1024, 2048, 3072)
                SectionCard(title = "تحديد سرعة الإنترنت") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formatKbps(state.config.throttleKbps),
                            color = AccentPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = throttleHint(state.config.throttleKbps),
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Slider(
                        value = state.config.throttleKbps.toFloat().coerceIn(64f, 4096f),
                        onValueChange = { onThrottleKbpsChange(it.roundToInt()) },
                        valueRange = 64f..4096f,
                        colors = SliderDefaults.colors(
                            thumbColor = AccentPrimary,
                            activeTrackColor = AccentPrimary
                        )
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { kbps ->
                            FilterChip(
                                selected = state.config.throttleKbps == kbps,
                                onClick = { onThrottleKbpsChange(kbps) },
                                label = { Text(formatKbps(kbps), fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentPrimary.copy(alpha = 0.2f),
                                    selectedLabelColor = AccentPrimary
                                )
                            )
                        }
                    }
                }
            }

            // Daily Quota Settings
            item {
                val limitOptions = listOf(
                    100L * 1024 * 1024 to "100 MB",
                    500L * 1024 * 1024 to "500 MB",
                    1L * 1024 * 1024 * 1024 to "1 GB",
                    2L * 1024 * 1024 * 1024 to "2 GB",
                    3L * 1024 * 1024 * 1024 to "3 GB",
                    5L * 1024 * 1024 * 1024 to "5 GB"
                )
                SectionCard(title = "إعدادات الكوتة التلقائية") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("تطبيق السياسة تلقائياً عند الانتهاء", color = TextPrimary, fontSize = 14.sp)
                            Text("يعمل عند الاتصال بالواي فاي وتجاوز الحد", color = TextSecondary, fontSize = 12.sp)
                        }
                        Switch(
                            checked = state.config.autoEnforce,
                            onCheckedChange = onAutoEnforceChange
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("الحد اليومي:", color = TextSecondary, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        limitOptions.forEach { (bytes, label) ->
                            FilterChip(
                                selected = state.config.dailyLimitBytes == bytes,
                                onClick = { onDailyLimitChange(bytes) },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("الإجراء عند انتهاء الكوتة:", color = TextSecondary, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            EnforcementMode.ALERT_ONLY,
                            EnforcementMode.THROTTLE,
                            EnforcementMode.BLOCK_ENTERTAINMENT,
                            EnforcementMode.BLOCK_ALL
                        ).forEach { mode ->
                            FilterChip(
                                selected = state.config.quotaActionMode == mode,
                                onClick = { onQuotaActionChange(mode) },
                                label = { Text(mode.labelAr, fontSize = 12.sp) }
                            )
                        }
                    }
                }
            }

            // Top Apps Breakdown
            item {
                SectionCard(title = "أكثر التطبيقات استهلاكاً على الواي فاي") {
                    if (!state.hasUsagePermission) {
                        Text(
                            text = "فعّل صلاحية قراءة الاستهلاك لعرض تفاصيل كل تطبيق.",
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    } else if (state.topApps.isEmpty()) {
                        Text(
                            text = "لا توجد بيانات استهلاك مسجلة بعد منذ آخر تصفير للعداد.",
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    } else {
                        val maxBytes = state.topApps.maxOf { it.bytes }.coerceAtLeast(1L)
                        state.topApps.forEachIndexed { idx, app ->
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(app.appName, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    Text(formatBytes(app.bytes), color = AccentPrimary, fontSize = 12.sp)
                                }
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { (app.bytes.toFloat() / maxBytes.toFloat()).coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = AccentPrimary,
                                    trackColor = SurfaceElevated
                                )
                            }
                            if (idx < state.topApps.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    color = BorderSubtle.copy(alpha = 0.5f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String? = null,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
            .padding(16.dp)
    ) {
        if (title != null) {
            Text(
                text = title,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
        }
        content()
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
            contentDescription = null,
            tint = if (granted) StatusHealthy else StatusWarning,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextSecondary, fontSize = 11.sp)
        }
    }
}

@Composable
private fun StatusBadge(text: String, color: Color) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.35f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun QuotaArcGauge(progress: Float, color: Color) {
    Canvas(modifier = Modifier.size(180.dp)) {
        val stroke = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round)
        val diameter = size.minDimension - stroke.width
        val topLeft = Offset(stroke.width / 2f, stroke.width / 2f)
        val arcSize = Size(diameter, diameter)

        drawArc(
            color = SurfaceElevated,
            startAngle = 140f,
            sweepAngle = 260f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke
        )
        drawArc(
            color = color,
            startAngle = 140f,
            sweepAngle = 260f * progress.coerceIn(0f, 1f),
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = stroke
        )
    }
}

private fun formatBytes(bytes: Long): String {
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format("%.2f GB", gb)
        mb >= 1.0 -> String.format("%.1f MB", mb)
        kb >= 1.0 -> String.format("%.0f KB", kb)
        else -> "$bytes B"
    }
}

private fun formatKbps(kbps: Int): String {
    return if (kbps >= 1024) {
        String.format("%.1f Mbps", kbps / 1024.0)
    } else {
        "$kbps Kbps"
    }
}

private fun formatRate(bytesPerSec: Long): String {
    val kbps = (bytesPerSec * 8) / 1000
    return if (kbps >= 1000) String.format("%.1f Mbps", kbps / 1000.0) else "$kbps Kbps"
}

private fun throttleHint(kbps: Int): String = when {
    kbps <= 128 -> "رسائل وتصفح خفيف فقط"
    kbps <= 256 -> "واتساب وتصفح أساسي"
    kbps <= 512 -> "فيديو 360p ومذاكرة"
    kbps <= 1024 -> "فيديو 480p مريح"
    kbps <= 2048 -> "فيديو 720p"
    else -> "سرعة متوسطة عالية"
}
