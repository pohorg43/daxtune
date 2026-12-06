# DaxTune — Архитектурный план (Phase 1)

> **Статус:** Утверждён (Фаза 1 завершена)  
> **Проект:** `DaxTune`  
> **Package ID:** `com.daxtune`  
> **Лицензия:** `GNU General Public License v3.0 (GPL-3.0)`  
> **Репозиторий:** `/data/data/com.termux/files/home/DaxTune`

---

## 1. Цель и философия проекта

**DaxTune** — легковесное open-source root-приложение на **Kotlin + Jetpack Compose + Material 3** для анализа, визуального редактирования и безопасного применения (**Live Preview + Persistent Commit**) конфигураций **Dolby DAX** на Android.

Ключевые принципы:
- **Ground Truth Only:** все параметры, шкалы, ID, пути и IPC-вызовы подтверждаются реверс-инжинирингом реальных библиотек и конфигов (Фаза 2). Никаких догадок и плацебо-твиков.
- **Универсальность (Schema-Driven):** никаких жёстких хардкодов под одну прошивку — приложение адаптируется под OEM-ревизии DAX через lossless XML-парсинг и декларативный реестр параметров.
- **Лаконичность и понятность UX:** чистый интерфейс без перегрузки свалкой флагов; глубокие технические детали вынесены в отдельный раздел `Inspector`.
- **Минимализм и скорость сборки:** отсутствие тяжёлых библиотек и KSP/KAPT-кодогенераторов, R8-оптимизация, целевой размер release APK ~2–4 MB, комфортная локальная сборка на ARM64 в Termux.
- **Аппаратная безопасность:** защита динамиков от физического повреждения встроена в доменную модель и валидатор.

---

## 2. Матрица поддержки версий Dolby DAX

| Ветка DAX | Поддержка | Примечания |
| :--- | :--- | :--- |
| **DAX3** (`3.6–3.9+`, все OEM-ветки: OPLUS, Xiaomi, Motorola, Sony, ASUS, Lenovo, `DAX3_G`, `DAX3_S`) | **v1 (Основной таргет)** | Универсальное ядро с автодетектом активных XML-путей (`/vendor`, `/odm`, `/my_product`, `/system_ext`, `/product`) и типа HAL (AIDL/HIDL). |
| **`dax-default-spatializer.xml`** | **v1 (Опциональный модуль)** | Подхватывается автоматически на Android 12L/13+, если присутствует на устройстве. Моделируется как отдельный конфиг-контекст. |
| **DAX2** (`2.x`) | **v1.1+ (Best-effort)** | За счёт lossless AST базовое чтение/редактирование XML будет работать без переписывания ядра; legacy HAL не является приоритетом v1. |
| **Legacy DS1 / DAX1** (FourCC, `ds-default.xml`) | **v2+ (Наименьший приоритет / Long-term)** | В v1 не реализуется, но архитектура (`Canonical DSP Model` + `DaxConfigAdapter` + `DaxTransport`) заранее изолирует формат конфига и транспорт, чтобы позже подключить `Ds1XmlAdapter` (FourCC) без переписывания UI и графиков. |

### Архитектура парсера и модели данных (Schema-Driven & Adapter-Based)
Для предотвращения поломки OEM-конфигов и безболезненного расширения на DAX2 и DS1/DAX1 используется трёхслойная модель:
1. **Lossless XML DOM/AST слой:** хранит исходное дерево документа без потерь (неизвестные теги, OEM-атрибуты, комментарии, порядок узлов) и выполняет точечную модификацию только изменённых узлов (round-trip safe).
2. **Format Adapter (`DaxConfigAdapter`) + Typed Parameter Registry:** декларативный каталог известных DSP-параметров (имя тега / FourCC-код, тип значения, размерность массива, конвертер шкалы вроде `1/16 dB -> dB` / `Hz`, мягкие и аппаратные лимиты, UI-категория, ключи локализации). В v1 реализуется `Dax3XmlAdapter` (DAX3 + spatializer); в будущем подключаются `Dax2XmlAdapter` и `Ds1XmlAdapter`.
3. **Canonical DSP Domain Model:** единые доменные модели (`EqCurve`, `OptimizerCurve`, `BassConfig`, `DynamicsConfig`, `RegulatorConfig`, `RawParameter`), с которыми работают UI, графики Canvas, Diff-пресеты и валидатор безопасности. UI не зависит от синтаксиса конкретной версии DAX.
   - Известные параметры получают специализированный UI (графики АЧХ/EQ, слайдеры в dB, переключатели).
   - Неизвестные OEM-параметры не теряются при сохранении и доступны в `Raw Inspector`.

