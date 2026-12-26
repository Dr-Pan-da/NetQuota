package com.netquota.app.data

enum class UserRole {
    NONE,
    ADMIN,
    MEMBER
}

enum class EnforcementMode(val labelAr: String, val descriptionAr: String) {
    OFF("طبيعي", "الإنترنت يعمل بسرعته الكاملة بدون قيود"),
    ALERT_ONLY("تنبيه فقط", "يرسل إشعاراً عند تجاوز الكوتة بدون تقييد السرعة"),
    THROTTLE("تهدئة السرعة", "يحدد سرعة الإنترنت عبر نفق محلي داخل الجهاز"),
    BLOCK_ENTERTAINMENT("قفل الترفيه", "يوقف يوتيوب وتيك توك وإنستجرام وفيسبوك ونتفليكس مع بقاء واتساب والمذاكرة"),
    BLOCK_ALL("قطع كامل", "يوقف الإنترنت عن كل التطبيقات على الواي فاي مؤقتاً")
}

enum class CommandType(val labelAr: String) {
    NONE("لا يوجد"),
    RESTORE("استعادة كاملة"),
    THROTTLE("تهدئة الآن"),
    BLOCK_ENTERTAINMENT("قفل الترفيه الآن"),
    BLOCK_ALL("قطع الآن"),
    ALERT("إرسال تنبيه"),
    RESET_COUNTER("تصفير العداد")
}

object EntertainmentPackages {
    val defaultBlocked: Set<String> = setOf(
        "com.google.android.youtube",
        "com.google.android.youtube.tv",
        "com.zhiliaoapp.musically",
        "com.zhiliaoapp.musically.go",
        "com.ss.android.ugc.trill",
        "com.instagram.android",
        "com.facebook.katana",
        "com.netflix.mediaclient"
    )
}

data class AppUsageItem(
    val packageName: String,
    val appName: String,
    val bytes: Long
)

data class QuotaConfig(
    val dailyLimitBytes: Long = 1L * 1024 * 1024 * 1024, // 1 GB default
    val throttleKbps: Int = 256,
    val quotaActionMode: EnforcementMode = EnforcementMode.THROTTLE,
    val autoEnforce: Boolean = true,
    val resetBaselineTimeMs: Long = 0L,
    val blockedPackages: Set<String> = EntertainmentPackages.defaultBlocked
)

data class MemberPolicy(
    val dailyLimitBytes: Long = 1L * 1024 * 1024 * 1024,
    val throttleKbps: Int = 256,
    val actionOnLimit: EnforcementMode = EnforcementMode.THROTTLE,
    val autoEnforce: Boolean = true
)

data class InstantCommand(
    val id: Long = 0L,
    val type: CommandType = CommandType.NONE,
    val message: String = "",
    val throttleKbps: Int = 256
)

data class RemoteMember(
    val deviceId: String,
    val name: String,
    val usedBytes: Long = 0L,
    val activeMode: EnforcementMode = EnforcementMode.OFF,
    val isOnWifi: Boolean = true,
    val hasUsagePermission: Boolean = false,
    val hasVpnPermission: Boolean = false,
    val topApps: List<AppUsageItem> = emptyList(),
    val policy: MemberPolicy = MemberPolicy(),
    val pendingCommand: InstantCommand? = null,
    val lastSeenMs: Long = 0L
) {
    val isOnline: Boolean
        get() = (System.currentTimeMillis() - lastSeenMs) < 15_000L
}

data class NetworkInvite(
    val roomName: String,
    val joinCode: String,
    val hostIp: String,
    val port: Int,
    val token: String
)

data class RoomSession(
    val displayName: String = "",
    val deviceId: String = "",
    val role: UserRole = UserRole.NONE,
    val adminRoomName: String = "",
    val adminJoinCode: String = "",
    val adminToken: String = "",
    val adminPort: Int = 8787,
    val memberInvite: NetworkInvite? = null
)
