package com.netquota.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netquota.app.data.DailyUsagePoint
import com.netquota.app.data.EventEntry
import com.netquota.app.ui.theme.AccentPrimary
import com.netquota.app.ui.theme.BorderSubtle
import com.netquota.app.ui.theme.StatusDanger
import com.netquota.app.ui.theme.StatusHealthy
import com.netquota.app.ui.theme.StatusWarning
import com.netquota.app.ui.theme.SurfaceCard
import com.netquota.app.ui.theme.SurfaceElevated
import com.netquota.app.ui.theme.TextPrimary
import com.netquota.app.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun UsageBarChart(points: List<DailyUsagePoint>) {
    if (points.isEmpty()) {
        Text("لا توجد بيانات استهلاك كافية لعرض الرسم البياني.", color = TextSecondary, fontSize = 12.sp)
        return
    }
    val maxBytes = points.maxOf { it.bytes }.coerceAtLeast(1L)
    val totalBytes = points.sumOf { it.bytes }
    val showPoints = if (points.size > 14) points.takeLast(14) else points

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            "إجمالي الفترة: ${formatBytes(totalBytes)}",
            color = AccentPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            showPoints.forEach { pt ->
                val frac = (pt.bytes.toFloat() / maxBytes.toFloat()).coerceIn(0.05f, 1f)
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((88f * frac).dp)
                            .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                            .background(if (pt.bytes > 0) AccentPrimary else SurfaceElevated)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = pt.dayLabel,
                        color = TextSecondary,
                        fontSize = if (showPoints.size > 8) 8.sp else 10.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun EventLogRow(event: EventEntry) {
    val dotColor = when (event.type) {
        "tamper" -> StatusDanger
        "quota_hit" -> StatusWarning
        "join" -> StatusHealthy
        "command" -> AccentPrimary
        else -> TextSecondary
    }
    val timeText = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(event.timestampMs))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(event.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(timeText, color = TextSecondary, fontSize = 10.sp)
            }
            Text(event.detail, color = TextSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
fun OemGuideDialog(
    context: Context,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Security, null, tint = AccentPrimary)
                Spacer(Modifier.width(8.dp))
                Text("دليل الصلاحيات والتشغيل التلقائي", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GuideItem(
                    title = "1) أندرويد 13 حتى 16 (الإعدادات المقيّدة)",
                    body = "لو خيار قراءة الاستهلاك باهت أو مقفول: افتح معلومات التطبيق ← القائمة (⋮) أعلى الشاشة ← السماح بالإعدادات المقيّدة."
                )
                HorizontalDivider(color = BorderSubtle)
                GuideItem(
                    title = "2) Infinix / Tecno / itel",
                    body = "افتح Phone Master ← إدارة التشغيل التلقائي (Auto-start) ← فعّل NetQuota واقفل التطبيق في شاشة التطبيقات الأخيرة."
                )
                GuideItem(
                    title = "3) Xiaomi / Redmi / POCO",
                    body = "معلومات التطبيق ← فعّل التشغيل التلقائي (Autostart) ← موفر البطارية: لا توجد قيود (No restrictions)."
                )
                GuideItem(
                    title = "4) Oppo / Realme / OnePlus",
                    body = "معلومات التطبيق ← البطارية ← السماح بالنشاط في الخلفية والسماح بالتشغيل التلقائي."
                )
                GuideItem(
                    title = "5) Samsung",
                    body = "معلومات التطبيق ← البطارية ← غير مقيّد (Unrestricted)."
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = {
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        runCatching { context.startActivity(intent) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentPrimary)
                ) {
                    Text("فتح معلومات التطبيق الآن", color = Color(0xFF06101C), fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("إغلاق", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun GuideItem(title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceElevated)
            .padding(10.dp)
    ) {
        Text(title, color = AccentPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
        Text(body, color = TextPrimary, fontSize = 11.sp)
    }
}
