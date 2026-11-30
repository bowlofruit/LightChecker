# ⚡ LightChecker

Android-додаток і серверний пайплайн для моніторингу графіків погодинних відключень електроенергії в Україні (у єдиному часовому поясі `Europe/Kyiv`).

Додаток автоматично отримує оновлення графіків через **Firebase Cloud Messaging (FCM)** та **Firestore**, кешує їх локально в **Room**, показує статус і зворотний відлік у реальному часі, а також має адаптивні **віджети для домашнього екрана**.

---

## 📥 Завантаження (APK)

Готові підписані APK-релізи та маніфест оновлень публікуються в окремому репозиторії:

- **[Завантажити останній APK (LightChecker-releases)](https://github.com/bowlofruit/LightChecker-releases/releases/latest)**

Додаток також підтримує вбудовану перевірку оновлень (через `version.json` із перевіркою SHA-256 контрольної суми завантаженого APK).

---

## 🏙 Підтримувані міста та джерела

Для кожного міста підтримуються **12 підчерг** (`1.1` – `6.2`):

| Місто | `regionId` | Джерело | Формат парсингу |
| :--- | :--- | :--- | :--- |
| **Київ** | `kyiv` | `@dtek_ua` | Текст + OCR графіків із зображень (`tesseract.js` + `sharp`) |
| **Одеса** | `odesa` | `@dtek_ua` | Текст + OCR графіків із зображень |
| **Дніпро** | `dnipro` | `@dtek_ua` | Текст + OCR графіків із зображень |
| **Черкаси** | `cherkasy` | `@pat_cherkasyoblenergo` | Текстові графіки ГПВ / ГОП |
| **Львів** | `lviv` | `@lvivoblenergo` | OCR графіків із зображень |
| **Харків** | `kharkiv` | `@kharkivenergy` | Текстові графіки |

Довідник міст і черг (`cities_queues.json`) динамічно підвантажується з Firebase Hosting із кешем на диску та вбудованим fallback у `android/app/src/main/assets/cities_queues.json`.

---

## ✨ Можливості Android-додатку

- **Графік на сьогодні та завтра** — відображення інтервалів відключень, підсвічування активного й минулих слотів, банер зворотного відліку до початку/закінчення відключення.
- **Кілька збережених місць** — додавання кількох міст/черг, сортування, швидке визначення міста за наближеною геопозицією (`ACCESS_COARSE_LOCATION` + `Geocoder`) або вибір вручну.
- **Миттєві сповіщення та фонова синхронізація** — підписка на FCM-топіки (`lc_{regionId}_{queueId}`), миттєва синхронізація при зміні версії графіка (`SyncScheduleWorker`), погодинний fallback (`PeriodicSyncWorker`), окреме керування сповіщеннями для кожного місця та історія оновлень.
- **Віджети домашнього екрана (Jetpack Glance)** — адаптивна сітка під розмір віджета, перемикач «Сьогодні / Завтра», прив’язка окремого віджета до вибраної черги, автоматичне оновлення на межах слотів (`AlarmManager`).
- **Гнучке оформлення** — системна, світла або темна тема + палітри **Amber**, **Ocean**, **Emerald**, **Lavender** та **Material You** (Android 12+).
- **Локалізація** — українська та англійська мови.

---

## 🏗 Архітектура проєкту

```text
LightChecker/
├── android/               # Android-додаток (Kotlin, Jetpack Compose, Hilt, Room, Glance)
├── functions/             # Firebase Cloud Functions v2 (TypeScript) + скрипти експорту
├── cloudflare-worker/     # Cloudflare Worker (моніторинг змін у Telegram → GitHub Actions)
├── docs/                  # Схеми JSON і документація по Europe/Kyiv
├── scripts/               # Приклад seed-даних для Firestore
├── firestore.rules        # Публічне читання schedules/**, клієнтський запис заборонено
└── .github/workflows/     # CI для Android/Functions, оновлення графіків, реліз APK
```

### Як працює пайплайн оновлення графіків

1. **Cloudflare Worker** (`cloudflare-worker/worker.js`) опитує публічні Telegram-канали обленерго, обчислює SHA-256 дайджест і при змінах (із cooldown та добовим лімітом у `SCHEDULES_KV`) запускає workflow `update-schedules.yml`.
2. **Парсери** (`functions/src/parsers/`) витягують інтервали відключень у хвилинах від півночі (`0..1440`) та дату `YYYYMMDD` у часовому поясі **`Europe/Kyiv`**.
3. **Firestore та FCM** (`functions/src/multiDayScheduleWrite.ts`):
   - дані зберігаються у `schedules/{region}__{queue}` (формат `f: 2`, мапа `days` для сьогодні та завтра);
   - при зміні розкладу інкрементується версія `v` і надсилається data-only FCM push у топік `lc_{region}_{queue}`.
4. **Статичний JSON API** (`functions/scripts/export-api.cjs`) експортує актуальні дані на Firebase Hosting.

---

## 🌐 Публічний статичний JSON API

Дані оновлюються автоматично після змін у розкладі та роздаються через Firebase Hosting:

- Каталог міст і черг: `https://lightchecker-ebe94.web.app/api/v1/cities_queues.json`
- Індекс регіонів: `https://lightchecker-ebe94.web.app/api/v1/cities.json`
- Усі регіони одним файлом: `https://lightchecker-ebe94.web.app/api/v1/all.json`
- Окремий регіон: `https://lightchecker-ebe94.web.app/api/v1/{regionId}.json` (наприклад, `kyiv.json`, `lviv.json`, `cherkasy.json`)

---

## 🛠 Технологічний стек

### Android (`android/`)
- **UI**: Kotlin, Jetpack Compose, Material 3, Navigation Compose, SplashScreen API
- **Віджети**: Jetpack Glance (`androidx.glance`)
- **Архітектура та DI**: Clean Architecture (`domain` / `data` / `presentation`), Hilt
- **Збереження даних**: Room (з експортом схем), DataStore Preferences
- **Фон і мережа**: WorkManager, Firebase Firestore, Firebase Cloud Messaging, Firebase Crashlytics, Play Services Location
- **Якість коду та тести**: Detekt (`detekt-formatting`), JUnit 4, Robolectric, MockK, Turbine, Coroutines Test
- **Вимоги**: `minSdk = 29` (Android 10+), `compileSdk = 37`, JDK 21

### Backend (`functions/` і `cloudflare-worker/`)
- **Runtime**: Node.js 24, TypeScript
- **OCR та зображення**: `tesseract.js`, `sharp`
- **Firebase**: `firebase-admin`, `firebase-functions` v2 (`europe-west1`), Firestore, Hosting
- **Якість коду та тести**: ESLint, Prettier, вбудований `node --test`

---

## 🚀 Локальний запуск та перевірка

### 1. Android

1. Додайте власний файл Firebase-конфігурації у `android/app/google-services.json` (він виключений із Git через `.gitignore`).
2. Для збірки підписаного release APK налаштуйте keystore за зразком у `android/gradle.properties.signing.example`.
3. Запуск unit-тестів і Detekt:

```bash
cd android
./gradlew :app:testDebugUnitTest detekt
```

*(У Windows PowerShell використовуйте `.\gradlew.bat :app:testDebugUnitTest detekt`.)*

### 2. Cloud Functions

```bash
cd functions
npm ci
npm run lint
npm test
```

### 3. Cloudflare Worker

```bash
cd cloudflare-worker
npx wrangler deploy
```

> Детальні правила узгодження календарного дня між Android, Firestore і Cloud Functions див. у [`docs/TZ_KYIV.md`](docs/TZ_KYIV.md).
