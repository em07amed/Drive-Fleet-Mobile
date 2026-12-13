# Drive Fleet (mobile)

An Android app that reads the car over a Bluetooth ELM327 (OBD-II) adapter and records every drive,
with no Android Auto and no car screen needed.

- Live readings: coolant, battery volts, RPM, fuel flow and every other PID the car supports, with a live chart.
- Trouble codes with their meaning, and the check-engine light.
- Drives recorded from the phone's GPS (distance, duration, top speed, harsh braking and starts, fuel and cost from the OBD fuel flow) with a driver score and daily, weekly and monthly charts.
- Runs as a foreground service, so it keeps reading with the screen off.

This is the phone side of **Drive Fleet**, a fleet-tracking product with a live control room. The server and the control room live in their own repositories.

## Adapters

Bluetooth Classic (SPP) ELM327 adapters only. Wi-Fi adapters, BLE-only adapters and J1939 (heavy trucks) are not supported yet.

## Build

Builds run on GitHub Actions (`.github/workflows/android-ci.yml`): every push to `main` builds the debug APK and runs the unit tests. A push to the `release` branch publishes a signed release.

## Licence

MIT, see [LICENSE](LICENSE). Every file here was written for this project; nothing is copied from AA Bridge or CarAALink (both GPL-3.0).

---

# Drive Fleet (موبايل)

أبلكيشن أندرويد بيقرأ العربية من جهاز OBD-II بلوتوث (ELM327) وبيسجّل كل رحلة، من غير Android Auto ولا شاشة العربية.

- قراءات لايف: حرارة المحرك، فولت البطارية، الـ RPM، استهلاك الوقود وأي قراءة تانية العربية بتدعمها، مع رسم بياني لحظي.
- أكواد الأعطال ومعناها وحالة لمبة الـ check engine.
- رحلات مسجّلة من الـ GPS (المسافة والمدة وأعلى سرعة والفرملة والتسارع العنيف والوقود والتكلفة) مع تقييم للسواقة ورسوم يومية وأسبوعية وشهرية.
- بيشتغل كخدمة في الخلفية فبيفضل يقرأ والشاشة مقفولة.

ده الجزء اللي على الموبايل من **Drive Fleet**: منتج تتبّع عربيات مع غرفة تحكم لايف.
