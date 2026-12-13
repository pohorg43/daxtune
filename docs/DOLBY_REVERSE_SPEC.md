# DaxTune — Техническая спецификация реверс-инжиниринга Dolby DAX3 (Phase 2)

> **Статус:** Подтверждено статическим анализом и read-only инспекцией живого устройства (Ground Truth Only)  
> **Тестовое устройство:** `OPLUS OP46C3` (`PAFM00`), Android **16** (API 36), `aarch64`  
> **Версия DAX:** `ro.vendor.dolby.dax.version = DAX3_3.8.5.20_r1` (`format_version = 3.5.1`, `tool_version = 3.10.2`)  
> **Root-среда:** Magisk (`u:r:magisk:s0`), RO EROFS разделы (`/vendor`, `/odm`, `/my_product`), активен сторонний модуль `NLSound v4.7` (bind-mount `/odm/etc/dolby/multimedia_dolby_dax_default.xml`)

---

## 1. Инвентарь Dolby-стека на устройстве

### 1.1. Ключевые системные свойства (Properties)

Подтверждены через `getprop` и статические ссылки в бинарях:

| Свойство | Значение на устройстве / Дефолт | Где читается / Назначение |
| :--- | :--- | :--- |
| `ro.vendor.dolby.dax.version` | `DAX3_3.8.5.20_r1` | `libaudioprocessingextimpl.so` (в т.ч. `checkDax312Version()` сравнивает с `DAX3_3.12.0.8_r1`) |
| `vendor.audio.dolby.dax.version` | `DAX3` | Маркер поколения DAX |
| `ro.vendor.audio.dolby.dax.support` | `true` | Поддержка DAX |
| `ro.oplus.audio.effect.type` | `dolby` | Тип аудио-эффекта OPLUS |
| `ro.vendor.audio.dolby.profile.default` | `2` | Профиль по умолчанию (`Music`) |
| `ro.vendor.dolby.brand` / `manufacturer` / `device` / `model` | `OPLUS` / `OPLUS` / `OP46C3` / `PAFM00` | Идентификация платформы |
| `persist.vendor.dolby.loglevel` | `2` (дефолт в коде: `2`) | Уровень логирования (`libswdap_sp.so`, `libswgamedap_sp.so`, `libswspatializer.so`, `libdapparamstorage_sp.so`); `>=2` — info/dump, `>=3` — verbose, `>=4` — trace |
| `vendor.dolby.dap.param.tee` | `0` (дефолт: `0`) | **Bitmask дампа применённых параметров DSP** в `DlbBufferAdapter::process` (`bit 0` → файл, `bit 1` → logcat) |
| `vendor.dolby.mi.metadata.log` | `"0"` | Логирование Media Intelligence метаданных (`Dap2Process::dumpMIMetadata`) |
| `vendor.dolby.debug.dap_pcm_dump` | `0` | PCM-дамп входа/выхода DAP (`EffectDap::process`) |

### 1.2. Процессы, HAL-сервисы и библиотеки

- **HIDL DMS HAL (OEM-переименованный namespace!):**
  - Интерфейс: **`vendor.dolby_sp.hardware.dmssp@2.0::IDms/default`** (`hwbinder`)
  - VINTF манифест: `/odm/etc/vintf/manifest/vendor.dolby.hardware.dms.xml`
  - Init RC: `/odm/etc/init/vendor.dolby_sp.hardware.dmssp@2.0-service.rc` (`user media`, `group audio media`, `mkdir /data/vendor/dolby 0770 media media`)
  - Процесс: `/odm/bin/hw/vendor.dolby_sp.hardware.dmssp@2.0-service` (SELinux: `u:object_r:hal_dms_default_exec:s0`)
  - Реализация: `/odm/lib64/vendor.dolby_sp.hardware.dmssp@2.0-impl.so` (46 KB) + `/odm/lib64/vendor.dolby_sp.hardware.dmssp@2.0.so` (256 KB) + **`/odm/lib64/libdlbdsservice_sp.so`** (445 KB)
