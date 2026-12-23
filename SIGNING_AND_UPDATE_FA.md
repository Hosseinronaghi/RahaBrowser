# امضای رسمی رها از ساخت ۲۶

شناسهٔ رسمی `com.raha.browser.tv` است. این نصب مستقل از preview و QA است. برای هر انتشار، versionCode را افزایش دهید. کلید تازه نسازید.

SHA-256 گواهی انتشار: `efcad89f38e343d4a830508dffe18107b6cb3f3e289c7550cbd0f6b3f98c1df7`

فایل PKCS12 و رمز آن را جداگانه و خارج از مخزن پشتیبان بگیرید. برای ساخت از GitHub روی main این چهار Actions Secret را ثبت کنید:

- RAHA_KEYSTORE_BASE64: محتوای فایل PKCS12 به صورت Base64 بدون شکست خط
- RAHA_KEYSTORE_PASSWORD و RAHA_KEY_PASSWORD: هر دو رمز همان فایل
- RAHA_KEY_ALIAS: rahabrowser

سپس در Actions گزینهٔ Run workflow و official را انتخاب کنید. امضا قبل و بعد از ساخت کنترل می‌شود. در صورت نبود کلید یا مغایرت، خروجی رسمی منتشر نمی‌شود.

برای امضای آفلاین از خروجی بدون امضای release و apksigner در Android SDK استفاده کنید. پیش از نصب، با apksigner verify --print-certs اثر انگشت را تطبیق دهید. فایل QA برای به‌روزرسانی نسخهٔ رسمی نیست.
