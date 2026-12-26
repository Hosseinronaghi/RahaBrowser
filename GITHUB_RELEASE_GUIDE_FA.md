# ساخت Raha Browser در GitHub

هر تغییر در main یا Pull Request مقصد main، خروجی QA می‌سازد. پس از موفقیت، فایل `RahaBrowser-qa.apk` را از **Actions → اجرای موفق → Artifacts** دریافت کنید. این APK جدا از نسخه‌های رسمی و آزمایشی قبلی نصب می‌شود.

برای خروجی رسمی با امضای ثابت ساخت ۲۶، در **Actions → RahaTVBrowser build → Run workflow**، شاخه main و گزینهٔ official را انتخاب کنید. پیش‌نیازها و تفاوت شناسه‌ها در [راهنمای امضا](SIGNING_AND_UPDATE_FA.md) آمده است. ساخت موفق QA جای تأیید امضای دائمی یا تست نصب روی تلویزیون را نمی‌گیرد.
