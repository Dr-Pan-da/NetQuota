package com.netquota.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.netquota.app.ui.theme.StatusHealthy
import com.netquota.app.ui.theme.StatusWarning
import com.netquota.app.ui.theme.SurfaceElevated
import com.netquota.app.ui.theme.TextPrimary
import com.netquota.app.ui.theme.TextSecondary
import com.netquota.app.vpn.VpnRuntimeState
import kotlin.math.roundToInt

data class MemberUiState(
    val displayName: String = "",
    val roomName: String = "",
    val connectedToAdmin: Boolean = false,
    val lastAdminMessage: String? = null,
    val config: QuotaConfig = QuotaConfig(),
    val usedBytes: Long = 0L,
    val isOnWifi: Boolean = false,
    val hasUsagePermission: Boolean = false,
    val hasVpnPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val hasBatteryExemption: Boolean = false,
    val vpnState: VpnRuntimeState = VpnRuntimeState(),
    val topApps: List<AppUsageItem> = emptyList()
)

@Composable
fun MemberScreen(
    state: MemberUiState,
    onRefresh: () -> Unit,
    onRequestUsagePermission: () -> Unit,
    onRequestVpnPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onLeaveRoom: () -> Unit
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = state.roomName.ifBlank { "شبكة المنزل" },
                            color = TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "عضو: ${state.displayName}",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Row {
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "تحديث", tint = TextSecondary)
                        }
                        IconButton(onClick = onLeaveRoom) {
                            Icon(Icons.Rounded.Logout, contentDescription = "مغادرة", tint = TextSecondary)
                        }
                    }
                }
            }

            if (!state.hasUsagePermission || !state.hasVpnPermission || !state.hasNotificationPermission || !state.hasBatteryExemption) {
                item {
                    SectionCard(title = "صلاحيات مطلوبة لتشغيل الحماية") {
                        if (!state.hasUsagePermission) {
                            PermissionRow(
                                title = "قراءة استهلاك البيانات (Usage Access)",
                                subtitle = "مطلوبة لإرسال الاستهلاك للأدمن. في أندرويد 13–16 فعّل السماح بالإعدادات المقيّدة من معلومات التطبيق (⋮).",
                                granted = false,
                                onClick = onRequestUsagePermission
                            )
                        }
                        if (!state.hasVpnPermission) {
                            PermissionRow(
                                title = "السماح بجدار الحماية المحلي (VPN)",
                                subtitle = "لتطبيق حدود السرعة وقفل الترفيه محلياً عند توجيه الأدمن.",
                                granted = false,
                                onClick = onRequestVpnPermission
                            )
                        }
                        if (!state.hasNotificationPermission) {
                            PermissionRow(
                                title = "الإشعارات",
                                subtitle = "لاستقبال تنبيهات الأدمن وحالة الباقة.",
                                granted = false,
                                onClick = onRequestNotificationPermission
                            )
                        }
                        if (!state.hasBatteryExemption) {
                            PermissionRow(
                                title = "استثناء توفير البطارية",
                                subtitle = "لضمان بقاء الاتصال بالأدمن شغال في الخلفية.",
                                granted = false,
                                onClick = onRequestBatteryExemption
                            )
                        }
                    }
                }
            }

            item {
                val limit = state.config.dailyLimitBytes.coerceAtLeast(1L)
                val ratio = (state.usedBytes.toFloat() / limit.toFloat()).coerceIn(0f, 1f)
                val exceeded = state.usedBytes >= limit
                val statusColor = modeColor(state.vpnState.activeMode, exceeded)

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
                                text = if (state.connectedToAdmin) "متصل بالأدمن" else "بانتظار الأدمن",
                                color = if (state.connectedToAdmin) StatusHealthy else StatusWarning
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
                            Spacer(Modifier.height(10.dp))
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

                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "عند انتهاء الكوتة: ${state.config.quotaActionMode.labelAr} • السرعة: ${formatKbps(state.config.throttleKbps)}",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            if (!state.lastAdminMessage.isNullOrBlank()) {
                item {
                    SectionCard(title = "آخر تنبيه من الأدمن") {
                        Text(state.lastAdminMessage, color = StatusWarning, fontSize = 14.sp)
                    }
                }
            }

            item {
                SectionCard(title = "أكثر التطبيقات استهلاكاً على جهازك") {
                    if (state.topApps.isEmpty()) {
                        Text(
                            text = "لا توجد بيانات استهلاك مسجلة بعد.",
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
                                    Text(app.appName, color = TextPrimary, fontSize = 13.sp)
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
