# لعلّك ترضى 🌿 | Open-source Quran & Adhkar app (PWA + Android)

أذكار وقرآن وسبحة ومواقيت الصلاة. مجاني ومن غير إعلانات.

**افتحه:** https://ahmedtharwatkha-creator.github.io/azkar-almuslim/

المشروع مفتوح المصدر: خده وطوّره وعدّل فيه زي ما تحب، بشرط رخصة [GPL-3](LICENSE) (أي نسخة تنشرها لازم كودها يفضل مفتوح بنفس الرخصة).

## In English
Free, ad-free, open-source Islamic app in Arabic: morning and evening adhkar (azkar), Quran reading and recitations, Quran radio, tasbih counter, prayer times and adhan, home-screen widgets, offline support. Web (PWA) and Android (Java WebView). Licensed under GPL-3.0.

**Keywords:** quran app, adhkar, azkar, islamic app, muslim, prayer times, adhan, tasbih, PWA, Android, Arabic, offline

## عندك اقتراح أو لقيت مشكلة؟
افتح [Issue](https://github.com/ahmedtharwatkha-creator/azkar-almuslim/issues/new). وللمساهمة بالكود: اعمل Fork وابعت Pull Request.

## أماكن الكود
| المكان | فيه إيه |
|---|---|
| فرع `main`: `index.html` | الصفحة كلها |
| `sw.js` | التشغيل من غير إنترنت |
| `version.json` | رقم النسخة |
| فرع [`android-app`](../../tree/android-app) | برنامج أندرويد (بيعرض الصفحة ويضيف الأذان والأذكار والويدجت) |

## التشغيل عندك
- **الصفحة:** `python3 -m http.server` وافتح `http://localhost:8000`
- **البرنامج:** من فرع `android-app` شغّل `./gradlew assembleDebug` (محتاج Java 17 و Android SDK)

## لو هتنشر نسختك
- غيّر كود الإحصائيات (`ahmedtharwat.goatcounter.com`) في `index.html`.
- غيّر رابط الصفحة جوه كود البرنامج، واستخدم مفتاح توقيع خاص بيك (المفتاح الأصلي مش منشور).

## النشر (لأصحاب صلاحية الكتابة)
أي دفع على `main` بينزل على الصفحة على طول، وأي دفع على `android-app` بيبني البرنامج وينشره.

## المحتوى
الرخصة على الكود. التلاوات والكتب والخطوط من مصادرها الأصلية، ولكل منها حقوقه.
