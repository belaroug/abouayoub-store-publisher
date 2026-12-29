# ناشر متجر أبو أيوب (AbouAyoub Store Publisher)

تطبيق أندرويد (Java) يتيح لك رفع تطبيقات APK مباشرة من هاتفك إلى مستودع GitHub (`belaroug/abouayoub-store`) فتظهر **تلقائياً** في تطبيق **متجر أبو أيوب**.

## التحميل المباشر (APK)
- [تحميل `abouayoub-store-publisher-v1.1.1-release.apk` مباشرة (Release موقّع رسمياً)](https://github.com/belaroug/abouayoub-store-publisher/raw/main/releases/abouayoub-store-publisher-v1.1.1-release.apk)
- [صفحة الملف على GitHub](https://github.com/belaroug/abouayoub-store-publisher/blob/main/releases/abouayoub-store-publisher-v1.1.1-release.apk)

## المزايا
- اختيار أي ملف `.apk` من الهاتف وقراءة بياناته تلقائياً (الاسم، الحزمة، رقم الإصدار، الحجم، الأيقونة).
- إمكانية تعديل الاسم والمعرّف والتصنيف والوصف والوسم والأيقونة قبل النشر.
- رفع الأيقونة إلى `icons/<id>.png` ورفع الـ APK كإصدار (Release) مع شريط تقدم ونسبة مئوية.
- تحديث فهرس `apps.json` تلقائياً عند كل نشر (إضافة تطبيق جديد أو تحديث إصدار تطبيق موجود).
- **إدارة ومزامنة `apps.json`:** زر **مزامنة Releases**، زر **إضافة يدوية**، زر **تعديل** لكل تطبيق، ومحرر **apps.json** خام مع التحقق من صحة JSON قبل الحفظ.
- عرض التطبيقات المنشورة وحذف أي تطبيق من الفهرس.
- حفظ رمز `GitHub Token` مشفّراً محلياً عبر `Android Keystore (AES-256-GCM)`.
