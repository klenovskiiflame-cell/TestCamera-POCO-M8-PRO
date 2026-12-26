# POCO Camera Lab — feature compatibility matrix

This matrix separates features implemented in the app from features that depend on the handset firmware or still require a dedicated computational pipeline.

## Implemented

| Feature | Implementation | Runtime gate |
|---|---|---|
| Main / ultra-wide / front camera selection | CameraX camera IDs resolved against Camera2 | CameraX exposes the camera ID |
| Physical lens picker | Separate main / ultra-wide choices when rear CameraX IDs expose distinct focal lengths; logical-camera wide step only when zoom range starts below 1× | Camera2 focal lengths and CameraX zoom range |
| Digital zoom | Pinch gesture, continuous linear slider, 1× / 2× / 5× presets; UI follows live ZoomState | Active camera min/max zoom ratio |
| Full-resolution JPEG target | Rear 4096×3072 and front 3264×2448 preferences, fallback via legacy CameraX target resolution | Exact stream size is HAL-dependent |
| Ultra HDR | CameraX JPEG Ultra HDR | Android 14+ and output format advertised by CameraX for the selected camera |
| HDR photo | OEM CameraX HDR extension | `ExtensionsManager.isExtensionAvailable` |
| Night mode | OEM CameraX Night extension | OEM extension availability |
| Portrait / Bokeh | OEM CameraX Bokeh extension | OEM extension availability |
| Face retouch | OEM CameraX Face Retouch extension | OEM extension availability |
| Auto scene mode | OEM CameraX Auto extension | OEM extension availability |
| RAW / DNG | Camera2 RAW_SENSOR + DngCreator | RAW capability and RAW_SENSOR stream sizes |
| Manual ISO / shutter | Camera2 request overrides | MANUAL_SENSOR + valid ISO/exposure/frame-duration ranges |
| Long exposure controls | Manual shutter presets up to 4 s | Clamp to actual HAL ranges |
| Manual focus | Camera2 lens focus distance | Minimum focus distance > 0 |
| White balance modes | Camera2 AWB request modes | Advertised AWB mode list |
| HAL image quality controls | High-quality NR/edge/hot-pixel/shading/OIS | Each mode must appear in corresponding available-mode metadata |
| Exposure bracketing | Three JPEGs at -EV / 0 / +EV | Exposure compensation range and step |
| Burst capture | Five sequential JPEG captures | ImageCapture successfully captures each frame |
| Self timer | 3 s / 10 s | App-level timing |
| 4K video | CameraX Recorder prefers UHD and falls back | CameraX/encoder-supported quality |
| Gyroscope / accelerometer discovery | Android SensorManager report | System sensors exposed by firmware |
| Electronic horizon | Rotation-vector orientation remapped to current display axes, smoothed with 180° line periodicity | Rotation-vector or game-rotation-vector sensor |

## Not implemented yet

| GCam-style feature | Why it is not claimed as available |
|---|---|
| Google HDR+ / Night Sight multi-frame merge | Proprietary Google pipeline is not included; OEM Night/HDR extensions are used instead |
| Pecan noise reduction | BSG-specific proprietary processing |
| Spatial Bayer / Spatial RGB merge | Needs RAW frame registration, sensor-specific calibration and a validated merge implementation |
| True astrophotography mode | Requires long RAW sequences, motion rejection, star alignment and stacking |
| Super Res Zoom | Needs burst alignment and sub-pixel reconstruction, not just digital zoom |
| Panorama | Needs reliable gyro/visual registration and seam blending |
| Motion Photos | Needs synchronized still + video pre/post capture |
| Action Pan / Long Exposure blur effects | Needs motion segmentation and a tested multi-frame blend path |
| Object portrait without a person | Requires a depth/segmentation model or vendor Bokeh extension |
| Custom noise-model calibration | Requires measured per-sensor/per-ISO calibration data; marketing sensor data is insufficient |

## Important interpretation notes

- A sensor's data sheet lists silicon capabilities, while Camera2 lists what the current device firmware exposes to third-party apps. The latter is the binding contract.
- The supplied BSG preference `pref_camera_raw_output_option_available_key=0` is a BSG setting. It does not replace checking Android's RAW capability.
- The supplied BSG camera IDs 0/1 are not assumed to be public Camera2 IDs.
- The current exposure bracket saves three individual frames for later merge; no local HDR merge is performed yet.
- Camera2 request overrides can conflict with the OEM pipeline. The app applies optional high-quality controls only when the sensor reports the relevant mode and keeps the normal CameraX path as fallback.
