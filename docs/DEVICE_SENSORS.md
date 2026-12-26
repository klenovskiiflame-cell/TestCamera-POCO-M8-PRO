# POCO M8 Pro 5G — camera and sensor notes

Research snapshot: 27 December 2026.

## Confirmed device identity and physical camera modules

The Android device family codename is **flourite**. The official Xiaomi support FAQ identifies the modules fitted to POCO M8 Pro 5G:

| Camera | Official sensor model | Resolution | Optical format | Pixel pitch | Lens |
|---|---|---:|---:|---:|---|
| Rear main | OmniVision OV50E (POCO marketing: Light Fusion 800) | 50 MP | 1/1.55 in | 1.008 µm native; 2.016 µm 4-in-1 effective | f/1.6, 6P, OIS |
| Rear ultra-wide | OmniVision OV08F | 8 MP | 1/4 in | 1.12 µm | f/2.2, 5P |
| Front | OmniVision OV32D | 32 MP | 1/3.6 in | 0.61 µm | f/2.2, 4P, fixed focus |

The official FAQ lists 81.8° FOV for the main camera and 112° for the ultra-wide camera. The front camera is fixed-focus and supports EIS in video according to Xiaomi's FAQ.

Sources:
- Xiaomi Germany POCO M8 Pro FAQ: https://www.mi.com/de/support/faq/details/KA-1005844/
- Xiaomi Global POCO M8 Pro FAQ: https://www.mi.com/global/support/faq/details/KA-649316/
- POCO official specifications: https://www.po.co/global/product/poco-m8-pro-5g/specs/

## OV50E sensor-level capabilities

OmniVision's OV50E product brief documents:
- Native array/output up to 8192 × 6144 (50 MP).
- 4096 × 3072 output (12.5 MP) using 4-cell binning.
- 1.008 µm pixels, 1/1.55-inch optical format and PureCel Plus-S stacked architecture.
- 2×2 Quad Phase Detection autofocus.
- Staggered HDR and dual conversion gain (DCG) modes.
- 10-bit RAW and 12/14-bit RAW after DCG combination.
- Sensor-level modes include up to 50 MP at 30 fps and 12.5 MP at 60 fps.

Source: https://www.omnivision-group.com/files/pd/file/OV50E-PB-v1.0-WEB.pdf

These are silicon-level capabilities, not a promise that the stock Qualcomm/Xiaomi camera HAL exposes them to third-party apps. The stream combinations, RAW support and manual controls must be read from the exact phone firmware through Camera2.

## flourite device-tree observations — family variants, not a per-device guarantee

The community-maintained LineageOS device tree covers POCO M8 Pro 5G and Redmi Note 15 Pro+ 5G. Its proprietary manifest lists Qualcomm module/tuning assets with internal names such as:
- `ovx8000_wide`
- `ov08f10_ultra`
- `ov32d40_front`

The same family tree also contains alternate/SKU-specific assets such as `s5khpe_wide` and `ov50m40_tele`. Do not assume those alternatives are installed on this exact POCO handset. The device tree is a useful implementation reference, not an official Xiaomi sensor identification sheet.

The Xiaomi FAQ confirms OV50E/OV08F/OV32D for POCO M8 Pro. The internal `ovx8000` label must not be used by itself to re-identify or replace that official mapping without matching the handset's actual module/firmware. Do not mix 200 MP S5KHPE tuning with an OV50E preset.

Community references:
- Device tree: https://github.com/xiaomi-flourite-sm7635/android_device_xiaomi_flourite
- Camera module manifest: https://github.com/xiaomi-flourite-sm7635/android_device_xiaomi_flourite/blob/lineage-24.0/proprietary-files.txt
- RAW16 metadata shim: https://github.com/xiaomi-flourite-sm7635/android_device_xiaomi_flourite/blob/lineage-24.0/camera_raw_metadata_fixup.py
- Night tuning fixup: https://github.com/xiaomi-flourite-sm7635/android_device_xiaomi_flourite/blob/lineage-24.0/camera_night_tuning_fixup.py