- **Audio Effects HAL (`android.hardware.audio.effect@7.0::IEffectsFactory/default`):**
  - Конфиг эффектов: `/odm/etc/audio_effects.xml`
  - **DAP Effect:** `libswdap_sp.so` (`/odm/lib64/soundfx/libswdap_sp.so`, 2.3 MB)
    - **UUID:** `9d4921da-8225-4f29-aefa-39537a04bcaa`
    - **TYPE:** `46d279d9-9be7-453d-9d7c-ef937f675587`
    - Активен на глобальной сессии `0` (`dumpsys media.audio_flinger`); системный клиент — `com.oplus.audio.effectcenter` (`Priority: 1`, `Ctrl: yes`, `Locked: yes`).
  - **Game DAP Effect:** `libswgamedap_sp.so` — UUID `3783c334-d3a0-4d13-874f-0032e5fb80e2`
  - **Dolby Spatializer Effect:** `libswspatializer.so` — UUID `ccd4cf09-a79d-46c2-9aae-06a1698d6c8f` (использует `libspatializerparamstorage.so` со встроенными массивами профилей `SpatializerParamArray::mDynamicProfileParams/mMovieProfileParams/mMusicProfileParams/mCustomProfileParams/mCommonParams`, отдельного `dax-default-spatializer.xml` на данной прошивке нет).
  - **Dolby Volume Listeners:** `libdlbvol_sp.so` (music/ring/alarm/system/notification listeners).
  - **Вспомогательные модули:** `/odm/lib64/libdapparamstorage_sp.so` (24 KB — `EffectParamParser`, `DapParamStore`), `/odm/lib64/libdlbpreg_sp.so` (24 KB — `PregainSynchronizer`).

### 1.3. Файлы конфигурации, права и SELinux-контексты

| Путь | Владелец / Права | SELinux-контекст | Роль |
| :--- | :--- | :--- | :--- |
| `/odm/etc/dolby/multimedia_dolby_dax_default.xml` | `root:root`, `0644` | `u:object_r:vendor_configs_file:s0` | Основной XML конфигурации DAX3 (нестандартное имя OPLUS!) |
| `/data/vendor/dolby/` | `media:media`, `0770` | `u:object_r:vendor_data_file:s0` | Рабочая директория DMS |
| `/data/vendor/dolby/dax_sqlite3.db` | `media:audio`, `0600` | `u:object_r:vendor_data_file:s0` | SQLite-кэш распарсенного XML + пользовательские правки |
| `/data/vendor/dolby/dax-extra.xml` | *(опциональный)* | `u:object_r:vendor_data_file:s0` | **OEM Extra Tuning XML** (поддерживает live hot-reload через `RLTF`!) |

> **Важный вывод для автодетекта DaxTune:** нельзя хардкодить имя `dax-default.xml`! Автодетект должен:
> 1) искать XML по паттернам `*dax*default*.xml`, `dax-default*.xml`, `dax-default-spatializer.xml` в `/odm/etc/dolby`, `/my_product/etc/dolby`, `/vendor/etc/dolby`, `/system_ext/etc/dolby`, `/system/etc/dolby`;
> 2) дополнительно подтверждать активный путь чтением строк из `libdlbdsservice*.so` (при наличии доступа);
> 3) определять, модифицирован ли файл сторонним модулем, через `/proc/1/mountinfo` + `stat(st_dev)` + скан `/data/adb/modules/*`.

---

## 2. Алгоритм загрузки XML и синхронизации с `dax_sqlite3.db`

Подтверждено дизассемблированием `libdlbdsservice_sp.so`:

### 2.1. Загрузка основного XML (`DsContextManager::initDatabase` @ `0x424f8`, `loadXmlIfChanged` @ `0x432f0`)
1. Вызывается `DsContextManager::getChangedSignature(xmlPath, provider)` (`0x43b20`):
   - Вычисляется **MD5** файла `/odm/etc/dolby/multimedia_dolby_dax_default.xml`.
   - Сравнивается с таблицей `configuration` → ключ `'signature'` (на тестовом устройстве подтверждено точное совпадение: `54a8c27474ffed14d354a225e22423a8`).
2. Если MD5 **не изменился** и `database_version` совпадает (`1`), XML **не перечитывается** — используются данные из `dax_sqlite3.db`.
3. Если MD5 **изменился** (например, после подмены XML через systemless-модуль `zz_daxtune_overlay`):
   - `TuningFileParser::setTuningFile(path)` парсит новый XML (`libxml2.so`).
   - `DsContextManager::populateDatabase(deviceData, provider)` (`0x43484`) пересоздаёт/обновляет таблицы `dax_sqlite3.db` и записывает новый MD5 в `configuration.signature`.
   - Сразу после этого вызывается `DsContextManager::loadOemTuningLocked()` (`0x42624`).

