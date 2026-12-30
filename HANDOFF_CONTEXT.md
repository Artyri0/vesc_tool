# HANDOFF CONTEXT — OpenMi Ride (Native Android Kotlin APK)

Документ для быстрого старта следующего агента: всё, что где лежит, как устроено, как собирается и что уже проверено.

---

## 1. Репозиторий, ветка и текущий релиз
- **Локальный проект:** `/home/artyr/.gemini/antigravity/scratch/openmi-android`
- **GitHub репозиторий:** `https://github.com/Artyri0/vesc_tool.git`
- **Ветка:** `kotlin-openmi-ride` (независимая корневая ветка с Android-проектом; C++/Qt-версия VESC Tool живёт в ветке `release_3_01` в `/home/artyr/.gemini/antigravity/scratch/vesc_tool`)
- **CI Workflow:** [.github/workflows/build_kotlin_apk.yml](.github/workflows/build_kotlin_apk.yml) — автоматически прогоняет `gradle testDebugUnitTest assembleRelease` и публикует APK в GitHub Release `v1.0.0-openmi-kotlin`
- **Последний успешный релиз:**
  - Тег: `v1.0.0-openmi-kotlin`
  - Артефакт: `OpenMi_Ride_1.0.0.apk` (`25,342,321` байт, `arm64-v8a`)
  - Прямая ссылка: `https://github.com/Artyri0/vesc_tool/releases/download/v1.0.0-openmi-kotlin/OpenMi_Ride_1.0.0.apk`

---

## 2. Целевое железо и тестовое окружение
- **Самокат:** Xiaomi M365 Pro (`DDHBC02NEB`), покрышки 9.5×2.5" (`wheelDiameterM = 0.241f`, `motorPoles = 30`), стоковая 10S4P АКБ (`12.8 Ah`).
- **Контроллер:** STM32F103 (`SmartESC_STM32_v2`) + экран nRF51822 (`nrf51_vesc_dash`), BLE-имя **`Xiaomi-VESC`**, MAC `FE:72:17:E3:FB:16`.
- **Тестовый смартфон (ADB):** Google Pixel 7 (`34221FDH2001PP`).
- **Исходники прошивок и эталонные конфиги (на диске рядом):**
  - Прошивки STM32/nRF51 и бэкапы: `/home/artyr/.gemini/antigravity/scratch/xiaomi-winter-tcs`
  - Документация VESC BLE NUS и `.xpkg` OTA: `/home/artyr/.gemini/antigravity/scratch/xiaomi-winter-tcs/VESC_PROTOCOL_AND_OTA_DOCS.md`
  - Оригинальный C-сериализатор конфигов: `/home/artyr/.gemini/antigravity/scratch/xiaomi-winter-tcs/SmartESC_STM32_v2/common_files/src/confgenerator.c`
  - Эталонный дамп с самоката: `/home/artyr/.gemini/antigravity/scratch/xiaomi-winter-tcs/backups/2026-12-28_19-34-10/mcconf.bin` (скопирован также в `app/src/test/resources/mcconf.bin`).

---

## 3. Стек и важные нюансы сборки (`build.gradle.kts`)
- **Gradle:** `8.11.1`, **AGP:** `8.7.3`, **Kotlin:** `2.1.0` (Compose compiler plugin), **JDK 17**.
- **SDK:** `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`, `abiFilters += "arm64-v8a"`.
- **Compose BOM:** `2025.05.00`.
- **Material 3 Expressive:** `androidx.compose.material3:material3:1.4.0-alpha18` + `androidx.graphics:graphics-shapes:1.0.1`.
  - *Важно:* в `1.4.0` stable и `1.5.0` Google либо сделал `MaterialExpressiveTheme`/`MotionScheme` `internal`, либо потребовал `compileSdk 37` / AGP `9.1`. Версия **`1.4.0-alpha18`** даёт публичные `MaterialExpressiveTheme`, `MotionScheme.expressive()`, `MaterialShapes`, `LoadingIndicator`, `LinearWavyProgressIndicator`, `HorizontalFloatingToolbar` на `compileSdk 35`.
  - *Важно по Lint:* в [app/build.gradle.kts](app/build.gradle.kts) отключён `NullSafeMutableLiveData` (`checkReleaseBuilds = false`, `abortOnError = false`) из-за известного краша `KaCallableMemberCall` между AGP `8.7.3` и `lifecycle:2.9.0`.