---

## 3. Матрица Android, Root-экосистема и Персистентность

### Версии Android
- **`minSdk = 24` (Android 7.0 Nougat)** — максимальный охват без технического долга: покрывает современные устройства с DAX3, устройства Android 8–9 с DAX2 и оставляет фундамент для долгосрочной поддержки DS1/DAX1 на старых прошивках.
  - Для сохранения минимального APK на API 24–25 не используем `java.time` (ноль `coreLibraryDesugaring`), а `NotificationChannel` (API 26+) закрываем одной проверкой `SDK_INT`.
  - Если по итогам Фазы 2 потребуется `native/dax-bridge`, в релизной сборке предусмотрим поддержку `arm64-v8a` (и при необходимости `armeabi-v7a` для 32-bit устройств).
- **`targetSdk = 35/36`** (актуальный стабильный SDK).
- **Material 3 адаптация:** на Android 12+ (API 31+) — Dynamic Color (Monet); на Android 7–11 (API 24–30) — аккуратная встроенная Material 3 тональная палитра.
- **Особенности Android 7–16:** учёт как классических `/system/etc/dolby` и `/vendor`, так и Dynamic Partitions (RO EROFS `/vendor`, `/odm`, `/my_product`), строгих SELinux-контекстов и Spatializer API (Android 12L/13+, `SDK_INT >= 32`).

### Root-экосистема
Поддержка всех современных root-решений и механизмов монтирования:
- **Magisk**
- **KernelSU** и активные форки (**KSU Next**, **SukiSU**, **WildKSU** и др.)
- **APatch**
- **Метамодули KSU/APatch:** **Mountify** (глобальный OverlayFS) и **NoMount** (kernel VFS path-redirection без следов в `/proc/mounts`).

### Два раздельных контура применения

#### А. Live Preview (на лету, без обрыва звука)
- Цель: мгновенное применение параметров в DSP без перезапуска `audioserver`.
- **Стратегия (Pragmatic Hybrid):**
  1. В Фазе 2 проверяем возможность прямого применения через `RootService` (Kotlin/Java → `AudioEffect` / Binder IPC).
  2. Если `IDms` (AIDL/HIDL) требует C++ структур или закрыт из Java — добавляем ультракомпактный изолированный C++ хелпер `dax-bridge` (`<100 KB`), запускаемый отдельно от UI-процесса (защита от `SIGSEGV` на нестандартных OEM HAL).
  3. Верификация реального применения параметров в DSP через `vendor.dolby.dap.param.tee` (механика проверяется в Фазе 2).

#### Б. Persistent Commit (сохранение после перезагрузки)
Поддерживаются **две стратегии** (с автоопределением оптимальной и возможностью выбора в настройках):

