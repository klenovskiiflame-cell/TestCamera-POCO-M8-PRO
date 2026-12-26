# Supplied BSG MGC preferences — engineering notes

Target: POCO M8 Pro 5G, device family codename `flourite`.

The supplied XML is a BSG application-preferences snapshot. It is not a sensor calibration file, a Camera2 characteristics dump, or a full image-processing configuration.

## Camera and resolution preferences

| Key | Supplied value | Interpretation |
|---|---|---|
| `gcam_vesion` | `9.6.080` | BSG/Google Camera build family recorded in the preference file. |
| `device_key` | `flourite` | Matches the device family codename. |
| `active_cam_id_back_key` | `0` | BSG camera slot/ID. Do not assume it equals a Camera2 ID. |
| `active_cam_id_front_key` | `1` | BSG camera slot/ID. Do not assume it equals a Camera2 ID. |
| `pref_camera_resolution` | `full` | BSG full-resolution preference path; actual output still depends on HAL. |
| `pref_camera_picturesize_back_key` | `4096x3072` | 12.58 MP. Matches OV50E's documented 12.5 MP binned dimensions. |
| `pref_camera_picturesize_front_key` | `3264x2448` | About 8 MP; this is a selected JPEG target, not the OV32D's native 32 MP array. |

POCO Camera Lab requests the rear/front preferred JPEG dimensions above where supported, then asks CameraX for the closest higher-or-lower size. It also reports the actual still resolution selected by CameraX.

## HDR+, RAW and processing flags

| Key | Supplied value | Interpretation |
|---|---|---|
| `pref_camera_hdr_plus_key` | `auto` | HDR+ mode selection is automatic in BSG. |
| `pref_camera_hdr_plus_option_available_key` | `1` | BSG preference says HDR+ is available; it does not mean every processing mode or stream combination works. |
| `pref_camera_raw_output_option_available_key` | `0` | BSG preferences mark RAW output unavailable. Camera2 RAW capability still needs a direct query. |
| `pref_camera_hdr_plus_flashmode_thermally_disabled_key` | `0` | Stored thermal flash-disable setting is off; live thermal policy may still intervene. |
| `fix_saturation_key_0..2` | `1` | BSG saturation-fix flags enabled for three camera slots. Their physical module mapping is not proven. |
| `jpg_scaling_enable_key_0..2` | `0` | JPEG scaling disabled in the three saved slots. |
| `jpg_scaling_key_0..2` | `100` | Stored scale factor is 100; scaling is disabled by the separate enable flags. |
| `flash_mode_key` | `0` | BSG's own enum; do not assume it is identical to Android Camera2 constants. |

## Video preferences

- `pref_video_fps_4k_key=FPS_30`: saved 4K/30 preference.
- `pref_video_fps_cm_key=FPS_30`: saved 30 fps preference for the associated profile.
- `pref_video_fps_p2018_key=FPS_AUTO`: automatic FPS profile.

These values are preferences, not guarantees that each camera exposes those video stream sizes/FPS combinations to third-party apps.

## VPO and motion settings

The saved VPO keys are disabled:
- `vpo_process_gyro_key=0`
- `vpo_motion_processing_method_key=0`
- `vpo_save_motion_trace_key=0`
- `vpo_compute_payload_capture_time_key=0`
- `vpo_compute_psaf_capture_time_key=0`
- `vpo_will_capture_max_res_key=0`

That only describes the saved BSG settings. It does not mean the phone lacks a gyroscope. The app separately enumerates all Android sensors and records gyro/accelerometer details for future motion-aware capture work.

## Other noteworthy flags

- `pref_camera_raw_output_key=0`: RAW output currently disabled in the saved config.
- `pref_camera_dynamic_depth_enabled_key=0`: dynamic depth disabled.
- `pref_camera_enable_iris=1`: preference enabled; not itself proof of a usable physical aperture control.
- `pref_camera_hdr_plus_flashmode_thermally_disabled_key=0`: saved flag is off.
- `pref_camera_recordlocation_key=0`: location tagging disabled.
- `pref_volume_key_action=shutter`: volume keys assigned to shutter.
- `pref_double_tap_key=zoom`: double tap assigned to zoom.
- `pref_video_fps_4k_key=FPS_30`: 4K/30 preferred mode.

## What this XML does not contain

The file does not supply:
- Camera2 characteristics or Camera IDs verified on the phone.
- OV50E/OV08F/OV32D register tables or sensor programming sequences.
- Black-level calibration, CFA noise model or per-channel noise coefficients.
- Color correction matrices, lens shading maps or calibration EEPROM data.
- The proprietary Google HDR+ multi-frame merge implementation.

For this reason, the app does not load this XML as a GCam config. It translates only the safe output-size preferences and keeps all camera IDs and unsupported features dynamic.

## BSG page status

The linked page currently points to MGC_9.6.080_V54. The listed changelog is dated 8 December 2026 and includes pyramidal denoising, automatic noise-model correction and experimental non-Pixel features, including RAW-dependent object portrait and spatial merge modes.

Reference: https://www.celsoazevedo.com/files/android/google-camera/dev-bsg/f/dl419/

This repository is original code and does not redistribute the BSG APK or proprietary Google Camera/HDR+ components.
