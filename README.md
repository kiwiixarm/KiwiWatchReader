# Kiwi Watch Reader 0.1

Android Studio source project for inspecting BLE advertising and GATT metadata from a smartwatch.

## Build
1. Install Android Studio (current stable) and Android SDK Platform 35.
2. Open this folder (`KiwiWatchReader`) in Android Studio.
3. Allow Gradle sync to finish.
4. Connect an Android phone, enable Developer options + USB debugging, or use an emulator with BLE support.
5. Select Build > Build Bundle(s) / APK(s) > Build APK(s).
6. Install the debug APK on the phone.

## Use
1. Turn on the LY736(D) / T800 Ultra and keep it close to the phone.
2. Grant Nearby devices / Bluetooth permissions when asked.
3. Tap SCAN FOR WATCH.
4. Tap the matching `T800ultra(06:DC)` result.
5. Wait for the GATT report. Save screenshots or copy the report manually for analysis.

## What it can read
- BLE advertised name, address, signal strength (RSSI), manufacturer data and advertised service UUIDs are available in the scan API; this starter app displays name/address/RSSI and GATT services.
- GATT service and characteristic UUIDs, properties, descriptors, and values of characteristics that permit reads.
- Notifications are logged only if the watch sends them after a subscription is configured by a future version.

## Limitations
- Android BLE does not reveal the processor, RAM, flash size, bootloader, or firmware version unless the watch explicitly exposes those details through a readable GATT characteristic or vendor protocol.
- This app does not write to the watch, send commands, update firmware, or modify it.
- Some watches allow only one active connection (for example, while HiWatch Plus is connected). Disconnect it in HiWatch Plus before testing if connection fails.
- The BLE address may be randomized; the name is a better first clue.
- This is a diagnostic starter project, not a firmware flasher.