1. **Systemless Module (`/data/adb/modules/zz_daxtune_overlay/`)** — основной универсальный режим:
   - Префикс `zz_` гарантирует лексикографический приоритет **поверх** сторонних аудио-модулей (например, `NLSound`, `ab_optimizer`, `hydro_audioopt`), не затрагивая их остальные файлы (`audio_policy_configuration.xml`, `mixer_paths` и т.п.).
   - Генерирует стандартную структуру `module.prop` + `system/...` (совместимую с Magisk, KSU-форками, APatch, **Mountify** и **NoMount** без конфликтов и лишних следов в `/proc/mounts` при использовании NoMount).
   - Для нестандартных OEM-разделов (`/my_product`, `/mi_ext`) и для сценариев, когда сторонний модуль использует `skip_mount` + собственный bind-mount в `post-fs-data.sh` (как `NLSound` на тестовом устройстве): предусмотрен адаптивный `post-fs-data.sh` fallback, срабатывающий *только* если целевой файл не был подменён метамодулем (с восстановлением SELinux-контекста `u:object_r:vendor_configs_file:s0` и прав `0644`).
   - При изменении XML `libdlbdsservice` автоматически перечитывает файл в `dax_sqlite3.db` по несовпадению MD5 (`configuration.signature`, подтверждено в Фазе 2).
   - Полная безопасность: системные RO-разделы не модифицируются, удаление модуля мгновенно возвращает 100% предыдущего состояния.

2. **Direct SQLite Sync (`dax_sqlite3.db` only) / `dax-extra.xml` Hot-Load** — облегчённый режим без файлового оверлея:
   - Точечное обновление таблиц в `/data/vendor/dolby/dax_sqlite3.db` и/или подгрузка кастомных тюнингов через `/data/vendor/dolby/dax-extra.xml` + `IDms::setIntParam('RLTF', 1)` (подтверждено в Фазе 2) с нулевым следом на RO-разделах.

### Корректная обработка модифицированных конфигов (Multi-Layer / External Mod Awareness)
На рутованных устройствах активный Dolby XML часто уже модифицирован сторонним модулем (например, на тестовом устройстве `NLSound` bind-монтирует `/odm/etc/dolby/multimedia_dolby_dax_default.xml`). DaxTune предотвращает «ложный сток» и конфликты модулей через **трёхслойную модель**:

1. **Автодетект источника активного XML (4 независимых сигнала):**
   - Парсинг `/proc/<pid_dms>/mountinfo` (namespace самого Dolby-сервиса; fallback `/proc/1/mountinfo`) — точное выявление bind-mount / OverlayFS источника (`lowerdir=` / `root`), типа монтирования и ID стороннего модуля (`NLSound` и др.).
   - Сравнение `stat().st_dev` файла и родительской директории (`/odm/etc/dolby` на EROFS vs файл на f2fs `/data`).
   - Сканирование включённых модулей `/data/adb/modules/*` (без файла `disable`) с сопоставлением **SHA-256** активного файла — детектит подмену даже под **NoMount** (kernel VFS-редирект) или `Mountify`.
   - **Пост-бут самопроверка конфликтов:** после перезагрузки проверяется совпадение SHA-256 активного файла с последним коммитом DaxTune; при перекрытии поздним `service.sh` или модулем `zzz_*` на Dashboard выводится точное предупреждение с ID и путём конфликтного модуля.
2. **Три логических слоя:**
   - **Layer 0 — True OEM Stock:** оригинальный файл с RO-раздела (читается безопасно read-only в изолированном временном mount namespace `unshare -m` без влияния на систему; если недоступен — явно фиксируется в UI).
   - **Layer 1 — Active External Base (`NLSound` и др.):** текущий активный файл, с бейджем на Dashboard (`База: Модифицирован (NLSound)`).
   - **Layer 2 — DaxTune Semantic Patch (User Diff):** правки пользователя хранятся как портативный семантический diff поверх выбранной базы.
3. **Умный Rebase и опциональный Co-op Handshake:**
   - Пользователь выбирает базу: **«Поверх текущего мода (сохранить правки модуля)»** *(по умолчанию)* или **«От чистого стока OEM»**. Чужие модули молча не редактируются.
   - При изменении SHA-256 базового файла DaxTune уведомляет пользователя и предлагает в один тап выполнить **Rebase** (переналожить сохранённый diff DaxTune поверх новой базы).
   - *На заметку (opt-in совместимость для дружественных модулей вроде NLSound):* DaxTune создаёт маркер `/data/adb/modules/zz_daxtune_overlay/takeover_dax_xml`, проверив который дружественный модуль может пропустить свой `mount --bind` только для Dolby XML (избегая двойного bind-mount в `/proc/mounts`). Все остальные модули без этого маркера обрабатываются автоматически как обычные «враждебные» перекрытия.

