package com.netquota.app.data

enum class EnforcementMode(val labelAr: String, val descriptionAr: String) {
    OFF("متوقف", "الإنترنت يعمل بسرعته الكاملة بدون قيود"),
    ALERT_ONLY("تنبيه فقط", "يرسل إشعاراً عند تجاوز الكوتة بدون تقييد السرعة"),
    THROTTLE("تهدئة السرعة", "يحدد سرعة الإنترنت عبر نفق محلي داخل الجهاز"),
    BLOCK_ENTERTAINMENT("قفل الترفيه فقط", "يوقف يوتيوب وتيك توك وإنستجرام وفيسبوك ونتفليكس مع بقاء واتساب والمذاكرة"),
    BLOCK_ALL("قطع كامل", "يوقف الإنترنت عن كل التطبيقات على الواي فاي مؤقتاً")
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
