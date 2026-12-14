# DaxTune

**English** · [Русский](README.ru.md)

Lightweight open-source root analyzer, live DSP tuner, and systemless configuration manager for **Dolby Atmos (DAX3)** on Android.

## Features

- **Live DSP Control** — instant profile switching, real-time active tuning detection from live DMS memory (`EFFECT_PARAM_SELECTED_TUNING`), master bypass, and customizable quick tiles.
- **Full DAX3 Tuner** — interactive 77-bin Hybrid QMF Complex EQ (`ceqt`), GEQ/IEQ, Audio Optimizer, Bass Enhancer, Virtual Bass, MBDRC, Dynamics, Regulator, Stage/Virtualizer, Sibilance, and ELF-verified Dolby system properties.
- **Lossless Systemless Overlay** — patches OEM Dolby XML via `SemanticPatch` without modifying read-only partitions (`zz_daxtune_overlay` for Magisk / KernelSU / APatch), with multi-stage boot resilience, opt-in single-file conflict quarantine, and automatic rebase onto external audio mods.
- **Presets & Diagnostics** — portable JSON patch presets, stock vs. active XML diffing, and live HAL/DMS stack diagnostics.
- **Material 3 Expressive UI** — adaptive phone/tablet layouts, dynamic Monet theming, interactive DSP charts, and EN/RU localization (~1.8 MB release APK).

## Requirements & Compatibility

- **Android:** 7.0+ (`minSdk 24`) with root (**Magisk**, **KernelSU**, or **APatch**)
- **Minimum Dolby stack:** **Dolby Atmos DAX3*
- **DAX2 (`2.x`) / Legacy DS1 (`ds-default.xml`):** not supported yet (the `DaxConfigAdapter` architecture is designed for future adapters, but current builds target DAX3 only)

## Architecture

- `:core:dax-model` — pure Kotlin: lossless DAX3 XML adapter, `SemanticPatch`, parameter registry, QMF Complex EQ math, and `AudioEffect` packet encoder.
- `:core:root-engine` — `libsu` UID-0 root service, live `AudioEffect` transport, ELF property scanner, and systemless overlay lifecycle.
- `:app` — Jetpack Compose + Material 3 Expressive UI and interactive DSP canvases.

## Build

Requires **JDK 26** and Android SDK (`compileSdk 37.2`, `build-tools 37.0.0`).

```bash
./gradlew :core:dax-model:test :app:assembleRelease
```

Or use helper scripts in [scripts/](scripts/):

```bash
./scripts/build-release.sh
```

## License

Licensed under [GNU GPL-3.0](LICENSE).
