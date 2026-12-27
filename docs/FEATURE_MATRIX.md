# POCO Camera Lab — feature compatibility matrix

This matrix separates features implemented in the app from features that depend on the handset firmware or still require a dedicated computational pipeline.

## Implemented

| Feature | Implementation | Runtime gate |
|---|---|---|
| Main / ultra-wide / front camera selection | CameraX camera IDs resolved against Camera2; facing switch selects the primary camera on the other side | CameraX exposes the camera ID |
| Physical lens picker | Independent camera IDs are classified by focal length; logical cameras are inspected through CameraInfo physical-camera metadata and intrinsic zoom ratio | Camera2 focal lengths; CameraX physical-camera metadata and min zoom ratio |
| Digital zoom | Pinch gesture, continuous linear slider, 2× / 5× quick steps; UI follows live ZoomState | Active camera min/max zoom ratio |
| Exposure compensation | Plain-language Яркость readout, plus/minus steps, explanation dialog and long-press reset | HAL exposure compensation range and step |
| Electronic horizon | Signed angle in degrees, rotation-vector orientation remapped to current display axes, smoothed with 180° line periodicity | Rotation-vector or game-rotation-vector sensor |
| Flash | Auto / On / Off cycle for still capture | Camera reports flash availability |
| Full-resolution JPEG target | Rear 4096×3072 and front 3264×2448 preferences, fallback via legacy CameraX target resolution | Exact stream size is HAL-dependent |
| Ultra HDR | CameraX JPEG Ultra HDR | Android 14+ and output format advertised by CameraX for the selected camera |
| HDR photo | OEM CameraX HDR extension | ExtensionsManager.isExtensionAvailable for an exposed camera |
| Night mode | Searches exposed cameras for OEM Night extension; otherwise tries CameraX Low Light Boost for preview/video on supported Android 15+ devices, then Camera2 NIGHT scene mode | OEM extension, CameraInfo.isLowLightBoostSupported, or Camera2 CONTROL_SCENE_MODE_NIGHT |
| Portrait / Bokeh | OEM CameraX Bokeh extension | ExtensionsManager.isExtensionAvailable for an exposed camera |
| Face retouch | CameraX OEM Face Retouch extension | ExtensionsManager.isExtensionAvailable |
| Auto scene mode | CameraX OEM Auto extension | ExtensionsManager.isExtensionAvailable |
| RAW / DNG | Camera2 RAW_SENSOR + DngCreator | RAW capability and RAW_SENSOR stream sizes |
| Manual ISO / shutter | Camera2 request overrides | MANUAL_SENSOR + valid ISO/exposure/frame-duration ranges |
| Long exposure controls | Manual shutter presets up to 4 s | Clamp to actual HAL ranges |
| Manual focus | Camera2 lens focus distance | Minimum focus distance > 0 |
| White balance modes | Camera2 AWB request modes, displayed with Russian names | Advertised AWB mode list |
| HAL image quality controls | High-quality NR/edge/hot-pixel/shading/OIS | Each mode must appear in corresponding available-mode metadata |
| Exposure bracketing | Three JPEGs at -EV / 0 / +EV saved separately | Exposure compensation range and step |
| Burst capture | Five sequential JPEG captures | ImageCapture successfully captures each frame |
| Self timer | 3 s / 10 s | App-level timing |
| Video resolution picker | UHD/4K, FHD/1080p, HD/720p and SD/480p from CameraX quality support; selected profile applied to Recorder with fallback | QualitySelector.getSupportedQualities for active camera |
| Video sound | Optional microphone audio; permission only requested when enabled | Runtime RECORD_AUDIO permission and recorder support |
| Gyroscope / accelerometer discovery | Android SensorManager report | System sensors exposed by firmware |
| Camera2 report | JSON metadata for cameras, stream sizes, physical-camera relations and sensors | Public Camera2 APIs |

## Not implemented yet

| GCam-style feature | Why it is not claimed as available |
|---|---|
| Google HDR+ / Night Sight multi-frame still merge | Proprietary Google pipeline is not included; OEM Night extension or Camera2 scene mode may be used when supplied by firmware |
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
- The CameraX Low Light Boost API (Android 15+) brightens the live preview, video or image-analysis stream; it does not merge a still-photo burst into a Night Sight-style still image.
- A Camera2 NIGHT scene-mode request is vendor-HAL controlled. A successful request submission does not prove that the vendor applied multi-frame night processing to the saved JPEG.
- The supplied BSG preference `pref_camera_raw_output_option_available_key=0` is a BSG setting. It does not replace checking Android's RAW capability.
- The supplied BSG camera IDs 0/1 are not assumed to be public Android Camera2 IDs.
- The current exposure bracket saves three individual frames for later merge; no local HDR merge is performed yet.
- Camera2 request overrides can conflict with the OEM pipeline. The app applies optional high-quality controls only when the sensor reports the relevant mode and keeps the normal CameraX path as fallback.