- **Карта и геолокация:** `org.maplibre.gl:android-sdk:11.8.0` + `com.google.android.gms:play-services-location:21.3.0`.
- **Хранение настроек:** `androidx.datastore:datastore-preferences:1.1.2`.
- **Установленные скилы агента (не коммитятся в git, в `.gitignore`):** `.agent/skills/{android-skills,compose-kotlin-skills,m3-expressive-skill}`.

---

## 4. Карта файлов проекта (что где находится)

### Корень и конфигурация
- [settings.gradle.kts](settings.gradle.kts), [build.gradle.kts](build.gradle.kts), [gradle.properties](gradle.properties)
- [app/build.gradle.kts](app/build.gradle.kts) — зависимости, `arm64-v8a`, lint-фиксы.
- [app/src/main/AndroidManifest.xml](app/src/main/AndroidManifest.xml) — BLE (`BLUETOOTH_SCAN`/`CONNECT`), `ACCESS_FINE_LOCATION` + `ACCESS_BACKGROUND_LOCATION`, `FOREGROUND_SERVICE_LOCATION`, `POST_NOTIFICATIONS`, `android:enableOnBackInvokedCallback="true"`.
- [app/proguard-rules.pro](app/proguard-rules.pro) — `-keep class com.openmi.ride.vesc.** { *; }`.

### Слой VESC BLE и бинарные кодеки (`com.openmi.ride.vesc` & `.ble`)
- [app/src/main/java/com/openmi/ride/vesc/VescProtocol.kt](app/src/main/java/com/openmi/ride/vesc/VescProtocol.kt)
  - Команды (`VescCommands`): `COMM_FW_VERSION (0)`, `COMM_GET_VALUES (4)`, `COMM_SET_MCCONF (13)`, `COMM_GET_MCCONF (14)`, `COMM_SET_APPCONF (16)`, `COMM_GET_APPCONF (17)`, `COMM_TERMINAL_CMD (20)`, `COMM_PRINT (21)`, `COMM_GET_VALUES_SETUP (50)`, `COMM_BMS_GET_VALUES (96)`, `CAMILO_TO_DASH (201)`.
  - Фрейминг `0x02`/`0x03` + `CRC16-CCITT` (`poly = 0x1021`), потоковый парсер `VescStreamParser`, парсеры `parseValues`, `parseBmsValues`, `parseDashState`.
- [app/src/main/java/com/openmi/ride/vesc/McConfCodec.kt](app/src/main/java/com/openmi/ride/vesc/McConfCodec.kt)
  - Patch-preserving кодек `mc_configuration` (**484 байта**, `MCCONF_SIGNATURE = 0x968A9B08`). Сохраняет все нетронутые байты живого дампа при записи обратно в `COMM_SET_MCCONF`.
  - Покрыт полями: `l_current_max/min`, `l_in_current_max/min`, `l_battery_cut_start/end`, `l_temp_fet_start/end`, `l_max_duty`, `l_duty_start`, `foc_fw_current_max`, `foc_fw_duty_start`, `foc_fw_ramp_time`, `foc_hall_table[0..7]`, `si_motor_poles`, `si_wheel_diameter`, `si_battery_cells`, `si_battery_ah`.
- [app/src/main/java/com/openmi/ride/vesc/AppConfCodec.kt](app/src/main/java/com/openmi/ride/vesc/AppConfCodec.kt)
  - Patch-preserving кодек `app_configuration` (**476 байт**, `APPCONF_SIGNATURE = 3733512279L`): `controller_id`, `timeout_msec`, `timeout_brake_current`, `app_to_use`, `app_adc_conf.*` (`ctrl_type`, `hyst`, `voltage_start/end/center`, `voltage2_start/end`, `use_filter`, `safe_start`, `throttle_exp`, `throttle_exp_brake`, `ramp_time_pos/neg`).