### 2.2. Горячая подгрузка `/data/vendor/dolby/dax-extra.xml` (`loadOemTuningLocked` @ `0x42624`)
1. Проверяется наличие `/data/vendor/dolby/dax-extra.xml` через `stat()`.
2. Парсится XML; проверяется строгое совпадение `format_version` с основным XML (`3.5.1`). При несовпадении загрузка прерывается (`"OEM tuning format V=%s is not consistent..."`).
3. Для каждого `<tuning name="...">`:
   - Если `tuning.name` уже существует в основном XML — **отбрасывается** (`"Found OEM tuning [%s] already exists in the default tuning XML, drop it."`).
   - Если `tuning.name` уникально — добавляется в таблицу `tunings` с `custom_name = 'oem'`!
4. Для каждого `<device_id endpoint_port="..." id="...">`:
   - Если `device` ID уникален и не ссылается на дубликат из основного XML — добавляется в `device_tunings` с `custom_name = 'oem'`.
5. Вызывается `Provider::reloadCachedDeviceTunings()` (`0x5003c`).
6. **Триггер горячей перезагрузки без рестарта `audioserver`:**
   - Вызов `IDms::setIntParam(0x524c5446 /* 'RLTF' */, 1)` (`DolbyManagerService::setIntParam` @ `0x67508`) вызывает `DsManager::reloadTuningXml()` (`0x636a0`) → `DsContextManager::loadOemTuning()` → `DolbyManagerService::doOnDapParamUpdate(nullptr, 0)`.

---

## 3. Схема XML (`format_version 3.5.1`) и `dax_sqlite3.db`

### 3.1. Структура XML (`multimedia_dolby_dax_default.xml`)
Корневой элемент: `<device_data>`
- `<format_version major="3" minor="5" maintenance="1"/>`
- `<tool_version major="3" minor="10" maintenance="2"/>`
- `<preset id="1..3" name="detailed|balanced|warm" type="ieq">` → `<data><ieq-bands><band_ieq frequency="..." target="..."/>` (20 полос)
- `<preset id="0..10" type="geq">` → `<data><graphic-equalizer-bands><band_geq frequency="..." gain="..."/>` (20 полос)
- `<profile id="0..10" name="Dynamic|Movie|Music|Game1|Game2|Voice|Mobility_*|Bcap" group="default|mobility|capture">`:
  - Общие параметры профиля (`volume-modeler-enable`, `headphone-virtualizer-mode`, `mi-*`, `reverb-suppression-*`, `surround-decoder-diffuse-relocating-to-front-amount`)
  - `<endpoint_type name="speaker|headphone|other">` — параметры уровня profile×endpoint (`selected_ieq_preset_id`, `ieq-enable`, `ieq-amount`, `graphic-equalizer-enable`, `bass-enhancer-enable`, `virtual-bass-enable`, `volume-leveler-*`, `dialog-enhancer-*`, `surround-boost`, `surround-decoder-enable`, `volmax-boost`, `calibration-boost`, `hearing-protection-*`, `virtualizer-*`)
- `<tuning name="..." endpoint_type="speaker|headphone|other" mono_device="false" tuned_rate="48000" orientation="1|2" output_channels="2">` (26 тюнингов на тестовом устройстве):
  - `<device_id endpoint_port="internal_speaker|headphone|usb|bluetooth|hdmi|miracast" id="..."/>`
  - `<data>` — 65 tuning-параметров, включая:
    - `<audio-optimizer-enable>`, `<audio-optimizer-bands><band_optimizer frequency="..." gain_left="..." gain_right="..."/>` (20 полос)
    - `<regulator-enable>`, `<regulator-overdrive>`, `<regulator-distortion-slope>`, `<regulator-timbre-preservation>`, `<regulator-speaker-dist-enable>`, `<regulator-stress-amount>`, `<regulator-sibilance-suppress-*>`, `<regulator-tuning><band_regulator frequency="..." isolated_band="..." threshold_low="..." threshold_high="..."/>` (20 полос)
    - `<virtual-bass-mode>`, `<virtual-bass-overall-gain>`, `<virtual-bass-slope-gain>`, `<virtual-bass-rolloff-gain>`, `<virtual-bass-blend-linear-gain>`, `<virtual-bass-src-freqs>`, `<virtual-bass-mix-freqs>`, `<virtual-bass-mix-frequency>`, `<virtual-bass-subgains>`, `<virtual-bass-harmgains>`, `<virtual-bass-hybgains>`, `<virtual-bass-compressor-tuning>`
    - `<bass-enhancer-boost>`, `<bass-enhancer-cutoff-frequency>`, `<bass-enhancer-width>`, `<bass-extraction-enable>`, `<bass-extraction-cutoff-frequency>`, `<bass-mbdrc-enable>`, `<bass-mbdrc-tuning>`
    - `<complex-equalizer-enable>`, `<complex-equalizer-tuning-left/right>`
    - `<output-mode><mix_matrix><element value="..."/>`, `<volume-modeler-calibration>`, `<volume-leveler-compressor-enable>`, `<speaker-virtualizer-mode>`, `<advanced-speaker-virtualizer-*>`, `<height-filter-mode>`, `<virtualizer-*-speaker-angle>`

