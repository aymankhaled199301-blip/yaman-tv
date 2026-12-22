# Yaman TV — مستودع الإصدارات

هذا المستودع يحفظ إصدارات تطبيق Yaman TV (المعرّف `pp.ua.yamanclean`). لكل إصدار مجلد باسم رقمه، وفيه:

```
vX.Y.Z/
  android/        ملف APK الخاص بالإصدار مع بصمة SHA-256 (SHA256SUMS)
  source/         كود المصدر الكامل (مشروع Gradle: build.gradle و src/ و qa/ و tools/)
  VERIFICATION.md شرح بالعربية لما تغيّر في الإصدار وكيف تُتحقق منه
```

## الإصدارات

| الإصدار | الحالة | APK | التحقق |
|---|---|---|---|
| v0.3.0 | الإصدار الرسمي الخاص بأيمن (معاينة قبل التوقيع) | `v0.3.0/android/Yaman-TV-0.3.0-unsigned.apk` (غير موقّع) | [VERIFICATION.md](v0.3.0/VERIFICATION.md) |
| v0.3.1 | بناء اختبار: قائمة القنوات كملف خارجي + دمج السيرفرات + توحيد الأسماء + حذف الميت + ترتيب قسم/دولة/شركة | `v0.3.1/android/Yaman-TV-0.3.1-unsigned.apk` (**غير موقّع بعد** — سر `PASS_YAMAN` لا يفتح المفتاح) | [VERIFICATION.md](v0.3.1/VERIFICATION.md) |

## ملفات خارج مجلدات الإصدارات

- `channels.json` — **ملف القنوات الخارجي** الحالي (المخطط `schema: 1`). مصدره `v0.3.1/source/channels/seed.json`، ويُبنى بالأداة `v0.3.1/source/tools/build_channels.py` (توحيد الأسماء المكررة، دمج السيرفرات لكل قناة، حذف السيرفرات/القنوات الميتة مع `--check`، الترتيب: قسم ثم دولة ثم شركة ثم اسم). تشغيل `channels.yml` كل 6 ساعات يعيد الفحص ويكتب `channels.json` إذا تغيّر.
- `.github/workflows/import-source.yml` — يفكّ أرشيف مصدر موجود كأصل (asset) في Release إلى `vX.Y.Z/source`، وينسخ `package/*.apk` إلى `vX.Y.Z/android/` مع فحص SHA-256. (يُستدعى يدوياً: tag + asset + target.)
- `.github/workflows/build-0.3.1.yml` — يشغّل اختبارات الوحدة (JUnit + Robolectric)، يبني `assembleRelease` من `v0.3.1/source`، يحاول التوقيع من السرين `PASS_YAMAN` و`KEYSTORE_YAMAN_B64` (وإن رُفض السر يبقي APK غير موقّع)، يضع الـAPK في `v0.3.1/android/`، وينشر Release باسم `v0.3.1`.
- `.github/workflows/channels.yml` — فحص دوري (كل 6 ساعات) لسيرفرات القنوات وتحديث `channels.json`.

## Releases

- `src-v0.3.0` و `src-v0.3.1`: أرشيفات المصدر الخام التي أرسلها أيمن (بمسمى `source-download` / `source-0.3.1.zip`).
- `v0.3.1`: آخر بناء اختبار من Actions (APK).

## كيف تُصدر نسخة جديدة

1. انسخ `vX.Y.Z/source` إلى مجلد الإصدار الجديد، وعدّل `versionCode` و`versionName` في `build.gradle`.
2. اكتب `vX.Y.Z/VERIFICATION.md` وحدّث هذا الملف.
3. ارفع الـAPK الناتج إلى `vX.Y.Z/android/` (يدوياً أو عبر workflow).
4. للقنوات: عدّل `v0.3.1/source/channels/seed.json`، ثم شغّل `channels.yml` أو نفّذ محلياً:
   `python3 v0.3.1/source/tools/build_channels.py --seed v0.3.1/source/channels/seed.json --out channels.json --asset v0.3.1/source/src/main/assets/channels.json --check`

## ملاحظات

- **توقيع 0.3.1 متوقف مؤقتاً:** خطوة التوقيع في Actions ترفض سر `PASS_YAMAN` («keystore password was incorrect» مقابل `yaman2.keystore.keystore`). صحّح السر ثم أعد تشغيل `build-0.3.1.yml`.
- المستودع **خاص**، لذلك روابط `raw.githubusercontent.com` لا تصل من التطبيق دون توثيق. التطبيق يجرّب `https://raw.githubusercontent.com/aymankhaled199301-blip/yaman-tv/main/channels.json` ثم مرآة jsDelivr، ويبقى على `channels.json` المدمج في التطبيق إن فشل الجلب. لتفعيل التحديث الخارجي بلا إعادة بناء: افتح المستودع للعامة، أو ضع رابط KV في `Channels.REMOTE` ببناء لاحق.
- لا تُخزَّن كلمات المرور أو المفاتيح في ملفات المستودع؛ مفتاح التوقيع في أسرار Actions فقط.