> *Отдельный `live-only boot script` (`service.sh`) не вводим как лишнюю сущность: комбинация Systemless Module (с поддержкой Mountify/NoMount) + Direct SQLite Sync покрывает все практические сценарии чище и надёжнее.*

---

## 4. Модель безопасности (Hardware Safety)

Простая и понятная **двухуровневая модель доступа**:

1. **Standard Mode (по умолчанию):**
   - Все рабочие DSP-параметры: `ieq`, `geq`, `audio-optimizer`, `virtual-bass-*`, `bass-enhancer-*`, `bass-extraction-*`, `volume-leveler-*`, `volume-modeler-*`, `dialog-enhancer`, `surround-*`, `mi-*`.
   - Применяются безопасные мягкие лимиты (soft-clamp) на усиление (`gain`/`pregain`), предотвращающие клиппинг и перегрузку динамиков.
2. **Expert / Hardware Risk Mode (явная разблокировка с предупреждением):**
   - Открывает аппаратно-чувствительные параметры защиты динамика (`regulator-tuning`), снятие мягких лимитов `output-gain`/`pregain` и `Raw XML Inspector`.
   - Каждое изменение в этом режиме помечается визуальным индикатором риска.

Обязательные механизмы защиты:
- **Immutable Golden Stock Snapshot** при первом запуске: неизменяемый бэкап оригинальных XML, `dax_sqlite3.db`, метаданных прав/SELinux и SHA-256 контрольных сумм.
- **Instant Panic / Restore Stock:** мгновенный откат live-параметров в сток в один тап (на Dashboard и опционально в постоянном уведомлении при активной сессии Live Preview).

---

## 5. Архитектура приложения и стек

### Технологический стек (Zero-KSP минимализм)
- **Язык:** Kotlin 2.x
- **UI:** Jetpack Compose + Material 3
- **Графики:** нативный **Compose Canvas** (интерактивные кривые АЧХ/EQ/регулятора, логарифмическая шкала частот Hz, шкала dB из `1/16 dB`, оверлей сравнения *«Сток vs Правка»*).
- **DI:** ручной DI (`AppContainer`), без Hilt/Dagger/KSP/KAPT (быстрая компиляция на ARM64 + минимальный размер APK).
- **Root / IPC:** `libsu` (`core` + `service`, `RootService`).
- **XML:** нативный Android DOM / `XmlPullParser` + собственный lossless-сериализатор.
- **Локализация (i18n):** стандартные Android string resources — `values/` (**EN**, базовый) + `values-ru/` (**RU**) с первого дня, готово для community-переводов.
- **Сборка:** Gradle + R8 full mode (`isMinifyEnabled = true`, `isShrinkResources = true`).

### Модульная структура проекта

```text
DaxTune/
├── docs/
│   ├── ARCHITECTURE_PLAN.md     # Утверждённая архитектура (Фаза 1)
│   └── DOLBY_REVERSE_SPEC.md    # Техспецификация реверса (Фаза 2)
├── app/                         # UI (Compose + M3), навигация, ViewModels, Canvas-графики
├── core/
│   ├── dax-model/               # Pure Kotlin: Canonical DSP Model, Lossless XML AST, DaxConfigAdapter (Dax3 в v1; задел под Dax2/Ds1), Parameter Registry, конвертеры 1/16 dB, валидатор (JVM unit-тесты)
│   └── root-engine/             # libsu RootService, автодетект DAX/HAL/XML, интерфейсы DaxTransport & PersistenceDriver, SQLite, генератор systemless-модуля, бэкапы
└── native/
    └── dax-bridge/              # Опционально (по итогам Фазы 2): компактный C++ CLI/JNI-мост для IDms/AudioEffect
```

---

