# OpenMi Ride — Нативное Kotlin + Compose + MapLibre 3D приложение для VESC / Xiaomi M365 Pro

## Цель
Создать лёгкое, быстрое нативное Android-приложение на **Kotlin + Jetpack Compose + Material 3 Expressive** (динамическая смена цветов, пружинная физика анимаций, чистый `unslop`-крафт) для самоката Xiaomi M365 Pro на прошивке `SmartESC_STM32_v2` + `nrf51_vesc_dash`, с полным VESC BLE NUS протоколом, 100% байт-в-байт сериализатором `mcconf`/`appconf`, 3D-картой **MapLibre (`dark_3d.json`)** + `FusedLocationProvider`, историей поездок и BLE OTA `.xpkg`.

## План работ
- [x] Изучены 3 скилла из GitHub (`gdlbo/material-skill`, `android/skills`, `asimawdah/material-expressive-skill`) + `unslop`, зафиксирована дизайн-система Material 3 Expressive
- [x] Извлечены `dark_3d.json`, `VESC_PROTOCOL_AND_OTA_DOCS.md`, `confgenerator.c` и `backups/2026-12-28_19-34-10/mcconf.bin`
- [x] Создан проект `/home/artyr/.gemini/antigravity/scratch/openmi-android` и запушен в ветку `kotlin-openmi-ride` (`Artyri0/vesc_tool`, коммит `ac68404`):
  - [x] Gradle 8.11.1, AGP 8.7.3, Kotlin 2.1.0, Compose BOM + Material 3 Expressive (`1.4.0-alpha08`), MapLibre Android SDK 11.8.0, Play Services Location 21.3.0
  - [x] VESC BLE NUS Core (`VescProtocol.kt`, `VescBleClient.kt`) + точный 484-байтный `McConfCodec.kt` с JUnit-тестом `McConfCodecTest.kt` по реальному `mcconf.bin`
  - [x] UI в стиле Material 3 Expressive + `unslop` (`OpenMiTheme.kt`, `DashboardScreen.kt`, `Map3DScreen.kt`, `BmsScreen.kt`, `ConfigScreen.kt`)
- [x] Прогнаны юнит-тесты (`testDebugUnitTest`), собран `OpenMi_Ride_1.0.0.apk` (`run 52779250391`, 3m52s) и опубликован GitHub Release `v1.0.0-openmi-kotlin`


## Полная переработка OpenMi Ride: Material 3 Expressive (1.5.0) + Полный функционал VESC Tool + проверка на Pixel 7 по ADB (2026-12-30)
- [ ] ШАГ 0: Установить в `.agent/skills/` и изучить `android/skills`, `haidrrrry/compose-kotlin-agent-skills`, `abhixv/google-m3-expressive-design-skill`
- [ ] Подключить `androidx.compose.material3:material3:1.4.0-alpha14` / `1.5.0` + `androidx.datastore:datastore-preferences` + `MaterialExpressiveTheme` + `MotionScheme.expressive()` + сохранение темы (System/Light/Dark) и Monet Dynamic Color в DataStore
- [ ] Реализовать настоящие M3 Expressive фигуры (`MaterialShapes`, морфинг скруглений при нажатии/выборе, `LoadingIndicator`, `LinearWavyProgressIndicator`, `HorizontalFloatingToolbar` / плавающая навигация, `SharedTransitionLayout`, `AnimatedContent`, `graphicsLayer` scale-down без рекомпозиций, Predictive Back)
- [ ] Перенести полный функционал VESC Tool (все 10 экранов со скриншотов):
  - [ ] **Start / Connect** (BLE скан + Preferred + Setup Motors / FOC Hall Detect, ADC Map, Controls, Invert Direction, Backup/Restore Configs, RT Data Logging)
  - [ ] **RT Data** (многошкальный кокпит `Speed`, `Current`, `Power`, `Duty`, `Battery % & KM Range`, `Temp ESC/Motor`, `Wh/km`, `Odometer/Trip/Up-Time` + GPS скорость)
  - [ ] **Profiles** (сохранение/применение/удаление пресетов)
  - [ ] **BMS** (10 банок с сеткой `3.0–4.2 V` + полная таблица телеметрии)
  - [ ] **OpenMi** (`ECO/DRIVE/SPORT` в Амперах + `Kickstart` + `Cruise`)
  - [ ] **Map 3D** (MapLibre 3D `dark_3d.json` + OpenFreeMap Liberty + `FusedLocationProvider` + CSV)
  - [ ] **Motor Cfg** (все категории `McConf`: General, Limits, Voltage, Temp, Duty, FOC, Hall Table `[0..7]`, FW, Poles/Wheel/Ah + Read/Write/Default)
  - [ ] **App Cfg** (полный `AppConfCodec` из `confgenerator.c`: APP to Use, VESC ID, Timeout, ADC curve/voltage/ramp/hyst + Read/Write)
  - [ ] **Firmware / OTA** (прошивка `.xpkg` `XESC`/`XDAS` + FW/HW/UUID) + **Terminal**
- [x] Собрать APK через GitHub Actions (`run 527848...`, 3m06s, `OpenMi_Ride_1.0.0.apk` 25.3 МБ в релизе `v1.0.0-openmi-kotlin`) и подготовить `HANDOFF_CONTEXT.md` для следующего агента
- [ ] Проверить на живом `Pixel 7` (`34221FDH2001PP`) по ADB + допилить полную OTA-заливку `.xpkg`, Room-историю поездок и мастер детекта Холлов


