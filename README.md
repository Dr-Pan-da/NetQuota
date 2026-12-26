# NetQuota (Local MVP)

تطبيق أندرويد محلي (بدون روت وبدون Firebase/Supabase) لإدارة كوتة الواي فاي وتحديد سرعة الإنترنت على الجهاز نفسه باستخدام:
- Kotlin + Jetpack Compose (Material 3, RTL Arabic Dark UI)
- `NetworkStatsManager` لقراءة استهلاك الواي فاي وأكثر التطبيقات استهلاكاً
- `VpnService` + `hev-socks5-tunnel` + خادم SOCKS5 محلي (`127.0.0.1`) بآلية `TokenBucket` لتهدئة السرعة
- قفل تطبيقات الترفيه فقط (`addAllowedApplication`) مع بقاء WhatsApp والمذاكرة بسرعة كاملة
- قطع الإنترنت الكامل مؤقتاً مع إبقاء التطبيق قابلاً للاستعادة الفورية

## البناء
يتم بناء ملف `app-debug.apk` تلقائياً عبر GitHub Actions (`Build NetQuota APK`) عند كل `push` على `main` أو عبر التشغيل اليدوي (`workflow_dispatch`).
