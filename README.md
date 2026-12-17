# مَجْرَى (Majra) — v7.0 Android Project

تطبيق أندرويد خفيف بدون إعلانات لتنزيل الوسائط للاستخدام الشخصي والتعليمي، مبني بـ Kotlin و `youtubedl-android:0.18.1` + `FFmpeg` + Room + WorkManager.

## تعديل روابط التواصل الخاصة بك (GitHub / Telegram / Email)
افتح الملف التالي وعدّل القيم مباشرة على GitHub:
`app/src/main/java/com/ahmed/majra/config/AppLinks.kt`

## طريقة البناء بدون كمبيوتر (GitHub Actions)
1. ارفع جميع الملفات الموجودة في هذا المشروع إلى مستودعك على GitHub (تأكد من وجود `.github/workflows/build.yml`).
2. افتح تبويب **Actions** ثم انتظر اكتمال بناء `Build Majra APKs`.
3. حمّل `Majra-v7-APKs` من قسم Artifacts وستجد بداخله 3 ملفات APK:
   - `app-armeabi-v7a-debug.apk`
   - `app-arm64-v8a-debug.apk`
   - `app-universal-debug.apk`
