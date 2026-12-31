package com.netquota.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netquota.app.ui.theme.AccentPrimary
import com.netquota.app.ui.theme.AccentSecondary
import com.netquota.app.ui.theme.BgDark
import com.netquota.app.ui.theme.BorderSubtle
import com.netquota.app.ui.theme.StatusDanger
import com.netquota.app.ui.theme.StatusHealthy
import com.netquota.app.ui.theme.SurfaceCard
import com.netquota.app.ui.theme.TextPrimary
import com.netquota.app.ui.theme.TextSecondary

@Composable
fun OnboardingScreen(
    initialName: String,
    joinError: String?,
    isJoining: Boolean = false,
    initialShowManualJoin: Boolean = false,
    onCreateAdminRoom: (displayName: String, roomName: String) -> Unit,
    onScanQrAsMember: (displayName: String) -> Unit,
    onJoinByCode: (displayName: String, joinCode: String, manualIp: String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var showCreateRoom by remember { mutableStateOf(false) }
    var showManualJoin by remember(initialShowManualJoin) { mutableStateOf(initialShowManualJoin) }
    var roomName by remember { mutableStateOf("بيت العيلة") }
    var joinCode by remember { mutableStateOf("") }
    var manualIp by remember { mutableStateOf("") }
    var showAdvancedIp by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AccentPrimary.copy(alpha = 0.16f))
                        .border(1.dp, AccentPrimary.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = AccentPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        "NetQuota",
                        color = TextPrimary,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "إدارة باقة الواي فاي وتحديد السرعة محلياً",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }

            SectionCard(title = "1. عرّف بنفسك (بدون إيميل أو باسورد)") {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        validationError = null
                    },
                    label = { Text("اسمك أو اسم الجهاز (مثال: موبايل يوسف)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "يتم إنشاء معرّف فريد للجهاز تلقائياً في الخلفية بدون الحاجة لإيميل.",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }

            if (validationError != null || joinError != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(StatusDanger.copy(alpha = 0.14f))
                        .border(1.dp, StatusDanger.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = validationError ?: joinError.orEmpty(),
                        color = StatusDanger,
                        fontSize = 13.sp
                    )
                }
            }

            Text(
                "2. اختَر دور هذا الجهاز:",
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )

            RoleOptionCard(
                icon = Icons.Rounded.AdminPanelSettings,
                accent = AccentPrimary,
                title = "أنا الأدمن — إنشاء شبكة",
                subtitle = "أنشئ غرفة، اعرض كود QR وكود الانضمام، وتحكم في كل الأجهزة.",
                onClick = {
                    if (name.trim().isBlank()) {
                        validationError = "من فضلك اكتب اسمك الأول."
                    } else {
                        showCreateRoom = !showCreateRoom
                        showManualJoin = false
                    }
                }
            )

            if (showCreateRoom) {
                SectionCard(title = "تفاصيل الشبكة") {
                    OutlinedTextField(
                        value = roomName,
                        onValueChange = { roomName = it },
                        label = { Text("اسم الشبكة / الغرفة") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            val cleanName = name.trim()
                            val cleanRoom = roomName.trim().ifBlank { "بيت العيلة" }
                            if (cleanName.isBlank()) {
                                validationError = "من فضلك اكتب اسمك الأول."
                            } else {
                                onCreateAdminRoom(cleanName, cleanRoom)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentPrimary)
                    ) {
                        Text(
                            "إنشاء الشبكة وعرض الـ QR",
                            color = Color(0xFF06101C),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            RoleOptionCard(
                icon = Icons.Rounded.QrCodeScanner,
                accent = AccentSecondary,
                title = "انضمام بمسح كود QR (كاميرا عالية الدقة)",
                subtitle = "افتح الكاميرا مع التركيز التلقائي والفلاش وامسح الكود من موبايل الأدمن.",
                onClick = {
                    val cleanName = name.trim()
                    if (cleanName.isBlank()) {
                        validationError = "من فضلك اكتب اسمك الأول قبل المسح."
                    } else {
                        onScanQrAsMember(cleanName)
                    }
                }
            )

            RoleOptionCard(
                icon = Icons.Rounded.Keyboard,
                accent = StatusHealthy,
                title = "انضمام بإدخال كود الغرفة يدوياً",
                subtitle = "اكتب كود الغرفة (مثال: NQ-4821 أو 4821) للانضمام التلقائي على نفس الواي فاي.",
                onClick = {
                    if (name.trim().isBlank()) {
                        validationError = "من فضلك اكتب اسمك الأول."
                    } else {
                        showManualJoin = !showManualJoin
                        showCreateRoom = false
                    }
                }
            )

            if (showManualJoin) {
                SectionCard(title = "إدخال كود الغرفة يدوياً") {
                    OutlinedTextField(
                        value = joinCode,
                        onValueChange = {
                            joinCode = it
                            validationError = null
                        },
                        label = { Text("كود الغرفة (مثال: NQ-4821)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    TextButton(onClick = { showAdvancedIp = !showAdvancedIp }) {
                        Text(
                            if (showAdvancedIp) "إخفاء عنوان الـ IP" else "لو لم يكتشف الأدمن تلقائياً: أدخل IP الأدمن",
                            color = AccentPrimary,
                            fontSize = 12.sp
                        )
                    }

                    if (showAdvancedIp) {
                        OutlinedTextField(
                            value = manualIp,
                            onValueChange = { manualIp = it },
                            label = { Text("عنوان IP الأدمن (مثال: 192.168.1.5)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                    }

                    Button(
                        enabled = !isJoining,
                        onClick = {
                            val cleanName = name.trim()
                            val cleanCode = joinCode.trim()
                            if (cleanName.isBlank()) {
                                validationError = "من فضلك اكتب اسمك الأول."
                            } else if (cleanCode.isBlank()) {
                                validationError = "من فضلك اكتب كود الغرفة الظاهر عند الأدمن."
                            } else {
                                onJoinByCode(cleanName, cleanCode, manualIp.trim())
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = StatusHealthy)
                    ) {
                        if (isJoining) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color(0xFF06150C),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("جاري البحث والاتصال...", color = Color(0xFF06150C), fontWeight = FontWeight.Bold)
                        } else {
                            Text("انضمام للشبكة الآن", color = Color(0xFF06150C), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoleOptionCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = TextSecondary, fontSize = 12.sp)
        }
    }
}