The tree's RAW16 and Night processing changes are firmware-extraction fixups pinned to exact audited blobs. They are not Camera2 runtime switches and cannot be applied by this app on stock HyperOS.

## Supplied BSG preferences: relevant camera settings

The supplied preferences identify BSG MGC 9.6.080 and contain:
- `device_key=flourite`: matches the POCO M8 Pro device family.
- `active_cam_id_back_key=0`, `active_cam_id_front_key=1`: BSG's own camera IDs, not guaranteed to match public Camera2 IDs.
- `pref_camera_picturesize_back_key=4096x3072`: 12.58 MP; matches the OV50E 12.5 MP 4-cell-binned output dimensions.
- `pref_camera_picturesize_front_key=3264x2448`: about 8 MP; a selected JPEG output target, not the physical 32 MP sensor array.
- `pref_camera_hdr_plus_key=auto`.
- `pref_camera_raw_output_option_available_key=0`: the preference marks BSG RAW output unavailable; actual Camera2 RAW capability still must be queried independently.
- video profile preferences record 4K/30 and 30 fps in the listed modes.

Interpretation:
1. The main-camera 4096×3072 target is a sensible first compatibility target.
2. The 8192×6144 native mode must be tested separately; it must not be assumed available to a third-party app.
3. Keep the 3264×2448 front target as supplied, but compare it with every JPEG size Camera2 reports.
4. Never hardcode BSG's camera ID 0/1 as public Camera2 IDs.
5. The XML contains no sensor-specific color transform matrix, noise coefficients, black-level calibration or per-camera AWB calibration. None should be invented from the sensor marketing name.

## What POCO Camera Lab reports

The app exports a JSON report containing:
- Device/build fingerprint so the result is tied to a specific ROM build.
- All public Camera2 camera IDs, facing, hardware level and CameraX availability.
- Logical-to-physical camera relationships where available.
- Pixel array, active/pre-correction active array, physical dimensions and orientation.
- Bayer/CFA arrangement, white level and 2×2 black-level pattern when exposed.
- Focal lengths, apertures, focus calibration, minimum focus distance and shading-map size.
- Exposure compensation, exposure-time and sensitivity/ISO ranges.
- AE/AF/AWB modes, optical/video stabilization modes and stream-count limits.
- All JPEG and RAW_SENSOR output sizes advertised by the HAL.
- All characteristic keys readable through Android Camera2.
- Android SensorManager inventory, including gyroscope and accelerometer vendor, name, range, resolution, power and reporting interval.

Camera2 metadata normally does not reveal the physical sensor part number. It reveals what the firmware exposes to applications. The device's physical model mapping comes from Xiaomi's specification; the report determines the app-visible capabilities.

## BSG release page

The user-supplied page currently identifies BSG's MGC_9.6.080_V54 release. Its changelog is dated 8 December 2026 and lists changes to pyramidal denoising, automatic noise-model correction, RAW-dependent object portraits, Spatial Bayer/RGB merging, long exposure/action pan and other non-Pixel compatibility.

Reference: https://www.celsoazevedo.com/files/android/google-camera/dev-bsg/f/dl419/

The download page and BSG's code are not copied into this repository. This is an independently implemented camera app.

## Remaining hardware validation

Install the debug APK on the physical phone and export the Camera2 JSON. That report is required to:
1. Identify the actual Camera2 IDs corresponding to rear main, ultra-wide and front modules.
2. See if JPEG 8192×6144 or only 4096×3072 is advertised for the main camera.
3. Determine whether RAW_SENSOR is advertised and which dimensions it supports.
4. Verify MANUAL_SENSOR, ISO, shutter, focus and stabilization support.
5. Verify the available gyro sensor and data rate for any future motion-aware capture pipeline.
6. Tie all tuning decisions to the exact HyperOS build fingerprint.
