# قرار دادن نسخه 0.7.0 RC2 در GitHub

محتوای پوشه RahaTVBrowser را در ریشه مخزن جایگزین کنید؛ پوشه `.github` هم باید منتقل شود. خروجی‌های build و فایل‌های محلی را وارد مخزن نکنید.

    Release Raha TV Browser 0.7.0 RC2

Workflow `RahaTVBrowser build` این خروجی‌ها را می‌سازد:

- RahaTVBrowser-universal.apk
- RahaTVBrowser-release.aab
- SHA256SUMS.txt
- APK-CONTENTS.txt
- SIGNATURE.txt
- SIZES.txt

نام Artifact طبق نسخه قبل حفظ شده است:

    raha-tv-browser-debug-and-unsigned-bundle

بدون کلید دائمی، فایل APK پیش‌نمایش با پسوند شناسه `.preview` است و AAB بدون امضا خواهد بود. برای نصب ارتقایی باید کلید قبلی در Secrets تنظیم شود؛ SIGNING_AND_UPDATE_FA.md را بخوانید.
