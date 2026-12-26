# POCO Camera Lab

An independent Android camera app for POCO M8 Pro 5G (device family codename: `flourite`), built around CameraX and Camera2. The app probes the current firmware at runtime and only offers camera features the selected module advertises.

## Current alpha

- Camera preview, JPEG 100, selected-lens switching and per-lens resolution targets from the supplied BSG profile (main rear 4096×3072, front 3264×2448; the ultra-wide module uses the HAL's best available output; actual result is shown).
- CameraX Extensions detection for OEM Auto, HDR, Night, Bokeh/Portrait and Face Retouch.
- Ultra HDR JPEG when Android 14+ and the active camera report support.
- RAW_SENSOR capture to DNG through Android `DngCreator`, where the selected camera advertises RAW.
- Camera2 manual ISO/exposure presets, including long-shutter values up to 4 s, clamped to the sensor's reported ISO, exposure-time and frame-duration ranges.
- Tap-to-focus/AE metering, volume-key shutter, rule-of-thirds grid and an electronic level driven by the system rotation-vector sensor.
- Manual focus steps for modules that report a non-zero minimum focus distance.
- White-balance mode selection from the camera's advertised AWB modes.
- HAL high-quality noise reduction, edge processing, hot-pixel processing, shading and OIS where supported.
- Three-exposure bracket saved as separate files, plus five-frame burst and 3/10-second self timer.
- Video recording with UHD/4K quality first and automatic CameraX fallback to lower supported qualities; audio is requested separately.
- JSON diagnostics for all readable Camera2 characteristics, JPEG/RAW output sizes, logical/physical camera relationships, stabilization and Android SensorManager sensors.

## What this app does not claim

This is not BSG's APK and does not include Google's closed-source HDR+ merge, Night Sight stacker, Pecan, BSG Spatial Bayer/RGB merge, or proprietary sensor noise-model calibration. OEM CameraX Night/HDR/Bokeh modes are used when the phone exposes them. The exposure bracket saves source frames; it is not falsely labelled as a merged HDR image.

Astrophotography stacking, Super Res Zoom, panorama stitching, motion photos, action-pan blur and a custom multi-frame motion-aligned RAW merge are not yet implemented. Those require additional tested processing/registration pipelines and must not be simulated by merely adding buttons.

## Build

Open the project in Android Studio with JDK 17 and Android SDK Platform 36, or run:

    gradle :app:assembleDebug

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions also builds and uploads the debug APK on pushes to `main`.

## Device calibration workflow

1. Install the debug APK on the physical POCO M8 Pro 5G.
2. Grant camera permission (and microphone permission only when recording audio).
3. Confirm that rear main, rear ultra-wide and front modules are selectable.
4. Export the **Camera2 отчёт** JSON from the phone.
5. Use that report to map public Camera2 IDs to sensors, confirm RAW/JPEG dimensions, manual controls, extension support and sensor availability on the exact HyperOS build.

See:
- [Device sensor research](docs/DEVICE_SENSORS.md)
- [BSG config analysis](docs/BSG_CONFIG_ANALYSIS.md)
- [Feature compatibility matrix](docs/FEATURE_MATRIX.md)
