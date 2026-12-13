# DaxTune: план модернизации (20 пунктов)

Восстановленный план развития интерфейса DaxTune на базе Material 3 Expressive. Исходно план обсуждался по одному пункту в чате opencode 2026-12-10 (сессия `ses_da911c656ffebcZ3GOhRnPveSP`); последний пункт согласован в 02:45, реализация начата в 02:48. Исходные формулировки сохранены в локальном дампе `~/.cache/dax_plan_raw.md`, который не входит в репозиторий.

Статусы ниже отражают состояние кода на 2026-12-11 после Этапов 1–4 модернизации, сборки `releaseFast` и проверочной R8-сборки `release`. Это не финальная приёмка: визуальные и жестовые сценарии требуют smoke-теста на устройстве.

## Легенда

- **Готово** — основной объём пункта реализован и используется в приложении.
- **Частично** — есть рабочий фундамент или отдельные компоненты, но пункт не закрыт полностью.
- **Не начато** — целенаправленной реализации пункта ещё не было.

## Сводная таблица

| № | Пункт | Статус |
|---|-------|--------|
| 1 | Единая система форм, типографики и отступов | Готово |
| 2 | Адаптивная навигация и компоновка | Готово |
| 3 | Accessibility-модель Expressive-компонентов | Частично |
| 4 | Выразительные формы и shape-морфинг | Не начато |
| 5 | Единая система карточек и поверхностей | Частично |
| 6 | Единая система sheets и диалогов | Частично |
| 7 | Гибридная система слайдеров на `SliderState` | Не начато |
| 8 | Адаптивные lazy-коллекции и анимации элементов | Частично |
| 9 | Современная типографика и полная локализация | Частично |
| 10 | Единая цветовая система Material 3 Expressive | Готово |
| 11 | Единая система иконок и визуальных состояний | Частично |
| 12 | Единая система motion-анимаций | Частично |
| 13 | Сохранение UI-состояния и разделение состояния | Частично |
| 14 | Единая система loading / empty / error | Частично |
| 15 | Expressive-обновление EQ и DSP-графиков | Частично |
| 16 | Выразительный выбор темы в настройках | Не начато |
| 17 | Интерактивные состояния Dolby и переключателей | Частично |
| 18 | Выразительные жесты и обратная связь | Частично |
| 19 | Expressive-навигация внутри Tuner | Частично |
| 20 | Expressive Top App Bar и сворачиваемые заголовки | Не начато |

## Детали по пунктам

### 1. Единая система форм, типографики и отступов

- Формы карточек, диалогов, sheets и кнопок через expressive shape-токены.
- Общая иерархия заголовков, подписей и числовых значений Hz/dB/Q.
- Согласованная шкала отступов и плотности интерфейса.

**Статус: готово (основа).** Добавлены `DaxShapes.kt`, `DaxTypography.kt`, `DaxDimens.kt`; тема передаёт `shapes` и `typography` в `MaterialExpressiveTheme`. Токены применены в Dashboard, Tuner, Dolby-профилях и Dolby-проперти. Часть локальных форм и размеров ещё остаётся в экранах.

### 2. Адаптивная навигация и компоновка

- `NavigationSuiteScaffold`, `NavigationBar`, `NavigationRail`/`WideNavigationRail`.
- Adaptive window information для размеров и posture foldable-устройств.
- Двухпанельный Dashboard и Tuner, адаптивные сетки, ограничение ширины контента.

**Статус: готово.** `NavigationSuiteScaffold` выбирает нижнюю панель или rail по `currentWindowAdaptiveInfoV2()`. Dashboard переходит в две колонки при ширине ≥1000dp, Tuner — в двухпанельный режим с панелью разделов и редактором. `DaxAdaptiveTileGrid` даёт 2–4 колонки, ширина контента ограничена на больших экранах. Нужен smoke-тест на реальных размерах и foldable.

### 3. Accessibility-модель Expressive-компонентов

- Единый toggle-контрол для строк со `Switch`, роли `Role.Switch`/`Role.RadioButton`/`Role.Button`.
- Семантика power orb, выбранных профилей, быстрых переключателей и connected-групп.
- `rangeInfo`, `stateDescription` и custom actions для EQ-графиков.
- Минимум 48dp для интерактивных областей, описания для Canvas-иконок, TalkBack/keyboard.

