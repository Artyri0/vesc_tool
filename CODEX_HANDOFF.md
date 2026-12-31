# Codex handoff — VESC Tool MI
Local checkout: /home/artyr/.gemini/antigravity/scratch/openmi-android
Branch: kotlin-openmi-ride. Read HANDOFF_CONTEXT.md, TASK.md and .agent/skills/ first. Inspect git status/diff before editing; preserve local changes.
## Current status (2026-12-31)
VESC Tool MI 2.0.0 replaces the four-tab baseline. Start shows BLE devices with a preferred-device star, optional automatic reconnect, tools, appearance and Ride logs. The five icon buttons move to the left edge in landscape. RT Data uses the signed VESC geometry and shares the app surface color. In landscape BMS and OpenMi use two columns. Firmware shows the package header and terminal only. An XESC or XDAS header by itself does not establish firmware compatibility.

The foreground service shares one BLE session with the activity. Automatic reconnect waits for the preferred device. Recording starts separately from Ride logs or the Android Quick Settings tile. The tile uses a transient activity to initiate location access. Ride folders hold route.csv and telemetry.csv and can be exported together. The battery optimization request is optional. Never grant permissions on the user's behalf.

The SmartESC setup request is 47, as defined in VescDatatypes.h. The full reply has 70 bytes. Keep the original motor and app codecs. OpenMi expects the complete terminal.c response with A units. Only changed groups are written, then settings are queried again. Profile mode changes wait for the motor configuration acknowledgment. Check the readback before assuming a profile applied fully.

Local verification covered 22 JVM tests, Android 15 emulator views in both orientations, MapLibre rendering, and the recording tile with the screen off and injected GPS fixes. The connected Pixel 7 has a different signing key for the original package. Keep its data intact. Local side-by-side tests use a release applicationIdSuffix of .verify through an untracked Gradle init script. Live BLE, reconnect after scooter power cycling, and real controller log samples still require hardware testing. Do not write controller settings as part of a smoke test.

## Next checks
Test with the preferred scooter using read-only telemetry, including a power cycle during a short log. Confirm GPS and ESC timestamps in the exported ZIP. The existing release workflow produces a test APK with a runner debug signature. A stable release key is needed for reliable in-place updates across CI runs.

## Design and source references
- [VESC RT layout](https://github.com/vedderb/vesc_tool/blob/release_7_00/mobile/RtDataSetup.qml) and [CustomGauge](https://github.com/vedderb/vesc_tool/blob/release_7_00/mobile/CustomGauge.qml) for UI geometry only. Logo, launcher art and typeface come from this repository's release_3_01 tree.
- [Motor help](https://github.com/vedderb/vesc_tool/blob/release_7_00/res/config/7.00/parameters_mcconf.xml) and [App help](https://github.com/vedderb/vesc_tool/blob/release_7_00/res/config/7.00/parameters_appconf.xml) for matching fields.
- Android guidance on [Quick Settings](https://developer.android.com/develop/ui/views/quicksettings-tiles), [BLE in the background](https://developer.android.com/develop/connectivity/bluetooth/ble/background) and [service start restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start).

## Original redesign brief
Rename app and launcher label to VESC Tool MI. Reuse original logo and pixel VMI icon from release_3_01 of this repository (logo res/version/neutral_vesc_tool.png; locate icon). Add dedicated Start/connection screen with logo, BLE scanning, device list, connect/disconnect, preferred device where supported, and tool shortcuts.
Restore original RT Data layout: top three circular gauges Current, Power, Duty; central large Speed with smaller overlapping Battery/range gauge to right; bottom three circular gauges ESC temp, Consumption (instant/average), Motor temp; footer Odometer, Trip, Uptime. Match original VESC geometry, direction and signed scales; retain GPS speed and all live telemetry, modes Eco/Drive/Sport, modern Material 3 Expressive styling and spring motion. Do not replace gauges with linear bars. Avoid fake live values.
Make Motor Cfg/App Cfg substantially more compact, with meaningful icons, inline numeric controls, enums, switches and ? help per parameter. Preserve Current/Default/Help semantics, read/write safety, exact codecs. BMS: retain ten-cell voltage display, detailed table, consider original horizontal voltage bars. Preserve map and toolbar insets.
Research official VESC Tool 7 UI/layout ONLY, not protocol migration: https://github.com/vedderb/vesc_tool/tree/release_7_00 . Developer parameter help sources: res/config/7.00/parameters_mcconf.xml and parameters_appconf.xml; verify applicability to existing firmware, cite official docs, do not invent descriptions. Original UI reference also in this repo release_3_01. User screenshots in ChatGPT show original RT Data, Start, BLE, BMS, OpenMi, Profiles, Motor/App Cfg.
Use installed Android/Compose/M3 Expressive skills; research official Android skills and gdlbo/material-skill, abhixv/google-m3-expressive-design-skill, asimawdah/material-expressive-skill. Audit adaptive layout, edge-to-edge and recompositions.
## Do not break
VescBleClient.kt, VescProtocol.kt, McConfCodec.kt (484B), AppConfCodec.kt (476B), tests, Monet/DataStore, MapLibre textureMode(true), existing config and BMS functionality. No firmware/protocol upgrade to 7.00.
## Verification
Run Gradle unit tests and APK build; install via adb -s "$SERIAL" install -r APK; capture all screens via adb exec-out screencap -p; check adb logcat -d -b crash. Verify live BLE only when hardware available; report blockers. GitHub workflow .github/workflows/build_kotlin_apk.yml publishes public APK on branch push; user previously authorized this. Review changes before pushing.
