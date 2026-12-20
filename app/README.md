# Kiwi Watch Reader 0.2

BLE diagnostic Android app for LY736(D) / T800 Ultra.

## Version 0.2 changes
- Queues GATT characteristic reads sequentially instead of starting all reads at once.
- Labels standard Device Information and Battery characteristics by UUID.
- Decodes standard text fields (manufacturer, model, serial, firmware, hardware, software) if the watch exposes readable values.
- Decodes the standard battery-level characteristic.
- Attempts to enable notification/indication subscriptions only for characteristics that advertise support and have a CCCD descriptor.
- Logs incoming notifications.
- Includes scan advertisement metadata and an Export Diagnostic Report button.

## Build with GitHub Actions
Upload the contents of this project folder to your repository root. The included `.github/workflows/android.yml` builds a debug APK on pushes to `main` and on manual workflow dispatch.

## Use
1. Disconnect the watch from HiWatch Plus while testing (some watches allow one BLE connection at a time).
2. Turn on Bluetooth and the watch.
3. Install the generated APK and grant Nearby devices permission.
4. Scan, tap the T800 Ultra, and wait for the diagnostic to finish.
5. Tap Export Diagnostic Report and share/save the text report.

## Limits and safety
- The app only reads characteristics and enables standard BLE notification subscriptions. It does not send proprietary commands, write firmware, flash, or modify watch settings.
- Firmware/hardware/processor data is only shown if the watch exposes it through readable GATT characteristics.
- Manufacturer, model, firmware and hardware fields may return errors or remain unavailable; this is normal for devices that restrict access.
- A GATT service list alone cannot identify the CPU, RAM, flash, bootloader, or prove firmware-replacement support.