### 3.2. Таблицы `dax_sqlite3.db` (7 таблиц)

| Таблица | `custom_name` строки | Примечание |
| :--- | :--- | :--- |
| `configuration` | *(key-value)* | `signature` (MD5 XML), `version` (`3.5.1`), `database_version` (`1`), `Profile` (`2`), `State` (`true`), `AtmosGameSystemGain` (`0`), маппинг портов (`internal_speaker`, `headphone`, `bluetooth`, `usb`, `hdmi`, `miracast`) |
| `profiles` | `default` + `custom` | 11 профилей × 2 строки (22 строки) |
| `profile_endpoints` | `default` + `custom` | 11 профилей × 3 endpoint × 2 (66 строк) |
| `geq_presets` | `default` + `custom` | Пользовательские/дефолтные 20-полосные GEQ-кривые |
| `ieq_presets` | `default` | 3 пресета IEQ (`detailed`, `balanced`, `warm`) |
| `tunings` | `default` *(+ `oem` из `dax-extra.xml`)* | **65 столбцов** — хранит ВСЕ tuning-параметры (`audio_optimizer_*`, `regulator_*`, `virtual_bass_*`, `bass_*`, `complex_equalizer_*`, `volume_modeler_calibration`); поле `is_readonly='1'` для `default` |
| `device_tunings` | `default` *(+ `oem`)* | 34 маппинга `(device, port) → tuning_id` |

> **Вывод по Direct SQLite Sync:** `dax_sqlite3.db` содержит **полную копию** как профилей (`custom`), так и всех 65 параметров `tunings`. Однако `libdlbdsservice_sp.so` держит кэш в памяти процесса `dms-sp-hal-2-0`, поэтому изменение `dax_sqlite3.db` вступает в силу либо при перезапуске `dms-sp-hal-2-0`/перезагрузке, либо **мгновенно без перезапуска** через `dax-extra.xml` + `RLTF` (или live `AudioEffect` `setParamValues`).

---

## 4. Каталог DSP-параметров, FourCC ID и жёсткие лимиты (`libswdap_sp.so`)

### 4.1. Мастер-таблица FourCC ID (`Dap2Process::setParam` @ `0x13b1ec`)

Внутренний DSP-движок `libswdap_sp.so` принимает **84 параметра по 32-битным little-endian FourCC ID**. Ключевые параметры для DaxTune:

| FourCC (LE) | Hex ID | C-функция `dap_cpdp_*` | Формат / Шкала |
| :--- | :--- | :--- | :--- |
| `gebs` | `0x73626567` | `dap_cpdp_graphic_equalizer_bands_set` | `[N, freq[N], gain[N]]` (`2N+1` int32), `1/16 dB` |
| `iebs` | `0x73626569` | `dap_cpdp_ieq_bands_set` | `[N, freq[N], target[N]]` (`2N+1` int32), `1/16 dB` |
| `iea\0` | `0x00616569` | `dap_cpdp_ieq_amount_set` | `[val]` (`0..16`) |
| `aoon` | `0x6e6f6f61` | `dap_cpdp_audio_optimizer_enable_set` | `[0\|1]` |
| `aobs` | `0x73626f61` | `dap_cpdp_audio_optimizer_bands_set` | `[N, nCh, freq[N], ch0[N], ch1[N], ...]`, `1/16 dB` |
| `aron` | `0x6e6f7261` | `dap_cpdp_regulator_enable_set` | `[0\|1]` |
| `arbs` | `0x73627261` | `dap_cpdp_regulator_tuning_set` | `[N, freq[N], thr_low[N], thr_high[N], isolated[N]]` (`4N+1` int32), `1/16 dB` |
| `arod` | `0x646f7261` | `dap_cpdp_regulator_overdrive_set` | `[val]`, `1/16 dB` |
| `ards` | `0x73647261` | `dap_cpdp_regulator_distortion_slope_set` | `[val]` |
| `artp` | `0x70747261` | `dap_cpdp_regulator_timbre_preservation_set` | `[val]` |
| `arde` | `0x65647261` | `dap_cpdp_regulator_speaker_distortion_enable_set` | `[0\|1]` |
| `arsa` | `0x61737261` | `dap_cpdp_regulator_stress_amount_set` | `[val]` |
| `rsse` / `rssa` | `0x65737372` / `0x61737372` | `dap_cpdp_regulator_sibilance_suppress_*` | enable / amounts |
| `vbm\0` | `0x006d6276` | `dap_cpdp_virtual_bass_mode_set` | `[0..3]` (0=off, 1=delay, 2=harmonic, 3=hybrid) |
| `vbog` | `0x676f6276` | `dap_cpdp_virtual_bass_overall_gain_set` | `[val]`, `1/16 dB` |
| `vbsg` | `0x67736276` | `dap_cpdp_virtual_bass_slope_gain_set` | `[val]`, dB/oct |
| `vbrg` | `0x67726276` | `dap_cpdp_virtual_bass_rolloff_gain_set` | `[val]` |
| `vbbg` | `0x67626276` | `dap_cpdp_virtual_bass_blend_linear_gain_set` | `[val]` |
| `vbsf` | `0x66736276` | `dap_cpdp_virtual_bass_src_freqs_set` | `[freq_low, freq_high]` (Hz) |
| `vbmf` | `0x666d6276` | `dap_cpdp_virtual_bass_mix_freqs_set` | `[freq_low, freq_high]` (Hz) |
| `vbmx` | `0x786d6276` | `dap_cpdp_virtual_bass_mix_frequency_set` | `[freq]` (Hz) |
| `vbhm` / `vbhb` / `vbct` | `0x6d686276` / `0x62686276` / `0x74636276` | `dap_cpdp_virtual_bass_{harmgains,hybgains,compressor_tuning}_set` | массивы |
| `beb\0` / `becf` / `bew\0` | `0x00626562` / `0x66636562` / `0x00776562` | `dap_cpdp_bass_enhancer_{boost,cutoff_frequency,width}_set` | boost (`1/16 dB`), Hz, `1/16 oct` |
| `bexe` / `bexf` | `0x65786562` / `0x66786562` | `dap_cpdp_bass_extraction_{enable,cutoff_frequency}_set` | `[0\|1]`, Hz |
| `bmde` / `bmdt` | `0x65646d62` / `0x74646d62` | `dap_cpdp_bass_mbdrc_{enable,tuning}_set` | `[0\|1]`, массив |
| `dvle` / `dvla` / `dvli` / `dvlo` / `dvlc` | `0x656c7664` / `0x616c7664` / `0x696c7664` / `0x6f6c7664` / `0x636c7664` | `dap_cpdp_volume_leveler_*_set` | enable, amount, in/out target (`1/16 dB`), comp |
| `dvme` / `dvmc` | `0x656d7664` / `0x636d7664` | `dap_cpdp_volume_modeler_{enable,calibration}_set` | `[0\|1]`, `1/16 dB` |
| `dea\0` / `ded\0` | `0x00616564` / `0x00646564` | `dap_cpdp_de_{amount,ducking}_set` | Dialog Enhancer |
| `ngon` / `dsb\0` / `sdfa` | `0x6e6f676e` / `0x00627364` / `0x61666473` | `dap_cpdp_surround_decoder_enable` / `surround_boost` / `diffuse_relocating` | enable, `1/16 dB`, amount |
| `hvm\0` / `svm\0` / `svsb` | `0x006d7668` / `0x006d7673` / `0x62737673` | `dap_cpdp_{headphone,speaker}_virtualizer_mode` / `start_band` | mode, band |
| `vmb\0` / `plb\0` / `preg` / `pstg` / `vol\0` | `0x00626d76` / `0x00626c70` / `0x67657270` / `0x67747370` / `0x006c6f76` | `volmax_boost` / `calibration_boost` / `pregain` / `postgain` / `system_gain` | `1/16 dB` |
| `mdee`/`mdle`/`miee`/`msce`/`mvbe` | `0x6565646d`..`0x6562766d` | `dap_cpdp_mi2*_steering_enable_set` | `[0\|1]` (Media Intelligence) |
| `ceqt` | `0x74716563` | `dap_cpdp_complex_equalizer_tuning_set` | комплексный EQ |
| `hpon`/`hpaa`/`hpar`/`hpat`/`hptw` | `0x6e6f7068`..`0x77747068` | `dap_cpdp_hearing_protection_*_set` | защита слуха |

### 4.2. Жёсткие аппаратные/DSP clamp-лимиты (извлечены из `dap_cpdp_*_set`)