**Статус: частично.** Строки настроек получили `Role.Switch`, селекторы Tuner — `Role.RadioButton`, `ExpressiveSlider` — `setProgress` и `disabled()`, иконки — `contentDescription` через `DaxIcons`. Остаются `rangeInfo`, `stateDescription`, custom actions для EQ-графиков и систематические 48dp-цели.

### 4. Выразительные формы и shape-морфинг

- `MaterialShapes` и shape-токены для hero-карточки Atmos, профилей, быстрых переключателей.
- Форма как часть состояния: active/off/error, раскрытие секций, empty/loading.
- Плавные shape-транзиции без визуального хаоса в базовых контролах.

**Статус: не начато.** `MaterialShapes` в проекте не используются; карточки имеют статические формы.

### 5. Единая expressive-система карточек и поверхностей

- `DaxSectionCard`, `DaxExpressiveCard`, `DaxOutlinedCard`, `DaxCollapsibleCard`, `DaxInfoCard`.
- Единые `containerColor`, `contentColor`, `tonalElevation`, `outlineVariant`.
- Состояния default/selected/active/disabled/error и токены `surfaceContainer*`.

**Статус: частично.** Есть `DaxSectionCard` (Tuner, Settings) и `DaxAdaptiveTileGrid`; `DaxModalSheet` как класс отсутствует, sheets реализованы через `DaxPredictiveModalSheet`. Остальных вариантов карточек нет, многие экраны всё ещё используют собственные `Card`/`Surface`.

### 6. Единая система sheets и диалогов

- `DaxModalSheet`, `DaxConfirmDialog`, `DaxEditorDialog` с едиными shape, drag handle, insets и motion.
- Переопределяемые `sheetState`, разрешённые состояния, partial expansion, форма, цвета и содержимое.
- `BasicAlertDialog` только для нестандартного содержимого.

**Статус: частично.** Все семь нижних sheets используют `DaxPredictiveModalSheet` с единым predictive-back поведением. Класс `DaxModalSheet` отсутствует; обёрток `DaxConfirmDialog`/`DaxEditorDialog` нет, диалоги по-прежнему создаются через `AlertDialog` напрямую.

### 7. Гибридная система слайдеров на `SliderState`

- Сохранить кастомный `ExpressiveSlider` для GEQ/PEQ, магнитных ступеней, биполярных значений и haptics.
- Для простых параметров использовать `SliderState`, stateful `Slider`, `CenteredTrack`, `Saver`.
- Общий `DaxSliderRow` для подписи, значения, единиц и accessibility.

**Статус: не начато.** `SliderState` и `DaxSliderRow` не используются; кастомный магнитный слайдер остаётся единственной реализацией.

### 8. Адаптивные lazy-коллекции и expressive-анимации элементов

- `LazyColumn` и `LazyVerticalGrid(GridCells.Adaptive)` вместо длинных `Column.verticalScroll`.
- Стабильные `key`/`contentType`, `animateItem`, sticky-заголовки секций.
- Адаптивные отступы и размеры карточек; EQ-графики и магнитная физика остаются как есть.

**Статус: частично.** `LazyColumn` с `animateItem` есть только в Dashboard. Tuner, Presets, Settings, Dolby-профили и диагностика используют `verticalScroll`; `LazyVerticalGrid` и sticky-заголовков нет.

### 9. Современная типографика и полная локализация

- Миграция оставшихся `OutlinedTextField(value/onValueChange)` на `TextFieldState`.
- Expressive-типографика и отдельные стили для dB/Hz/Q/задержек/Dolby-параметров.
- Вынос строк в `strings.xml`, русские переводы, проверка длинных строк и large font.
- Лаконичные формулировки без пояснений в скобках; GEQ/PEQ/DAX/Q не переводятся.

**Статус: частично.** Миграция `OutlinedTextField` на `TextFieldState` завершена в `PresetsScreen`, `DolbyPropsSection` и `ComplexEqSection`; моно- и числовые стили получили `tnum`. Остаются отдельные hardcoded-подписи (`Reset`, `L`/`R`, `AutoEQ`) и проверка large font/длинных строк.

### 10. Единая цветовая система Material 3 Expressive

- `MaterialTheme.colorScheme`, `surfaceContainer*`, `primary/secondary/tertiary`, `errorContainer`.
- Tonal elevation вместо множества границ; выразительная светлая схема.
- Dynamic color и фирменная палитра как отдельные режимы.
- Убрать глобальное alpha-затемнение секций.