- [app/src/test/java/com/openmi/ride/vesc/McConfCodecTest.kt](app/src/test/java/com/openmi/ride/vesc/McConfCodecTest.kt) + [app/src/test/resources/mcconf.bin](app/src/test/resources/mcconf.bin)
  - JUnit-тест байт-в-байт round-trip по реальному дампу с самоката + тест CRC/фрейминга.
- [app/src/main/java/com/openmi/ride/ble/VescBleClient.kt](app/src/main/java/com/openmi/ride/ble/VescBleClient.kt)
  - BLE-сканер (сортирует `Xiaomi`/`VESC` вверх), GATT Nordic UART Service (`6e400001-...`, RX `...0002`, TX `...0003`), чанкование по 20 байт с паузой 10 мс, авто-опрос `COMM_GET_VALUES` (180 мс), `COMM_BMS_GET_VALUES` (~1 с), `CAMILO_TO_DASH`, парсер терминального ответа `mode` (`ECO/D/S`, `Kick`, `Cruise`), запись настроек OpenMi с задержкой `360 мс` между командами (чтобы STM32 успевал стирать/писать Flash).

### Карта 3D и GPS-трекинг (`com.openmi.ride.location` & `Map3DScreen`)
- [app/src/main/java/com/openmi/ride/location/RideTracker.kt](app/src/main/java/com/openmi/ride/location/RideTracker.kt)
  - `FusedLocationProviderClient` (`PRIORITY_HIGH_ACCURACY`, 500–1000 мс).
  - Фильтры как в `TripRecordingManager`: отсечка `acc > 45 м`, шаг `3…100 м`, анти-паутина при `ESC < 1.0 км/ч` и `GPS < 1.5 км/ч`, watchdog обнуления скорости GPS через 4 с простоя, расчёт скользящего `Wh/km` (окно 40 м), экспорт и импорт CSV.
- [app/src/main/java/com/openmi/ride/ui/screens/Map3DScreen.kt](app/src/main/java/com/openmi/ride/ui/screens/Map3DScreen.kt)
  - Нативный MapLibre 3D (`asset://styles/dark_3d.json` + `https://tiles.openfreemap.org/styles/liberty`), наклон `3D 45° / 2D 0°`, вращение двумя пальцами, сброс на Север (`N`), тепловой след (GeoJSON `LineLayer` по `Speed`, `Power`, `Current`, `MOSFET`, `Wh/km`), живой маркер GPS, сравнение `GPS km/h` vs `ESC km/h`, кнопки `Record` и `Open CSV`.
- [app/src/main/assets/styles/dark_3d.json](app/src/main/assets/styles/dark_3d.json) — тёмный векторный 3D-стиль (OpenFreeMap).

### Тема M3 Expressive, DataStore и State (`com.openmi.ride`)
- [app/src/main/java/com/openmi/ride/data/UserPrefsRepository.kt](app/src/main/java/com/openmi/ride/data/UserPrefsRepository.kt) — DataStore Preferences: `ThemeMode` (`SYSTEM/LIGHT/DARK`), `dynamicColor` (Monet on/off), `AccentPreset`, `preferredMac/Name`, пользовательские `RideProfile`.
- [app/src/main/java/com/openmi/ride/ui/theme/OpenMiTheme.kt](app/src/main/java/com/openmi/ride/ui/theme/OpenMiTheme.kt) — `MaterialExpressiveTheme`, `MotionScheme.expressive()`, `dynamicDarkColorScheme`/`dynamicLightColorScheme` + 5 fallback-палитр (`Cobalt`, `Emerald`, `Amber`, `Crimson`, `Violet`), плавная анимация смены цветов через `defaultEffectsSpec()`, `Modifier.tactilePressScale` (`graphicsLayer` без рекомпозиций), `rememberMorphingShape`.
- [app/src/main/java/com/openmi/ride/MainViewModel.kt](app/src/main/java/com/openmi/ride/MainViewModel.kt) — единый UDF `AndroidViewModel`, связывающий `VescBleClient`, `RideTracker` и `UserPrefsRepository`.
- [app/src/main/java/com/openmi/ride/MainActivity.kt](app/src/main/java/com/openmi/ride/MainActivity.kt) — Edge-to-Edge, `AnimatedContent` переходы экранов на `motionScheme`, нижний `HorizontalFloatingToolbar` с морфингом вкладок (`Ride`, `Map 3D`, `BMS`, `Config`).
- [app/src/main/java/com/openmi/ride/OpenMiApp.kt](app/src/main/java/com/openmi/ride/OpenMiApp.kt) — инициализация `MapLibre.getInstance(this)`.

