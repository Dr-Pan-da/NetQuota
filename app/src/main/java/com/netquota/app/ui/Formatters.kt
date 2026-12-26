package com.netquota.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netquota.app.data.EnforcementMode
import com.netquota.app.ui.theme.AccentPrimary
import com.netquota.app.ui.theme.BorderSubtle
import com.netquota.app.ui.theme.StatusDanger
import com.netquota.app.ui.theme.StatusHealthy
import com.netquota.app.ui.theme.StatusWarning
import com.netquota.app.ui.theme.SurfaceCard
import com.netquota.app.ui.theme.SurfaceElevated
import com.netquota.app.ui.theme.TextPrimary
import com.netquota.app.ui.theme.TextSecondary

@Composable
fun SectionCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier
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
fun StatusBadge(text: String, color: Color) {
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
fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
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
fun QuotaArcGauge(progress: Float, color: Color) {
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

fun modeColor(mode: EnforcementMode, exceeded: Boolean = false): Color = when (mode) {
    EnforcementMode.BLOCK_ALL -> StatusDanger
    EnforcementMode.BLOCK_ENTERTAINMENT -> StatusWarning
    EnforcementMode.THROTTLE -> AccentPrimary
    EnforcementMode.ALERT_ONLY -> StatusWarning
    EnforcementMode.OFF -> if (exceeded) StatusDanger else StatusHealthy
}

fun formatBytes(bytes: Long): String {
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

fun formatKbps(kbps: Int): String = if (kbps >= 1024) {
    String.format("%.1f Mbps", kbps / 1024.0)
} else {
    "$kbps Kbps"
}

fun formatRate(bytesPerSec: Long): String {
    val kbps = (bytesPerSec * 8) / 1000
    return if (kbps >= 1000) String.format("%.1f Mbps", kbps / 1000.0) else "$kbps Kbps"
}

fun throttleHint(kbps: Int): String = when {
    kbps <= 128 -> "رسائل وتصفح خفيف فقط"
    kbps <= 256 -> "واتساب وتصفح أساسي"
    kbps <= 512 -> "فيديو 360p ومذاكرة"
    kbps <= 1024 -> "فيديو 480p مريح"
    kbps <= 2048 -> "فيديو 720p"
    else -> "سرعة متوسطة عالية"
}