**Статус: готово.** Используются M3 color scheme, `surfaceContainer*`, tonal-состояния и dynamic color; светлая/тёмная схемы настроены. Глобальное затемнение через `Modifier.alpha(controlsDimAlpha)` удалено; локальные `Color(...)` остались только в градиентах профилей как намеренная графика.

### 11. Единая система иконок и визуальных состояний

- Лёгкие собственные `ImageVector` для power/reset/lock/chevron/speaker/headphones/tuning/settings/навигации.
- Canvas оставить для EQ, waveform, декоративных эффектов и магнитной шкалы.
- Состояния selected/active/disabled/error/pressed/loading; filled/outlined вместо только alpha.
- Корректные `contentDescription` и touch targets.

**Статус: частично.** Статичные управляющие иконки и все `QuickToggleId` переведены в `DaxIcons` (`ImageVector`) и используются через `Icon`; добавлены описания для icon-only действий. Остаются навигационный `NavExpressiveIcon`, два Canvas-глифа в `DspCurveCanvas`, fallback в `DolbyProfileTiles` и отдельная иконка Lock.

### 12. Единая система motion-анимаций

- Перевести появление карточек, раскрытие секций, состояния и навигацию на expressive motion tokens.
- Унифицировать stagger и shape/motion-переходы.
- Сохранить физику магнитного слайдера и EQ, полный FPS без battery throttling.

**Статус: частично.** `MotionScheme.expressive()` используется; переходы вкладок и Predictive Back переведены на `defaultEffectsSpec`, есть общий подход к settle-анимациям. Локальные `spring`/`tween` ещё остаются в `ExpressiveSlider` и графиках; полной миграции нет.

### 13. Сохранение UI-состояния и разделение состояния

- `rememberSaveable` для локального UI-состояния, отдельные `UiState` экранов.
- `DaxTuneController` остаётся владельцем domain-операций, не превращается в огромный ViewModel.
- `SavedStateHandle` только для восстановления после пересоздания; state hoisting.
- При новом запуске приложения всегда открывается Overview.

**Статус: частично.** Есть `MainNavigationState`/ViewModel, `rememberSaveable`, `SaveableStateHolder` и saveable ScrollState. Отдельных `UiState`-классов и `SavedStateHandle` нет; часть transient-состояния (например, preview импорта/экспорта пресетов) не сохраняется. Старт с Overview сохранён.

### 14. Единая система loading / empty / error

- `DaxLoadingState`, `DaxEmptyState`, `DaxErrorState`, `DaxInlineProgress`.
- `LoadingIndicator`, `ContainedLoadingIndicator`, `WavyLinearProgressIndicator`, determinate progress.
- Единые отступы, motion, семантика и локализация; разные визуальные индикаторы сохраняются намеренно.

**Статус: частично.** Есть `ExpressiveLoadingIndicator`, который оборачивает `ContainedLoadingIndicator`/`LoadingIndicator` и используется на нескольких экранах. Общих компонентов empty/error и единой модели состояний нет.

### 15. Expressive-обновление EQ и DSP-графиков

- Общее оформление GEQ/IEQ/Optimizer/PEQ: сетка, оси, подписи, выбранная точка.
- `TextMeasurer` и density-aware размеры; expressive shape/motion активной полосы.
- Адаптивные размеры, семантика частоты/gain/Q/полосы.
- Сохранить магнитное взаимодействие и полный FPS; состояния active/bypass/disabled/modified.

**Статус: частично.** В `ComplexEqEditorCanvas` нативный `nativeCanvas.drawText` заменён на `TextMeasurer`/`drawText`; подписи осей и номера фильтров кэшируются, используются `DaxTextStyles` (`tnum`) и цвета темы. `DspCurveCanvas` уже рисовал подписи Compose `Text` — они переведены на `DaxTextStyles`. Остаются семантика частоты/gain/Q/полосы и expressive motion активной полосы.

### 16. Выразительный выбор темы в настройках

- Явная группа System/Light/Dark на `ButtonGroup`/`ToggleButton` вместо циклической кнопки.
- `RadioButton`-семантика, expressive-анимация формы и ширины.
- Dynamic color остаётся отдельной настройкой.

**Статус: не начато.** В Settings тема по-прежнему переключается циклически (SYSTEM → LIGHT → DARK → SYSTEM). Dynamic color уже вынесен отдельным переключателем.

### 17. Интерактивные состояния Dolby и быстрых переключателей

