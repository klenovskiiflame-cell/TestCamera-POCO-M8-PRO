# POCO Camera Lab

A native Android camera app for **POCO M8 Pro 5G** (device family codename: **flourite**). It uses CameraX for the app-facing preview/capture pipeline and Camera2 metadata to discover the capabilities actually exposed by the installed HyperOS camera HAL.

The interface follows familiar Google Camera interaction patterns, but this is an independent implementation. It is not a repackaged GCam build and does not contain Google's or BSG's closed-source camera pipeline.

## Current version

**0.3.0-alpha03** — camera controls and viewfinder interaction redesign.

### Camera UI and controls

- Full-screen viewfinder with a minimal top control strip, a dedicated physical-lens selector, a separate digital-zoom control, a shooting-mode rail and a centered shutter.
- **Physical lens selection is separate from zoom.** Where CameraX exposes distinct rear Camera IDs and their focal lengths identify a wide module, the app shows separate **0.6× Ultra-wide** and **1× Main** choices. If the firmware exposes a logical multi-camera instead, the app only shows 0.6× when CameraX reports a zoom range below 1×. If neither route is exposed, it does not invent an extra lens button.
- **Pinch-to-zoom** in the live preview, a continuous slider driven by CameraControl.setLinearZoom(), and 1× / 2× / 5× quick zoom presets. The live readout follows CameraX ZoomState; requested values are clamped to the active camera's reported range.
- Tapping the viewfinder starts AF/AE metering. Volume keys trigger the photo shutter.
- The electronic horizon uses the system rotation-vector sensor, remaps sensor axes for the current display rotation, derives the in-plane gravity direction, and smooths the angle. The guide turns green close to level and amber while tilted.
- Rule-of-thirds composition grid, exposure compensation controls, flash control, front/rear camera switching, gallery thumbnail, self timer and video shutter.
- Shooting modes include Photo, Video, and OEM Night/Portrait extensions when the current camera advertises them.

### Capture and camera capabilities

- CameraX JPEG capture at quality 100, with supplied BSG profile output-size targets where supported: rear main 4096×3072 and front 3264×2448. The actual selected capture resolution remains HAL-dependent.
- CameraX OEM extensions: Auto, HDR, Night, Bokeh/Portrait and Face Retouch, only when reported as available for the active module.
- Ultra HDR JPEG when Android 14+ and the active camera report support.
- Camera2 RAW_SENSOR capture to DNG through Android DngCreator, where the selected camera advertises RAW.
- Camera2 manual ISO/exposure presets, including long-shutter values up to 4 s, clamped to the sensor's reported ISO, exposure-time and frame-duration ranges.
- Manual focus steps for modules that report a non-zero minimum focus distance.
- White-balance selection from the camera's advertised AWB modes.
- HAL high-quality noise reduction, edge processing, hot-pixel processing, shading and OIS where supported.
- Three-exposure bracket saved as separate files, plus five-frame burst and 3/10-second self timer.
- Video recording requests UHD/4K first and falls back to lower CameraX-supported quality levels; audio permission is requested only when recording with sound.
- JSON diagnostics include public Camera2 IDs, logical/physical camera relationships, focal lengths, JPEG/RAW output sizes, exposure and stabilization capabilities, device build fingerprint and the Android sensor inventory.

## Hardware mapping and BSG profile

The supplied BSG MGC 9.6.080 preference snapshot identifies the device family as **flourite** and requests 4096×3072 rear and 3264×2448 front JPEG targets. These BSG camera slot IDs are **not** treated as public Android Camera2 IDs.

Xiaomi's POCO M8 Pro 5G support specifications list an OmniVision OV50E main camera and OV08F ultra-wide camera, with an OV32D front camera. The app does not infer a Camera2 ID from a marketing sensor name: the installed firmware must expose the camera and its focal length/zoom range at runtime.

References:
- [Xiaomi Germany — POCO M8 Pro FAQ](https://www.mi.com/de/support/faq/details/KA-1005844/)
- [Xiaomi Global — POCO M8 Pro FAQ](https://www.mi.com/global/support/faq/details/KA-649316/)
- [POCO M8 Pro specifications](https://www.po.co/global/product/poco-m8-pro-5g/specs/)
- [BSG MGC 9.6.080 V54 release notes](https://www.celsoazevedo.com/files/android/google-camera/dev-bsg/f/dl419/)

## What this app does not claim

This app does **not** include Google's proprietary HDR+ multi-frame merge, Night Sight stacker, BSG Pecan denoising, BSG Spatial Bayer/RGB merge, or proprietary sensor noise-model calibration. OEM CameraX Night/HDR/Bokeh modes are used only when the phone exposes them.

The exposure bracket stores source frames separately; it is not labelled as a merged HDR image. Digital 2×/5× zoom is a crop, not a telephoto lens. Astro stacking, Super Res Zoom, panorama stitching, motion photos, action-pan blur and a custom multi-frame motion-aligned RAW merge are not implemented.

## Build

Open the project in Android Studio with JDK 17 and Android SDK Platform 36, or run:

    gradle :app:assembleDebug

The debug APK is written to app/build/outputs/apk/debug/app-debug.apk. GitHub Actions also builds and uploads the debug APK on pushes to main.

## Validation on the physical phone

The app can compile without a device report, but exact module mapping and sensor behaviour must be checked on the actual POCO M8 Pro / HyperOS build. After installing:

1. Grant camera permission. Grant microphone permission only when recording video with audio.
2. On the rear camera, check whether the lens row offers both **0.6× Ultra-wide** and **1× Main**. Tap each and verify that the field of view changes.
3. Pinch inward and outward in the preview; compare the readout with the slider and the 1× / 2× / 5× presets.
4. Enable **Электронный уровень** in **Ещё**, then slowly rotate the phone in portrait and landscape. The line should settle rather than jump or drift.
5. Export **Диагностика Camera2 • JSON** and use it to verify the camera IDs, focal lengths, zoom range, RAW and manual controls for the installed firmware.

The app only advertises capabilities visible to third-party apps through CameraX/Camera2. Some camera features may be restricted by Xiaomi's firmware even when the underlying sensor silicon supports them.

## Project notes

- [Device sensor research](docs/DEVICE_SENSORS.md)
- [BSG config analysis](docs/BSG_CONFIG_ANALYSIS.md)
- [Feature compatibility matrix](docs/FEATURE_MATRIX.md)
