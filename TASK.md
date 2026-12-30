# OpenMi Ride — Нативное Kotlin + Compose + MapLibre 3D приложение для VESC / Xiaomi M365 Pro

## Цель
Создать лёгкое, быстрое нативное Android-приложение на **Kotlin + Jetpack Compose + Material 3 Expressive** (динамическая смена цветов, пружинная физика анимаций, чистый `unslop`-крафт) для самоката Xiaomi M365 Pro на прошивке `SmartESC_STM32_v2` + `nrf51_vesc_dash`, с полным VESC BLE NUS протоколом, 100% байт-в-байт сериализатором `mcconf`/`appconf`, 3D-картой **MapLibre (`dark_3d.json`)** + `FusedLocationProvider`, историей поездок и BLE OTA `.xpkg`.

## План работ
- [ ] Изучить 3 скилла из GitHub (`gdlbo/material-skill`, `android/skills`, `asimawdah/material-expressive-skill`) и зафиксировать дизайн-систему Material 3 Expressive + `unslop`
- [ ] Извлечь базу `XiaomiScooterBase` (структура Gradle, MapLibre `dark_3d.json`, `TripRecordingManager.kt`, Room DB) и изучить `VESC_PROTOCOL_AND_OTA_DOCS.md` + `confgenerator.c`
- [ ] Спроектировать и создать проект `/home/artyr/.gemini/antigravity/scratch/openmi-android`:
  - [ ] Gradle (AGP 8.7+, Kotlin 2.0+, Compose BOM + `material3:1.4.0-alpha*` / M3 Expressive motion & shapes, MapLibre Android SDK 11, Play Services Location, Room, Hilt/clean DI)
  - [ ] **VESC BLE NUS Core**: фрейминг `0x02`/`0x03` + CRC16-CCITT, `COMM_FW_VERSION`, `COMM_GET_VALUES`, `COMM_GET_VALUES_SETUP`, `COMM_BMS_GET_VALUES` (10 банок), `COMM_TERMINAL_CMD` (`mode`/`kick`/`cruise`), `COMM_GET/SET_MCCONF`, `COMM_GET/SET_APPCONF`
  - [ ] **Авто-сгенерированный байт-в-байт сериализатор `McConf` / `AppConf`** из `confgenerator.c` + юнит-тест по реальному `backups/2026-12-28_19-34-10/mcconf.bin`
  - [ ] **BLE OTA `.xpkg` прошивальщик** (`XESC` / `XDAS` с проверкой CRC32 и прогрессом)
  - [ ] **UI в стиле Material 3 Expressive + `unslop`**: динамическая тема (Material You / выбор сид-цвета / Dark & Light), пружинные анимации `spatial`/`effects`, экраны:
    - [ ] **Dashboard** (живая скорость GPS + ESC, мощность, ток, `Tmos`/`Tmot`, заряд, быстрый переключатель `ECO / DRIVE / SPORT`)
    - [ ] **Map 3D** (MapLibre 3D с `dark_3d.json` + OpenFreeMap Liberty, `FusedLocationProvider` 1 Гц, авто-запись и ручная запись, тепловой след `Speed/Power/Wh/km/Tmos`, история поездок + экспорт/импорт CSV)
    - [ ] **BMS** (10 банок с разбросом мВ, 2 датчика температуры, ток, SoC)
    - [ ] **OpenMi & VESC Config** (режимы в Амперах, круиз, кикстарт, токи мотора/АКБ, FW, отсечки, Холлы + детект, терминал, OTA `.xpkg`)
- [ ] Настроить GitHub Actions (`build_apk.yml`) + GitHub репозиторий `Artyri0/openmi-android`, прогнать юнит-тесты и собрать релизный APK