### Экраны UI (`com.openmi.ride.ui.screens`)
- [DashboardScreen.kt](app/src/main/java/com/openmi/ride/ui/screens/DashboardScreen.kt) — BLE-подключение (`MaterialShapes.Cookie9Sided` + `LoadingIndicator`), кокпит скорости/мощности (`MaterialShapes.SoftBurst` + `Canvas` дуга + `LinearWavyProgressIndicator` батареи), переключатель режимов `Eco/Drive/Sport`, RT-карточки, быстрые тулзы (`Backup Cfg`, `RT Log`, `Sync Cfg`), BLE BottomSheet со звёздочкой `Preferred`.
- [BmsScreen.kt](app/src/main/java/com/openmi/ride/ui/screens/BmsScreen.kt) — сводка АКБ + `LinearWavyProgressIndicator` + 10 банок `3.0–4.2 V` с подсветкой самой слабой ячейки.
- [ConfigScreen.kt](app/src/main/java/com/openmi/ride/ui/screens/ConfigScreen.kt) — 5 вкладок с морфингом:
  1. `OpenMi`: лимиты скорости/тока (А) для `ECO/D/S`, `Kickstart`, `Cruise Control` (`Off/Time/Double-Tap`, `Delay`, `Beep`).
  2. `Motor Cfg`: чтение/запись 484B `McConf` (токи мотора/АКБ/тормоза, Duty, FW, отсечки АКБ/FET, просмотр Холлов/полюсов/диаметра).
  3. `App Cfg`: чтение/запись 476B `AppConf` (таймаут, пороги напряжения газа/тормоза ADC, expo, ramp, фильтр).
  4. `Profiles`: пресеты (`Eco Range`, `City Balanced`, `Sport Max`) + сохранение/удаление своих в DataStore.
  5. `FW & Style`: переключатель темы (`System/Light/Dark`), тумблер Monet Dynamic Color, выбор палитры, проверка `.xpkg` (`XESC`/`XDAS`) и живой `VESC Terminal`.

---

## 5. Что осталось доделать / идеи для следующего этапа
1. **Полная BLE OTA прошивка `.xpkg` (сейчас только проверка заголовка `XESC`/`XDAS`):** реализовать побайтную отправку в бутлоадер по протоколу из `VESC_PROTOCOL_AND_OTA_DOCS.md` (`OTA_BEGIN` -> чанки -> `OTA_END` -> проверка CRC32).
2. **Восстановление конфигов из бэкапа (`Restore Configs`) и детектор Холлов/FOC** (отправка терминальной/бинарной команды детекта и сохранение `foc_hall_table[0..7]` через `McConfCodec`).
3. **Вкладка `Ride` / `Map 3D`:** добавить полноценную историю поездок (Room DB) прямо внутри приложения и просмотр графиков поездок (скорость/ток/мощность/температура).
4. **UI-полировка на реальном Pixel 7 (`adb`):** установить собранный `OpenMi_Ride_1.0.0.apk` через `adb install -r`, снять скриншоты всех 4 вкладок и проверить отступы/поведение `HorizontalFloatingToolbar` и `MapLibre` на живом устройстве.
