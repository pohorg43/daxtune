# DaxTune

[English](README.md) · **Русский**

Лёгкий open-source root-анализатор, live DSP-тюнер и системлесс-менеджер конфигураций **Dolby Atmos (DAX3)** для Android.

## Возможности

- **Живое управление DSP** — мгновенное переключение профилей, чтение реально активного тюнинга напрямую из памяти DMS (`EFFECT_PARAM_SELECTED_TUNING`), общий обход Dolby и настраиваемые быстрые плитки.
- **Полный тюнер DAX3** — интерактивный 77-полосный гибридный QMF Complex EQ (`ceqt`), GEQ/IEQ, Audio Optimizer, Bass Enhancer, Virtual Bass, MBDRC, Dynamics, Regulator, Stage/Virtualizer, Sibilance и ELF-верифицированные системные свойства Dolby.
- **Lossless системлесс-оверлей** — патчинг OEM-конфига Dolby через `SemanticPatch` без изменения read-only разделов (`zz_daxtune_overlay` для Magisk / KernelSU / APatch), многоступенчатый приоритет при загрузке, точечный карантин конфликтующего XML по запросу и автоматический ребейз поверх сторонних аудиомодов.
- **Пресеты и диагностика** — переносимые JSON-пресеты патчей, сравнение стокового и активного XML, диагностика стека HAL/DMS.
- **Material 3 Expressive UI** — адаптивные макеты, динамические цвета Monet, интерактивные графики DSP и локализация RU/EN (~1.8 МБ релизный APK).

## Требования и совместимость

- **Android:** 7.0+ (`minSdk 24`) с root-доступом (**Magisk**, **KernelSU** или **APatch**)
- **Минимальный стек Dolby:** **Dolby Atmos DAX3** 
- **DAX2 (`2.x`) / Legacy DS1 (`ds-default.xml`):** пока не поддерживаются (архитектура `DaxConfigAdapter` заложена под будущие адаптеры, но текущие сборки рассчитаны только на DAX3)

## Архитектура

- `:core:dax-model` — чистый Kotlin: lossless-адаптер XML DAX3, `SemanticPatch`, реестр параметров, математика QMF Complex EQ и кодер пакетов `AudioEffect`.
- `:core:root-engine` — UID-0 root-сервис (`libsu`), живой транспорт `AudioEffect`, ELF-сканер свойств и управление системлесс-оверлеем.
- `:app` — интерфейс на Jetpack Compose + Material 3 Expressive и интерактивные DSP-канвасы.

## Сборка

Требуются **JDK 26** и Android SDK (`compileSdk 37.2`, `build-tools 37.0.0`).

```bash
./gradlew :core:dax-model:test :app:assembleRelease
```

Либо через готовый скрипт из [scripts/](scripts/):

```bash
./scripts/build-release.sh
```

## Лицензия

Распространяется под лицензией [GNU GPL-3.0](LICENSE).
