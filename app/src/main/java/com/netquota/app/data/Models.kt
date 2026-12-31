package com.netquota.app.data

enum class UserRole {
    NONE,
    ADMIN,
    MEMBER
}

enum class QuotaCycle(val labelAr: String, val days: Int) {
    DAILY("يومي", 1),
    WEEKLY("أسبوعي", 7),
    MONTHLY("شهري", 30)
}

enum class EnforcementMode(val labelAr: String, val descriptionAr: String) {
    OFF("طبيعي", "الإنترنت يعمل بسرعته الكاملة بدون قيود"),
    ALERT_ONLY("تنبيه فقط", "يرسل إشعاراً عند تجاوز الكوتة بدون تقييد السرعة"),
    THROTTLE("تهدئة السرعة", "يحدد سرعة الإنترنت عبر نفق محلي داخل الجهاز"),
    BLOCK_ENTERTAINMENT("قفل الترفيه", "يوقف تطبيقات الترفيه المختارة مع بقاء واتساب والمذاكرة"),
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

data class EntertainmentApp(
    val packageName: String,
    val labelAr: String,
    val defaultBlocked: Boolean = true
)

object EntertainmentPackages {
    val catalog: List<EntertainmentApp> = listOf(
        EntertainmentApp("com.google.android.youtube", "YouTube", true),
        EntertainmentApp("com.google.android.youtube.tv", "YouTube TV", true),
        EntertainmentApp("com.zhiliaoapp.musically", "TikTok", true),
        EntertainmentApp("com.zhiliaoapp.musically.go", "TikTok Lite", true),
        EntertainmentApp("com.ss.android.ugc.trill", "TikTok (Asia)", true),
        EntertainmentApp("com.instagram.android", "Instagram", true),
        EntertainmentApp("com.facebook.katana", "Facebook", true),
        EntertainmentApp("com.netflix.mediaclient", "Netflix", true),
        EntertainmentApp("com.snapchat.android", "Snapchat", false),
        EntertainmentApp("com.twitter.android", "X / Twitter", false),
        EntertainmentApp("tv.twitch.android.app", "Twitch", false)
    )

    val defaultBlocked: Set<String> = catalog
        .filter { it.defaultBlocked }
        .map { it.packageName }
        .toSet()
}

data class AppUsageItem(
    val packageName: String,
    val appName: String,
    val bytes: Long
)

data class DailyUsagePoint(
    val dayLabel: String,
    val bytes: Long
)

data class EventEntry(
    val id: Long,
    val type: String, // join, quota_hit, command, tamper, reset, policy, router
    val title: String,
    val detail: String,
    val timestampMs: Long
)

data class QuotaConfig(
    val dailyLimitBytes: Long = 1L * 1024 * 1024 * 1024,
    val throttleKbps: Int = 256,
    val quotaActionMode: EnforcementMode = EnforcementMode.THROTTLE,
    val autoEnforce: Boolean = true,
    val cycle: QuotaCycle = QuotaCycle.DAILY,
    val resetHour: Int = 4,
    val resetBaselineTimeMs: Long = 0L,
    val blockedPackages: Set<String> = EntertainmentPackages.defaultBlocked,
    val routerFingerprints: Set<String> = emptySet(),
    val enforceOnlyAtHome: Boolean = false
)

data class MemberPolicy(
    val dailyLimitBytes: Long = 1L * 1024 * 1024 * 1024,
    val throttleKbps: Int = 256,
    val actionOnLimit: EnforcementMode = EnforcementMode.THROTTLE,
    val autoEnforce: Boolean = true,
    val cycle: QuotaCycle = QuotaCycle.DAILY,
    val resetHour: Int = 4,
    val blockedPackages: Set<String> = EntertainmentPackages.defaultBlocked,
    val routerFingerprints: Set<String> = emptySet(),
    val enforceOnlyAtHome: Boolean = false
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
    val isAtHome: Boolean = true,
    val tamperAlert: Boolean = false,
    val hasUsagePermission: Boolean = false,
    val hasVpnPermission: Boolean = false,
    val topApps: List<AppUsageItem> = emptyList(),
    val policy: MemberPolicy = MemberPolicy(),
    val pendingCommand: InstantCommand? = null,
    val lastSeenMs: Long = 0L
) {
    val isOnline: Boolean
        get() = (System.currentTimeMillis() - lastSeenMs) < 18_000L
}

data class NetworkInvite(
    val roomName: String,
    val joinCode: String,
    val hostIp: String,
    val port: Int,
    val token: String,
    val wifiSsid: String = "",
    val wifiPassword: String = ""
)

data class RoomSession(
    val displayName: String = "",
    val deviceId: String = "",
    val role: UserRole = UserRole.NONE,
    val adminRoomName: String = "",
    val adminJoinCode: String = "",
    val adminToken: String = "",
    val adminPort: Int = 8787,
    val adminRouterFingerprints: Set<String> = emptySet(),
    val adminEnforceOnlyAtHome: Boolean = false,
    val adminWifiSsid: String = "",
    val adminWifiPassword: String = "",
    val memberInvite: NetworkInvite? = null
)