| Параметр | Raw-диапазон в коде `libswdap_sp.so` | Физический диапазон | Рекомендуемый Standard-лимит DaxTune |
| :--- | :--- | :--- | :--- |
| `graphic-equalizer-bands` (`gebs`) | `[-576, +576]` | `-36.0 .. +36.0 dB` | `-12.0 .. +12.0 dB` (Expert: до `±24 dB`) |
| `ieq-bands` (`iebs`) | `[-480, +480]` | `-30.0 .. +30.0 dB` | `-12.0 .. +12.0 dB` |
| `ieq-amount` (`iea`) | `[0, 16]` | `0 .. 100%` | `[0, 16]` |
| `audio-optimizer-bands` (`aobs`) | `[-480, +480]` | `-30.0 .. +30.0 dB` | `-12.0 .. +12.0 dB` (Expert: до `±24 dB`) |
| `regulator-overdrive` (`arod`) | `[0, 192]` | `0.0 .. +12.0 dB` | **Только Expert** |
| `regulator-distortion-slope` (`ards`) | `[0, 16]` | `0 .. 16` | **Только Expert** |
| `regulator-timbre-preservation` (`artp`) | `[0, 16]` | `0 .. 16` | **Только Expert** |
| `virtual-bass-mode` (`vbm`) | `[0, 3]` | `0..3` | `[0, 3]` |
| `virtual-bass-overall-gain` (`vbog`) | `[-480, 0]` | `-30.0 .. 0.0 dB` | `[-30.0, 0.0 dB]` |
| `virtual-bass-slope-gain` (`vbsg`) | `[-3, 0]` | `-3 .. 0 dB/oct` | `[-3, 0]` |
| `virtual-bass-subgains` | `[-480, +96]` | `-30.0 .. +6.0 dB` | `[-30.0, +6.0 dB]` |
| `virtual-bass-src-freqs` (`vbsf`) | low `[30, 90]`, high `[90, 270]` | Hz | `[30..90]`, `[90..270] Hz` |
| `virtual-bass-mix-freqs` (`vbmf`) | low `[0, 375]`, high `[281, 938]` | Hz | `[0..375]`, `[281..938] Hz` |
| `bass-enhancer-boost` (`beb`) | `[0, 384]` | `0.0 .. +24.0 dB` | `0.0 .. +12.0 dB` (Expert: `+24.0 dB`) |
| `bass-enhancer-cutoff-frequency` (`becf`) | `[20, 2000]` | `20 .. 2000 Hz` | `[20, 2000] Hz` |
| `bass-enhancer-width` (`bew`) | `[2, 64]` | `0.125 .. 4.0 oct` (`1/16 oct`) | `[2, 64]` |
| `bass-extraction-cutoff-frequency` (`bexf`) | `[45, 500]` | `45 .. 500 Hz` | `[45, 500] Hz` |
| `volume-leveler-amount` (`dvla`) | `[0, 10]` | `0 .. 10` | `[0, 10]` |
| `volume-leveler-in/out-target` (`dvli`/`dvlo`) | `[-640, 0]` | `-40.0 .. 0.0 dB` | `[-40.0, 0.0 dB]` |
| `volume-modeler-calibration` (`dvmc`) | `[-320, +320]` | `-20.0 .. +20.0 dB` | `[-20.0, +20.0 dB]` |
| `dialog-enhancer-amount` (`dea`) | `[0, 16]` | `0 .. 16` | `[0, 16]` |
| `surround-boost` (`dsb`) | `[0, 96]` | `0.0 .. +6.0 dB` | `[0.0, +6.0 dB]` |
| `volmax-boost` (`vmb`) / `calibration-boost` (`plb`) | `[0, 192]` | `0.0 .. +12.0 dB` | `0.0 .. +6.0 dB` (Expert: `+12.0 dB`) |
| `pregain` (`preg`) / `postgain` (`pstg`) | `[-2080, +480]` | `-130.0 .. +30.0 dB` | **Только Expert** (выше `0 dB` риск клиппинга) |

### 4.3. Bass MBDRC (`bmdt`): кривая и полосы MFB

Подтверждено по `dap_cpdp_bass_mbdrc_tuning_set` и обработчику MBDRC в `libswdap_sp.so`:

- `bmdt` хранит 8 наборов по 10 int32; пороги, усиления и `postGain` заданы в raw `1/16 dB`.
- Для входного уровня `x`, порогов `t1..t4` и наклонов `gainLow`/`gainHigh` статическая целевая кривая имеет пять зон:
  ```text
  x <= t1       : gainLow
  t1 < x < t2   : gainLow * (t2 - x) / (t2 - t1)
  t2 <= x <= t3 : 0
  t3 < x < t4   : gainHigh * (x - t3) / (t4 - t3)
  x >= t4       : gainHigh
  ```
  Затем добавляется `postGain`. В DSP целевой коэффициент сглаживается отдельно: используется release при росте целевого усиления и attack при снижении. Участок после `t4` — постоянная полка `gainHigh`, не жёсткий лимитер.