- Power orb: on/off/transitioning/error.
- Переключатели: on/off/disabled/unavailable.
- Профили: selected/available/applied/pending.
- Состояние через tonal color, shape, контур и motion, а не общую прозрачность.
- Убрать затемнение целых секций; сохранить haptics; ошибка с повтором.

**Статус: частично.** Power orb получил переходную пульсацию и блокировку повторного клика при `isToggling`; профили и быстрые переключатели используют tonal-акценты и приглушение при выключенном Dolby, глобальное затемнение секций удалено. Отдельных error/unavailable/pending-состояний и повтора ошибки пока нет.

### 18. Выразительные жесты и интерактивная обратная связь

- Единые press/drag/focus-состояния и expressive focus ring.
- Реакция на изменение значения до завершения операции.
- Haptics для detent-переходов, переключателей и подтверждений.
- Predictive back для sheets, диалогов и адаптивной навигации; pending-состояния.
- Полный FPS и текущая физика магнитного слайдера.

**Статус: частично.** Реализованы Predictive Back (системный Back, M3 glide/scale-fade, slides для sheets) и haptics. Единой системы focus/press-состояний и focus ring нет; pending-состояния ограничены.

### 19. Expressive-навигация внутри Tuner

- Заменить длинный ряд `FilterChip` на `ButtonGroup`/`ToggleButton` single-select.
- `Role.RadioButton` и единая selected-семантика.
- Горизонтальная прокрутка на compact, rail/вертикальная группа на wide, overflow для узких экранов.
- Expressive-переход редактора; сохранение выбранного раздела при возврате.
- Верхний уровень при новом запуске всё равно Overview.

**Статус: частично.** Селектор разделов Tuner переведён с `FilterChip` на `ToggleButton` с `Role.RadioButton`, компактный горизонтальный ряд и широкий вертикальный список сохранены; MBDRC-полосы также используют компактные `ToggleButton`. Остаются `ButtonGroup`-контейнер и expressive-переход редактора.

### 20. Expressive Top App Bar и сворачиваемые заголовки

- `MediumTopAppBar`/`LargeTopAppBar` для Dashboard и Tuner.
- `enterAlwaysScrollBehavior` или `exitUntilCollapsedScrollBehavior`.
- Крупный заголовок, плавное сворачивание, контекстные действия, заголовки разделов Tuner.
- Интеграция с `LazyColumn`, adaptive layout, edge-to-edge и predictive back.

**Статус: не начато.** В `MainActivity` используется один статичный `TopAppBar`; Medium/Large-вариантов и scroll behavior нет.

## Сквозные ограничения

- Не снижать частоту кадров и не добавлять battery-based FPS throttling.
- Предпочитать последние доступные alpha API Material 3 Expressive.
- Локализация: кратко, без пояснений в скобках; GEQ/PEQ/DAX/Q не переводить.
- Сохранять состояние при пересоздании Activity и переключении разделов, но при каждом новом запуске открывать Overview.
- Разные loading-индикаторы сохранены намеренно; унифицировать нужно поведение, отступы, motion, семантику и локализацию, а не внешний вид.
- Сохранять физику магнитного слайдера и EQ-графиков.

## Связь с changelog

- Разделы 15–16: токены, shared surfaces, адаптивная навигация/layout и UI-состояние.
- Разделы 17–23: Predictive Back, sheets, настройки, полировка, M3 glide и scale-fade.
- Раздел 24+ (если появится): следующие пункты этого плана.

## Карта файлов проекта

Актуально на 2026-12-11. Исключены генерируемые и локальные каталоги: `.git/`, `.gradle/`, `.kotlin/`, `build/`, `.idea/`, `node_modules/`, `reverse_dumps/`.

