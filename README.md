# POCO Camera Lab

Independent Android camera app for POCO M8 Pro 5G (device family codename: flourite).

## Alpha 0.1.0

- CameraX preview and JPEG photo capture.
- Selectable Camera2 camera IDs supported by CameraX.
- Per-lens still resolution preference: rear 4096x3072, front 3264x2448, with closest-supported fallback.
- Zoom, exposure compensation and flash controls when exposed by HAL.
- Camera2 JSON diagnostics: sensor arrays, active/pre-correction arrays, CFA/black/white levels, focal lengths, apertures, ISO/shutter ranges, stabilization, capabilities, all exposed characteristic keys, JPEG/RAW output sizes and physical-camera relationships.
- Android SensorManager inventory including gyroscope and accelerometer.
- GitHub Actions workflow builds and uploads a debug APK.

## Build

Open in Android Studio with JDK 17 and Android SDK 36, or run `gradle :app:assembleDebug`.
The APK is at `app/build/outputs/apk/debug/app-debug.apk`.

## Important

This is an original camera application. It does not redistribute BSG's APK or Google's proprietary HDR+ implementation. Multi-frame HDR+, Night Sight, RAW/DNG and video are not included in this alpha. Camera2 metadata describes the installed firmware's exposed capabilities; physical sensor models must be mapped using the device's exact SKU and firmware.

See [docs/DEVICE_SENSORS.md](docs/DEVICE_SENSORS.md) and [docs/BSG_CONFIG_ANALYSIS.md](docs/BSG_CONFIG_ANALYSIS.md).
