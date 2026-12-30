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