```text
DaxTune/
├── app/
│   ├── src/
│   │   └── main/
│   │       ├── kotlin/
│   │       │   └── com/
│   │       │       └── daxtune/
│   │       │           ├── state/
│   │       │           │   └── DaxTuneController.kt
│   │       │           ├── ui/
│   │       │           │   ├── charts/
│   │       │           │   │   ├── ComplexEqEditorCanvas.kt
│   │       │           │   │   └── DspCurveCanvas.kt
│   │       │           │   ├── components/
│   │       │           │   │   ├── DaxAdaptiveTileGrid.kt
│   │       │           │   │   ├── DaxHaptics.kt
│   │       │           │   │   ├── DaxIcons.kt
│   │       │           │   │   ├── DaxPredictiveModalSheet.kt
│   │       │           │   │   ├── DaxSheetDismiss.kt
│   │       │           │   │   ├── DaxSurfaces.kt
│   │       │           │   │   ├── DolbyProfileTiles.kt
│   │       │           │   │   ├── ExpressiveButtons.kt
│   │       │           │   │   ├── ExpressiveLoadingIndicator.kt
│   │       │           │   │   └── ExpressiveSlider.kt
│   │       │           │   ├── screens/
│   │       │           │   │   ├── ComplexEqSection.kt
│   │       │           │   │   ├── DashboardScreen.kt
│   │       │           │   │   ├── DolbyPropsSection.kt
│   │       │           │   │   ├── PresetsScreen.kt
│   │       │           │   │   ├── SettingsScreen.kt
│   │       │           │   │   └── TunerScreen.kt
│   │       │           │   └── theme/
│   │       │           │       ├── DaxDimens.kt
│   │       │           │       ├── DaxShapes.kt
│   │       │           │       ├── DaxTypography.kt
│   │       │           │       └── Theme.kt
│   │       │           ├── DaxTuneApp.kt
│   │       │           └── MainActivity.kt
│   │       ├── res/
│   │       │   ├── drawable/
│   │       │   │   ├── ic_launcher_background.xml
│   │       │   │   ├── ic_launcher_foreground.xml
│   │       │   │   └── ic_launcher_monochrome.xml
│   │       │   ├── mipmap-anydpi/
│   │       │   │   ├── ic_launcher.xml
│   │       │   │   └── ic_launcher_round.xml
│   │       │   ├── mipmap-anydpi-v26/
│   │       │   │   ├── ic_launcher.xml
│   │       │   │   └── ic_launcher_round.xml
│   │       │   ├── values/
│   │       │   │   ├── strings.xml
│   │       │   │   └── styles.xml
│   │       │   ├── values-ru/
│   │       │   │   └── strings.xml
│   │       │   └── values-v29/
│   │       │       └── styles.xml
│   │       └── AndroidManifest.xml
│   ├── build.gradle.kts
│   └── proguard-rules.pro
├── core/
│   ├── dax-model/
│   │   ├── src/
│   │   │   ├── main/
│   │   │   │   └── kotlin/
│   │   │   │       └── com/
│   │   │   │           └── daxtune/
│   │   │   │               └── core/
│   │   │   │                   └── model/
│   │   │   │                       ├── ComplexEqEngine.kt
│   │   │   │                       ├── DapEffectPacketEncoder.kt
│   │   │   │                       ├── DaxCore.kt
│   │   │   │                       ├── DaxDomainModel.kt
│   │   │   │                       ├── LosslessDax3XmlAdapter.kt
│   │   │   │                       ├── ParameterRegistry.kt
│   │   │   │                       └── SemanticPatch.kt
│   │   │   └── test/
│   │   │       └── kotlin/
│   │   │           └── com/
│   │   │               └── daxtune/
│   │   │                   └── core/
│   │   │                       └── model/
│   │   │                           ├── ComplexEqEngineTest.kt
│   │   │                           ├── Dax3XmlAdapterTest.kt
│   │   │                           └── DaxScaleTest.kt
│   │   └── build.gradle.kts
│   └── root-engine/
│       ├── src/
│       │   └── main/
│       │       ├── kotlin/
│       │       │   └── com/
│       │       │       └── daxtune/
│       │       │           └── core/
│       │       │               └── root/
│       │       │                   ├── DapAudioEffectTransport.kt
│       │       │                   ├── DaxRootClient.kt
│       │       │                   ├── DaxRootService.kt
│       │       │                   ├── DolbyElfPropScanner.kt
│       │       │                   ├── DolbyEnvironmentModels.kt
│       │       │                   ├── DolbyRootOperations.kt
│       │       │                   └── SystemDolbyProfileBridge.kt
│       │       └── AndroidManifest.xml
│       ├── build.gradle.kts
│       └── consumer-rules.pro
├── docs/
│   ├── ARCHITECTURE_PLAN.md
│   ├── DOLBY_REVERSE_SPEC.md
│   └── MODERNIZATION_PLAN.md
├── gradle/
│   └── wrapper/
│       ├── gradle-wrapper.jar
│       └── gradle-wrapper.properties
├── scripts/
│   ├── build-release-fast.sh
│   └── build-release.sh
├── .gitignore
├── build.gradle.kts
├── gradle.properties
├── gradlew
├── gradlew.bat
├── local.properties
└── settings.gradle.kts
```