## 6. Концепция UX (лаконичная 4-экранная структура для v1)

Фокус на ясность: пользователь сразу видит состояние Dolby, выбирает выходное устройство и правит звук на понятном графике без простыней из непонятных флагов.

1. **Dashboard (Обзор):**
   - Карточка статуса: версия DAX, тип HAL (AIDL/HIDL), активный конфиг/стратегия персистентности.
   - Индикатор текущего активного endpoint (Динамик / Наушники / Bluetooth / USB) и профиля.
   - Быстрые действия: **Применить (Commit)** и **Сброс в сток (Panic Restore)**.
2. **Tuner (Настройка):**
   - Компактный переключатель `Endpoint` + `Profile`.
   - Чистые категории DSP: **Эквалайзер** (`ieq`/`geq` с интерактивным Canvas-графиком), **АЧХ / Optimizer** (`audio-optimizer` с кривой «Сток vs Правка»), **Бас и Объём** (`virtual-bass`, `bass-enhancer`, `surround`), **Громкость и Динамика** (`volume-leveler`, `volume-modeler`, `dialog-enhancer`), и скрытая под Expert-замком секция **Защита динамика** (`regulator-tuning`).
   - Переключатель **Live Preview** с мгновенным откликом и наглядным A/B сравнением со стоком.
3. **Presets & Backup (Пресеты и бэкап):**
   - Сохранение, импорт и экспорт пресетов в портативном **diff-формате** (только изменённые параметры, чтобы пресеты безопасно переносились между разными моделями смартфонов).
   - Наглядный список отличий от стока (*Stock Diff*).
   - Управление Golden Stock Backup и откатом.
4. **Inspector (Диагностика):**
   - Дерево обнаруженных XML-файлов по разделам и сводка по `dax_sqlite3.db`.
   - **Live Monitor** на базе `vendor.dolby.dap.param.tee` (показывает, какие параметры реально дошли до DSP).
   - **Raw Parameter Inspector** (в Expert Mode) и экспорт диагностического отчёта (для багрепортов на новых устройствах).

---

## 7. План инструментов в Termux (согласованный список)

Свободного места на устройстве ~43 ГБ — ограничений по инструментарию нет. Установка выполняется **только** при переходе к соответствующим фазам:

- **Фаза 2 (Read-only реверс):** `radare2` (или `rizin`), `binutils`/`llvm` (`objdump`, `readelf`, `nm`, `strings`), `sqlite3`, `python3`.
- **Фаза 3 (Сборочное окружение ARM64):** `openjdk-17` (или 21, совместимый с AGP), `gradle`, Android SDK (`cmdline-tools`, `platforms`, `build-tools`), нативный ARM64 `aapt2` (через `android.aapt2FromMavenOverride`), опционально ARM64 Android NDK (только если Фаза 2 подтвердит необходимость `native/dax-bridge`).

---

## 8. Открытые вопросы на проверку в Фазе 2 (Ground Truth Checklist)

1. Точный алгоритм и порядок приоритета загрузки XML (`dax-default.xml`, `dax-default-spatializer.xml`) в `libaudioprocessingextimpl.so`, `libswdap_sp.so` и `libdlbdsservice.so` на OPLUS (`my_product` vs `odm` vs `vendor`).
2. Полная SQL-схема `/data/vendor/dolby/dax_sqlite3.db`, триггер пересоздания БД из XML и список параметров, реально читаемых из БД vs только из XML.
3. Точный транспорт Live Preview: интерфейс `IDms` (AIDL/HIDL) и/или `AudioEffect` UUID/command codes — какие параметры принимаются на лету без рестарта `audioserver`.
4. Механика `vendor.dolby.dap.param.tee`: формат вывода, куда пишутся дампы (logcat / файл) и как использовать его для верификации.
5. Точные шкалы, типы и встроенные clamp-лимиты параметров (особенно `regulator-tuning`, `audio-optimizer`, `virtual-bass`, `ieq`/`geq`) прямо из кода библиотек.
