# Yaman TV — دليل الكود

تطبيق أندرويد لمشاهدة القنوات المباشرة، صاحب المشروع: أيمن (اليمن).
المعرّف: `pp.ua.yamanclean`

## الفكرة باختصار

- التطبيق **ثابت** ولا يحتوي كتالوج قنوات داخله.
- عند كل فتحة يقرأ الكتالوج من GitHub:
  `https://raw.githubusercontent.com/aymankhaled199301-blip/yaman-tv/main/channels.json`
  وإذا ما فيه إنترنت يستخدم آخر نسخة محفوظة على الجهاز (`files/channels-remote.json`).
- أي تعديل على القنوات/الأسماء/الشعارات/السيرفرات يصير في الكتالوج على GitHub ويوصل للمستخدم بدون تحديث التطبيق.

## شكل الكتالوج (channels.json)

```json
{
  "schema": 1,
  "channels": [
    {
      "id": "beinsport1",
      "name": "beIN Sports 1",
      "aliases": ["BEIN SPORT 1"],
      "section": "رياضة",
      "country": "قطر",
      "company": "beIN",
      "language": "ar",
      "image": "https://.../logo.png",
      "drm": "clearkey",
      "keys": "kid:key",
      "servers": [ { "name": "المصدر", "stream": "https://.../index.m3u8" } ]
    }
  ]
}
```

- `image`: رابط شعار القناة (يُحمَّل ويُخزَّن على الجهاز).
- `drm` + `keys`: للقنوات المشفرة ClearKey فقط (قيمة `keys` نص `kid:key` أو مصفوفة منها).
- `servers`: سيرفرات القناة؛ التطبيق يجرّبها واحد واحد.

## ملفات الكود المهمة

| الملف | وظيفته |
|---|---|
| `MainActivity.java` | الشاشة الرئيسية: القائمة، البحث، الأقسام، المشغّل، المفضلة |
| `Playback.java` | واجهة المشغّل + `LocalMedia` (ExoPlayer للعينات والاختبارات) |
| `ClearKeyPlayback.java` | مشغّل ExoPlayer للقنوات: العادية وDASH المشفّر بـClearKey (MediaDrm) |
| `Switcher.java` | منطق التنقل بين السيرفرات (مهلة 15 ثانية لكل سيرفر، وما ينتقل إلا بفشل فعلي) |
| `Catalog.java` | نموذج القناة/المصدر + الفلترة والترتيب |
| `LiveGate.java` | قراءة `channels.json` والتحقق من صحة الحقول |
| `Channels.java` | سحب الكتالوج من GitHub وتخزينه مؤقتاً |
| `Epg.java` | سحب دليل البرامج `epg.json` من GitHub وتخزينه على الجهاز + سطري «الآن/التالي» بتوقيت الجهاز |
| `Logos.java` | تحميل الشعارات مع ذاكرة LRU ونسخة على القرص |
| `CoolPalette.java` | ألوان الواجهة |
| `UiWords.java` | نصوص الترجمة (عربي/إنجليزي) |
| `CastSample.java`, `YamanCastOptions.java` | تجهيزات البث (Chromecast) |

## دليل البرامج (epg.json) — 0.3.30

- التطبيق يجلب الدليل من GitHub مرة عند فتحه (في الخلفية):
  `https://raw.githubusercontent.com/aymankhaled199301-blip/yaman-tv/main/epg.json`
  مع مرآة jsDelivr، ويحتفظ بآخر نسخة على الجهاز (`files/epg-remote.json`).
- شكل الملف: `{"updated": "...", "channels": {"<id القناة>": {"name": "...", "now": {"title","start","end"}, "next": {"title","start","end"}}}}` والأوقات ISO-8601 بتوقيت UTC.
- تحت اسم القناة في المشغّل يظهر سطر «الآن: العنوان · 20:00–21:00» وسطر «التالي: العنوان · 21:00» بتوقيت الجهاز، وإذا ما فيه بيانات للقناة لا يظهر شيء.
- «دليل البرامج» في خيارات المشغّل يعرض السطرين نفسها للقناة المباشرة إن توفرا.

## كيف يعمل التشغيل

1. المستخدم يختار قناة → `selected.sources` ترتيبها سيرفراتها.
2. `Switcher.choose(0, n, now)` يبدأ بالسيرفر الأول.
3. `ClearKeyPlayback.start` يبني ExoPlayer؛ إذا القناة فيها `drm=clearkey` و`keys` يبني جلسة ClearKey (MediaDrm) ويشغّل DASH.
4. إذا وصل أول إطار → يثبت. إذا فشل أو انتهت 15 ثانية → ينتقل للسيرفر التالي تلقائياً.

## الاعتماديات

- `androidx.media3` (exoplayer, hls, dash, ui, datasource-okhttp) — المشغّل.
- **بدون VLC** حالياً (شيلنا libvlc لتقليل الحجم؛ يرجع لاحقاً عند الحاجة).
- `play-services-cast-framework` — البث.

## بناء إصدار جديد

1. `build.gradle`: ارفع `versionCode` و`versionName`.
2. ارفع المصدر كـ zip على إصدار البيانات في GitHub.
3. شغّل Actions ← `Build Yaman TV version` وأدخل رقم النسخة واسم ملف المصدر.
4. ينتج: `YamanTV/<version>/{source,android,VERIFICATION.txt}` وتحديث `channels.json` في الجذر.

## قواعد متفق عليها

- الروابط الميتة المؤكدة (404/400/410/451) تنحذف؛ المحجوب والأخطاء المؤقتة تبقى (قد تعمل داخل اليمن).
- القنوات اللي بنفس اسم/رابط البث تنفدمج في قناة واحدة وتُحفظ الأسماء الأخرى في `aliases`.
- الفحص اليومي 06:00 توقيت اليمن يحدّث السيرفرات تلقائياً.

> ملاحظة: لا تعدّل `.github/workflows/` من داخل commit يرفعه GitHub App (ما عنده صلاحية workflows) — عدّلها من واجهة GitHub مباشرة.
