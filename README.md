# POCO Camera Lab

A native Android camera app for **POCO M8 Pro 5G** (device family codename: **flourite**). It uses CameraX for preview/capture and Camera2 metadata to discover the capabilities actually exposed by the installed HyperOS camera HAL.

The UI follows familiar Google Camera interaction patterns and the supplied BSG MGC 9.6.080 preference profile. This is an independent implementation, not a repackaged GCam APK; Google's and BSG's closed-source image-processing pipeline is not included.

## Current version

**0.4.0-alpha04** — camera selection, night-mode routing, settings, exposure guidance and video profiles.

### Viewfinder and shooting controls

- Full-screen camera viewfinder with a minimal top quick-settings strip, separate physical-lens picker, digital zoom, shooting modes and a centered shutter.
- **Physical lens selection and digital zoom are distinct controls.** For separate rear CameraX IDs, Camera2 focal lengths are used to identify the ultra-wide/main pair. For a logical multi-camera, CameraX physical-camera metadata and intrinsic zoom ratios are inspected. The UI displays only switches that the active CameraX zoom range can actually reach; firmware-hidden modules are not fabricated.
- **Zoom:** pinch-to-zoom on the preview, a continuous slider, a live magnification readout and 2× / 5× quick steps. Zoom changes are clamped to the active camera's CameraX ZoomState.
- Tap the viewfinder to start AF/AE metering. Volume keys trigger the photo shutter.
- The electronic horizon displays a signed tilt angle in degrees (for example `+2.4°`), remaps sensor axes for the current display rotation, smooths the 180° horizon-line angle and changes to green when level.
- Exposure compensation is labelled **Яркость** in the UI. Zero means no compensation to the camera's automatic exposure; plus makes the image brighter and minus makes it darker. Tapping the value explains it; long-press resets to zero.
- Flash has Auto / On / Off states. There is also a composition grid, front/rear switch, gallery thumbnail and self timer.
- Settings are grouped into Фото, Композиция, PRO, Видео and Система. Each item includes a plain-language explanation and its current value.

### Night and portrait modes

- Night mode first searches all CameraX-exposed cameras for an OEM Night extension, rather than assuming it exists on the currently selected lens only.
- If no OEM extension is found, the app checks for the standard Camera2 night scene mode.
- On Android 15+ devices where CameraX reports support, the app can enable Low Light Boost for the **live preview/video**. It does not merge a still-photo burst and is not Google Night Sight.
- If the phone exposes none of those routes, the app keeps the normal photo pipeline and clearly reports that night processing is not provided to third-party apps by the current firmware.
- Portrait/Bokeh mode is offered only when the vendor CameraX extension is available on an exposed camera.

### Photo and video capture

- CameraX JPEG capture at quality 100, with supplied BSG profile output-size targets where supported: rear main 4096×3072 and front 3264×2448. Actual selected output resolution remains HAL-dependent.
- CameraX OEM extensions: Auto, HDR, Night, Bokeh/Portrait and Face Retouch, only when reported as available.
- Ultra HDR JPEG when Android 14+ and the active camera report support.
- Camera2 RAW_SENSOR capture to DNG through Android DngCreator, where the selected camera advertises RAW.
- Camera2 manual ISO/exposure presets, including long-shutter values up to 4 s, clamped to the sensor's reported ISO, exposure-time and frame-duration ranges.
- Manual focus steps for modules that report a non-zero minimum focus distance.
- White-balance selection from the camera's advertised AWB modes.
- HAL high-quality noise reduction, edge processing, hot-pixel processing, shading and OIS where supported.
- Three-exposure bracket saved as separate files, plus five-frame burst and 3/10-second self timer.
- **Video quality picker:** 4K/UHD, Full HD/1080p, HD/720p and SD/480p are shown only when supported by CameraX for the selected camera. The chosen profile is passed to Recorder with a lower-quality fallback. FPS remains subject to the camera/encoder profile; no unsupported frame rate is advertised.
- Video audio can be enabled or disabled; microphone permission is requested only when sound is enabled.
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

Low Light Boost brightens the live preview/video stream where Android and the camera support it; it does not create a computational night still. Camera2 scene mode is also firmware-controlled and may be ignored by some HALs. The exposure bracket stores source frames separately; it is not labelled as a merged HDR image. Digital 2×/5× zoom is a crop, not a telephoto lens. Astro stacking, Super Res Zoom, panorama stitching, motion photos, action-pan blur and a custom multi-frame motion-aligned RAW merge are not implemented.

## Build

Open the project in Android Studio with JDK 17 and Android SDK Platform 36, or run:

    gradle :app:assembleDebug

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions also builds and uploads the debug APK on pushes to `main`.

## Validation on the physical phone

Compile success does not prove that the exact HyperOS build exposes every camera. After installing:

1. Grant camera permission. Grant microphone permission only if video sound is enabled.
2. On the rear camera, test the lens row. Tap the wide/main buttons and confirm the field of view changes. If 0.6× is disabled, export the Camera2 JSON report; the firmware may not expose the ultra-wide sensor to third-party camera APIs.
3. Pinch inward/outward on the preview, then compare the result with the slider and 2× / 5× quick steps.
4. Enable **Электронный уровень** in **Ещё**. Check the displayed signed degree value while rotating in portrait and landscape; it should be close to 0.0° when the phone is level.
5. Tap **Яркость** to read the EV explanation. Use the minus/plus controls; long-press the value to reset.
6. In **Видео → Разрешение записи**, choose a reported resolution and make a short test clip.
7. Test Night mode in low light. The UI tells you whether it uses a vendor extension, a Camera2 scene, preview-only Low Light Boost or normal capture.
8. Export **Отчёт Camera2 • JSON** to verify camera IDs, focal lengths, physical/logical camera metadata, zoom range, RAW and manual controls for the installed firmware.

The app advertises only capabilities visible through CameraX/Camera2. Some camera features may be restricted by Xiaomi's firmware even when the underlying sensor silicon supports them. Physical device validation is still required for autofocus, exposure, camera switching and sensor behaviour.

## Project notes

- [Device sensor research](docs/DEVICE_SENSORS.md)
- [BSG config analysis](docs/BSG_CONFIG_ANALYSIS.md)
- [Feature compatibility matrix](docs/FEATURE_MATRIX.md)