## Профессиональная переработка UI (VESC RT Gauges + BMS Grid + Полные Motor/App Cfg) + фикс краша Map3D на Pixel 7 (2026-12-31)
- [ ] Снять точный стектрейс краша `Map3DScreen` с Pixel 7 по `adb logcat` и починить на 100%
- [ ] Переделать **RT Data** экран: настоящая многошкальная приборка VESC Tool в стиле Android / Material 3 Expressive (`Current A`, `Power W`, `Duty %` сверху; большой `SPEED` + `BATTERY % / KM RANGE` в центре; `TEMP ESC`, `CONSUMP. Wh/km + AVG`, `TEMP MOTOR` снизу; `ODOMETER / TRIP / UP-TIME` + GPS скорость) с живыми стрелками и делениями на `Canvas`
- [ ] Переделать **BMS** экран в стиле Android M3 Expressive по образцу VESC Tool: вертикальная сетка `3.0 / 3.2 / 3.4 / 3.6 / 3.8 / 4.0 / 4.2 V`, 10 банок `C1..C10` с точными `3.463 V` справа, и полная таблица внизу (`V Tot`, `V Charge`, `I In`, `Ah Cnt`, `Wh Cnt`, `Power`, `Temp1`, `Temp2`, `Temp Max`, `SoC`, `SoH`, `Spread mV`)
- [ ] Переделать **Motor Cfg** и **App Cfg** без халтуры: выбор категорий (Dropdown, как в VESC Tool), точные поля ввода `-/+` + ввод числа с клавиатуры + кнопки `Current / Default / Help`, enum-выпадашки (`Motor Type`, `Sensor Mode`, `APP to Use`, `ADC Ctrl Type`), полная таблица Холлов `[0..7]` с редактированием
- [ ] Собрать APK, установить на Pixel 7 через `adb install -r`, открыть КАЖДУЮ вкладку (включая Map 3D!) и проверить живыми скриншотами через `adb screencap` + отсутствие крашей в `logcat`

## Починка выгрузки текущих конфигов (MCCONF / APPCONF / OpenMi) на эталонном UI (`172db58`, 2026-12-31)
- [x] Проверить ветку `kotlin-openmi-ride` (`172db58`) и найти причину отсутствия выгрузки конфигов: 180 мс polling в `VescBleClient.kt` не ставится на паузу при чтении 485B `MCCONF` / 477B `APPCONF` и не ждёт `onDescriptorWrite`, из-за чего nRF51822 теряет пакеты и конфиги остаются в `Preview`
- [x] Сделать в `VescBleClient.kt` ожидание `onDescriptorWrite`, паузу polling на время чтения конфигов, строго последовательный `syncAllConfigs()` с ожиданием ответа (`CompletableDeferred`) и авто-ретраем, и `reply.find(text)` в `OpenMiModes.kt`
- [x] Подключить `ble.syncAllConfigs()` в `StartScreen.kt` (кнопка `Sync Cfg`) и авто-дочитывание при открытии `Motor Cfg` / `App Cfg` / `OpenMi` в `ConfigScreen.kt`
- [x] Прогнать юнит-тесты + сборку APK в GitHub Actions (`52948323607` + `52948323502` green), установить на Pixel 7 по ADB и проверить отсутствие крашей


## Логи в `Documents/OpenMi/logs/{telemetry,gps}` + визуальные карточки маршрутов с мини-картой (2027-01-01)
- [x] Выгружены и разобраны новые логи за 01.01.2027 (`ride_2027-01-01_17-27-07_779`, 3.76 км, 36.5 → 33.4 В, 22.6 Вт·ч/км)
- [x] В `RideLog.kt` и `RideTracker.kt` добавлена публикация готовых логов в `Documents/OpenMi/logs/telemetry/` и `Documents/OpenMi/logs/gps/` через `MediaStore` (без запроса разрешений на Android 10+) + автоподхват `discoverRides()`
- [x] В `RideOptions.kt` заменены текстовые строки на карточки поездок с мини-картой трека (`Canvas` превью + старт/финиш), датой/временем, дистанцией и мгновенным открытием на `Map 3D` по тапу
- [x] Собрать APK в GitHub Actions (`build_kotlin_apk.yml`, run `53163695292` green) и установить на Pixel 7 по ADB (`VESC_Tool_MI_2.0.1.apk`, перенесены логи 31.12 и 01.01 в `Documents/OpenMi/logs/`)
- [x] Починено автоподключение (`RideService.kt`: прямой LE-коннект вместо залипающего `autoConnect=true` на unbonded nRF51822 + автостарт `RideService` при запуске приложения)
- [x] Очищен главный экран (`StartScreen.kt`): убрано автосканирование при открытии и убраны лишние карточки быстрого доступа к вкладкам — оставлено только Bluetooth-подключение, избранный самокат, автоподключение и шестерёнка темы
- [x] Перенести **Журнал поездок** с `StartScreen.kt` прямо на вкладку карты (`Map3DScreen.kt`, вместо кнопки `Open CSV`), собрать APK (`53165434872`) и установить на Pixel 7
- [x] Офлайн-карта всей Украины (`ukraine.mbtiles` 1.4 ГБ + локальные шрифты/спрайты `OpenFreeMap` + `liberty.json`) и скрытие/показ всех плашек на карте по тапу (`Map3DScreen.kt`, сборка `53315100911`) + установка на Pixel 7 и Redmi 9C NFC (`L7TK6LX8U475FYTK`)