- MFB-анализ формирует 20 групп из поддиапазонов; MBDRC читает первые 8. Номинальные центры первых восьми групп при 48 кГц: **47, 141, 234, 328, 469, 656, 844 и 1031 Гц**. Это номинальные центры групп, не утверждение о точных частотах crossover.
- Графический редактор отображает статическую целевую кривую в пределах `-100..0 dBFS` и `-30..+30 dB`; динамическое сглаживание не является частью этой статической кривой.

---

## 5. IPC-транспорт Live Preview (подтверждённые протоколы)

### 5.1. Путь А (Приоритетный, универсальный, Pure Kotlin): `AudioEffect` → `libswdap_sp.so`

`DapEffectContext::setParam(int paramId, uint32_t size, void* data)` (`libswdap_sp.so` @ `0x12e624`, jump table @ `0x2272d`):

| `paramId` | Обработчик в `libswdap_sp.so` | Назначение |
| :--- | :--- | :--- |
| **`0` (`0x00`)** | `DapEffectContext::setParamValues(void*, uint32_t)` (`0x12e9c8`) | **Прямое live-применение ЛЮБОГО из 84 FourCC-параметров в `Dap2Process::setParam()` без рестарта `audioserver`!** |
| **`4` (`0x04`)** | `DapEffectContext::setSelectedTuningDevice(void*, uint32_t)` (`0x12eb78`) | Смена активного тюнинга порта (проксирует в `IDms`) |
| **`5` (`0x05`)** | `DapEffectContext::setDapParameter(void*, uint32_t)` (`0x12eca0`) | Проксирует пакет прямо в `IDms::setDapParam` (переключение профиля, GEQ/IEQ, profile-параметров) |
| **`18` (`0x12`)** | `EffectContext::setBypass(void*, uint32_t)` (`0x12d45c`) | Вкл/выкл bypass эффекта |
| **`21` (`0x15`)** | `DapEffectContext::setAudioFlags(void*, uint32_t)` (`0x12eda8`) | Аудио-флаги |
| **`10010` (`0x271a`)** | OPLUS custom | Сохраняет int32 в `[this + 0xc0]` |

**Точный бинарный формат `EffectParamParser` для `paramId = 0x00` (`libdapparamstorage_sp.so` @ `0x3344`, `0x3430`):**
Все поля — `int32_t` little-endian:
```c
struct DapEffectParamPacket {
    int32_t commitDevice;      // audio_devices_t passed to EndpointParamCache::commit()!
                               // 0x40000000 (AUDIO_DEVICE_OUT_DEFAULT) commits default cache AND
                               // falls through to commit mCurrentDevice automatically (0x138fc4)!
    int32_t numParams;         // количество записей
    struct Entry {
        int32_t audioDevice;   // audio_devices_t (0x40000000=DEFAULT, 0x2=SPEAKER, 0x4/0x8=WIRED, 0x80=BT_A2DP, 0x4000000=USB, 0x20000000=BLE)
        int32_t fourccId;      // Little-endian FourCC из таблицы 4.1 (напр. 0x73626567 = 'gebs')
        int32_t valueCount;    // число int32 значений
        int32_t values[valueCount];
    } entries[numParams];
};
```
**Ключевое архитектурное преимущество:**
- Эфемерное открытие `AudioEffect(TYPE=46d279d9-9be7-453d-9d7c-ef937f675587, UUID=9d4921da-8225-4f29-aefa-39537a04bcaa, priority=10, audioSession=0)` из `RootService` с **немедленным `release()` сразу после `setParameter()`** позволяет менять все 84 DSP-параметра на лету на чистом Kotlin/Java без C++/NDK, **не отбирая постоянный `Ctrl=yes`** у системного `com.oplus.audio.effectcenter` (`Priority=1`)!

### 5.2. Путь Б (Прямой HIDL `IDms` + Hot-Reload `dax-extra.xml`)

Декодированная таблица транзакций `vendor.dolby_sp.hardware.dmssp@2.0::IDms` (`BnHwDms::onTransact` @ `0x289bc`, jump table @ `0x146e6`):

| Tx | Метод `IDms` | Tx | Метод `IDms` |
| :--- | :--- | :--- | :--- |
| `0x01` | `registerClient` | `0x0d` | `getSelectedTuningDevice` |
| `0x02` | `unregisterClient` | `0x0e` | `setSelectedTuningDevice` |
| `0x07` | `getStoredParams` | `0x10` | `getActiveDevice` |
| `0x08` | `setDapParam` | `0x12` | `getChannelCount` |
| `0x09` | `getDapParam` | `0x14` | `getIntParam` |
| `0x0a` | `getProfileName` | `0x15` | `setIntParam` |
| `0x0b` | `getAvailableTuningDevicesLen` | `0x16` | `getIntParams` |
| `0x0c` | `getAvailableTuningDevices` | `0x17` | `setIntParams` |

**Формат `IDms::setDapParam` (`EventHandler::parseAndSendParam` @ `0x646e4`):**
Первые 4 байта — opcode (big-endian-like high byte):
- `0x00000000` — состояние DAP / профиль
- `0x01000000` — `DsManager::setParameter(profile, paramId, values[])` (`[opcode, reserved, profile, paramId, values...]`)
- `0x02000000` — `DsManager::setProfilePortParameter(profile, port, paramId, values[])` (`[opcode, reserved, profile, port, paramId, values...]`)
- `0x0A000000` — выбор активного профиля
- `0x0C000000` — `DsManager::resetProfile(profile)`

**Ключевые FourCC для `IDms::getIntParam` / `setIntParam` (`0x6714c`, `0x67508`):**
- `setIntParam(0x524c5446 /* 'RLTF' */, 1)` → **`DsManager::reloadTuningXml()`** (перезагружает `/data/vendor/dolby/dax-extra.xml` и рассылает `onDapParamUpdate` всем активным эффектам!).
- `getIntParam`: `'DAPO'` (DAP enabled), `'SPKM'` (isMonoInternalSpeaker), `'SPKP'` (isSpeakerPortraitMode), `'AGSG'` (AtmosGameSystemGain), `'DEAM'` (DialogEnhancerAmount), `'ADEV'` (ActiveDevice), `'CHCT'` (ChannelCount), `'DTFV'` (DefaultXmlFormatVersion).

---

## 6. Механика программной верификации (`vendor.dolby.dap.param.tee`)

Подтверждено в `dolby::DlbBufferAdapter::process` (`libswdap_sp.so` @ `0x132f94..0x133240`):
- Читает `property_get_int32("vendor.dolby.dap.param.tee", 0)` на каждом цикле обработки.
- **Bit 1 (`val & 2`, т.е. `2` или `3`):** если `persist.vendor.dolby.loglevel >= 2` (по умолчанию уже `2`!), пишет все активные параметры DSP в **logcat**:
  - Tag: `DlbDlbBufferAdapter`
  - Формат: `Effect dumpParams(<fourcc> = #<len>[<v0>, <v1>, ...])`
- **Bit 0 (`val & 1`, т.е. `1` или `3`):** записывает дамп параметров в текстовый файл (`effect_params.txt` / `aprocessor_params.txt`, `fopen(..., "wb")`).
- **Использование в DaxTune Inspector & автотестах:** временная установка `setprop vendor.dolby.dap.param.tee 2` → чтение `logcat -s DlbDlbBufferAdapter` → мгновенный возврат `setprop vendor.dolby.dap.param.tee 0`. Позволяет со 100% точностью подтверждать, что изменённый в UI параметр реально дошёл до `dap_cpdp_*` без модификации системных файлов.

---

## 7. Выводы для реализации (Фазы 3–4)

1. **NDK не нужен для MVP v1!** Путь через `AudioEffect` (`paramId = 0x00` `setParamValues` + `0x05` `setDapParameter` + `0x04` `setSelectedTuningDevice`) покрывает **все 84 `dap_cpdp_*` параметра** на чистом Kotlin в `RootService` и не привязан к OEM-имени HIDL-сервиса (`dmssp@2.0`). `native/dax-bridge` остаётся опциональным модулем только если в будущем понадобится прямой вызов `IDms::setIntParam('RLTF', 1)` на устройствах без поддержки `setParamValues`.
2. **Персистентность:** `zz_daxtune_overlay` (подмена активного XML в `/odm/etc/dolby/multimedia_dolby_dax_default.xml` с приоритетом поверх `NLSound`) автоматически запускает перечитку `dax_sqlite3.db` самим `libdlbdsservice_sp.so` по MD5 `configuration.signature`.
3. **Учёт модифицированного XML (`NLSound`):** подтверждено на реальном устройстве — `stat()` показывает `dev=fe4b` (f2fs) vs `dev=fe1d` (erofs), а `/proc/1/mountinfo` прямо указывает `/adb/modules/NLSound/extra_partitions/odm/etc/dolby/multimedia_dolby_dax_default.xml`. Трёхслойная модель (OEM Stock / External Mod Base / DaxTune Semantic Diff) полностью готова к реализации.
