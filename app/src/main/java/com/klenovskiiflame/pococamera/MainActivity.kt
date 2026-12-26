package com.klenovskiiflame.pococamera

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Rect
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Handler
import android.os.Looper
import android.hardware.camera2.params.BlackLevelPattern
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Range
import android.util.Rational
import android.util.Size
import android.util.SizeF
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.ExperimentalCamera2Interop
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * CameraX owns the supported application capture path. Camera2 is used for
 * inspection only; app-visible capabilities are never inferred from sensor
 * marketing specifications.
 */
class MainActivity : ComponentActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var statusView: TextView
    private lateinit var lensView: TextView
    private lateinit var zoomView: TextView
    private lateinit var evView: TextView
    private lateinit var switchButton: Button
    private lateinit var flashButton: Button
    private lateinit var featureButton: Button
    private lateinit var manualButton: Button
    private lateinit var rawButton: Button
    private lateinit var bracketButton: Button
    private lateinit var burstButton: Button
    private lateinit var ultraHdrButton: Button
    private lateinit var videoButton: Button
    private lateinit var timerButton: Button
    private lateinit var whiteBalanceButton: Button
    private lateinit var focusButton: Button

    private val cameraManager: CameraManager
        get() = getSystemService(CAMERA_SERVICE) as CameraManager
    private val sensorManager: SensorManager
        get() = getSystemService(SENSOR_SERVICE) as SensorManager

    private var provider: ProcessCameraProvider? = null
    private var activeCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var descriptors: List<CameraDescriptor> = emptyList()
    private var appCameras: List<CameraDescriptor> = emptyList()
    private var selectedIndex = 0
    private var flashOn = false
    private var extensionsManager: ExtensionsManager? = null
    private var selectedExtensionMode = -1
    private var ultraHdrRequested = false
    private var ultraHdrSupported = false
    private var manualMode = false
    private var manualPresetIndex = 0
    private var whiteBalanceIndex = 0
    private var focusIndex = 0
    private var timerSeconds = 0
    private var timerPending = false
    private var activeRecording: Recording? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private val rawDngCapture by lazy { RawDngCapture(this) }
    private val mainHandler = Handler(Looper.getMainLooper())

    private val mainExecutor by lazy { ContextCompat.getMainExecutor(this) }

    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera()
            else statusView.text = "Разрешение CAMERA необходимо для работы приложения."
        }

    private val audioPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            startVideoRecording(withAudio = granted)
        }

    private val reportPicker =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) writeReport(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) startCamera() else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    override fun onDestroy() {
        activeRecording?.stop()
        provider?.unbindAll()
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.rgb(8, 8, 8))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }

        statusView = text("POCO CAMERA LAB • alpha", 12f).also {
            root.addView(it, matchWrap())
        }
        lensView = text("Поиск камер…", 15f).also {
            it.setPadding(0, dp(4), 0, dp(8))
            root.addView(it, matchWrap())
        }
        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        }
        root.addView(previewView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        val lensRow = row()
        switchButton = button("Объектив ↻") { switchCamera() }
        lensRow.addView(switchButton, weightParams(1f))
        lensRow.addView(button("−") { changeZoom(1f / 1.25f) }, weightParams(0.55f))
        zoomView = text("1.0×", 16f)
        lensRow.addView(zoomView, LinearLayout.LayoutParams(0, dp(48), 0.8f))
        lensRow.addView(button("+") { changeZoom(1.25f) }, weightParams(0.55f))
        root.addView(lensRow)

        val captureRow = row()
        captureRow.addView(button("− EV") { changeExposure(-1) }, weightParams(0.75f))
        evView = text("EV 0.0", 14f)
        captureRow.addView(evView, LinearLayout.LayoutParams(0, dp(52), 0.9f))
        captureRow.addView(button("СНИМОК", 14f) { capturePhoto() },
            LinearLayout.LayoutParams(0, dp(54), 1.35f))
        captureRow.addView(button("+ EV") { changeExposure(1) }, weightParams(0.75f))
        root.addView(captureRow)

        val toolsRow = row()
        flashButton = button("Вспышка: выкл.") { toggleFlash() }
        toolsRow.addView(flashButton, weightParams(1f))
        toolsRow.addView(button("Camera2 отчёт") { exportReport() }, weightParams(1f))
        root.addView(toolsRow)

        val modesRow = row()
        featureButton = button("Режим: обычный") { cycleExtensionMode() }
        modesRow.addView(featureButton, weightParams(1.15f))
        manualButton = button("PRO: авто") { cycleManualPreset() }
        modesRow.addView(manualButton, weightParams(0.85f))
        whiteBalanceButton = button("WB: авто") { cycleWhiteBalance() }
        modesRow.addView(whiteBalanceButton, weightParams(0.85f))
        root.addView(modesRow)

        val captureModesRow = row()
        rawButton = button("RAW / DNG") { captureRawDng() }
        captureModesRow.addView(rawButton, weightParams(1f))
        bracketButton = button("HDR брекетинг") { captureBracket() }
        captureModesRow.addView(bracketButton, weightParams(1f))
        burstButton = button("Серия ×5") { captureBurst() }
        captureModesRow.addView(burstButton, weightParams(1f))
        root.addView(captureModesRow)

        val utilityRow = row()
        ultraHdrButton = button("Ultra HDR: авто") { toggleUltraHdr() }
        utilityRow.addView(ultraHdrButton, weightParams(1f))
        timerButton = button("Таймер: выкл.") { cycleTimer() }
        utilityRow.addView(timerButton, weightParams(0.85f))
        focusButton = button("Фокус: AF") { cycleManualFocus() }
        utilityRow.addView(focusButton, weightParams(0.85f))
        videoButton = button("Видео 4K") { toggleVideoRecording() }
        utilityRow.addView(videoButton, weightParams(1f))
        root.addView(utilityRow)

        setContentView(root)
    }

    private fun startCamera() {
        statusView.text = "Инициализация CameraX и расширений HAL…"
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                provider = future.get()
                val cameraProvider = provider ?: throw IllegalStateException("CameraX provider отсутствует")
                val extensionFuture = ExtensionsManager.getInstanceAsync(this, cameraProvider)
                extensionFuture.addListener({
                    extensionsManager = runCatching { extensionFuture.get() }.getOrNull()
                    discoverCameras()
                    if (appCameras.isEmpty()) {
                        statusView.text = "Camera2 камеры найдены, но CameraX не открыл ни одну."
                        lensView.text = "Экспортируй Camera2 отчёт для диагностики HAL."
                    } else bindSelectedCamera()
                }, mainExecutor)
            } catch (e: Exception) {
                statusView.text = "Ошибка запуска: ${e.message ?: e.javaClass.simpleName}"
            }
        }, mainExecutor)
    }

    private fun discoverCameras() {
        val cameraXIds = provider?.availableCameraInfos.orEmpty().mapNotNull { info ->
            runCatching { Camera2CameraInfo.from(info).cameraId }.getOrNull()
        }.toSet()

        val found = mutableListOf<CameraDescriptor>()
        try {
            for (id in cameraManager.cameraIdList) {
                val c = cameraManager.getCameraCharacteristics(id)
                val facing = c.get(CameraCharacteristics.LENS_FACING)
                val focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                val aperture = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
                val flash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val streamMap = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val jpegSizes = streamMap?.getOutputSizes(ImageFormat.JPEG)?.toList().orEmpty()
                val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
                val physicalIds = if (Build.VERSION.SDK_INT >= 28) c.physicalCameraIds.toList() else emptyList()
                found += CameraDescriptor(
                    id = id,
                    facing = facing,
                    focalLengths = focal,
                    apertures = aperture,
                    flashAvailable = flash,
                    rawSupported = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW),
                    cameraXAvailable = id in cameraXIds,
                    physicalCameraIds = physicalIds,
                    jpegSizes = jpegSizes,
                    manualSensorSupported = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR),
                    isoRange = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE),
                    exposureTimeRange = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE),
                    minimumFocusDistance = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f,
                    availableAwbModes = c.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES) ?: intArrayOf(),
                    depthOutputSupported = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT)
                )
            }
        } catch (e: CameraAccessException) {
            statusView.text = "Camera2 metadata недоступны: ${e.message}"
        } catch (e: SecurityException) {
            statusView.text = "Нет доступа к камерам: ${e.message}"
        }

        descriptors = found.sortedWith(
            compareBy<CameraDescriptor> { if (it.facing == CameraCharacteristics.LENS_FACING_FRONT) 1 else 0 }
                .thenByDescending { it.focalLengths?.maxOrNull() ?: Float.MIN_VALUE }
        )
        appCameras = descriptors.filter { it.cameraXAvailable }
        selectedIndex = selectedIndex.coerceIn(0, (appCameras.size - 1).coerceAtLeast(0))
        statusView.text = "Camera2: ${descriptors.size} ID • CameraX: ${appCameras.size} доступно"
    }

    private fun bindSelectedCamera() {
        val cameraProvider = provider ?: return
        val descriptor = appCameras.getOrNull(selectedIndex) ?: return
        try {
            cameraProvider.unbindAll()
            val baseSelector = buildBaseSelector(descriptor)
            val manager = extensionsManager
            val selector = if (selectedExtensionMode >= 0 && manager != null &&
                manager.isExtensionAvailable(baseSelector, selectedExtensionMode)
            ) {
                manager.getExtensionEnabledCameraSelector(baseSelector, selectedExtensionMode)
            } else {
                selectedExtensionMode = -1
                baseSelector
            }

            val ultraFormats = runCatching {
                ImageCapture.getImageCaptureCapabilities(cameraProvider.getCameraInfo(selector))
                    .supportedOutputFormats
            }.getOrDefault(emptyList())
            ultraHdrSupported = Build.VERSION.SDK_INT >= 34 &&
                ultraFormats.contains(ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR)
            if (!ultraHdrSupported) ultraHdrRequested = false

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            val preferredSize = descriptor.preferredJpegSize()
            val captureBuilder = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setJpegQuality(100)
            if (preferredSize != null) {
                @Suppress("DEPRECATION")
                captureBuilder.setTargetResolution(preferredSize)
            }
            if (ultraHdrRequested && ultraHdrSupported && selectedExtensionMode < 0) {
                captureBuilder.setOutputFormat(ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR)
            }

            val capture = captureBuilder.build()
            activeCamera = cameraProvider.bindToLifecycle(this, selector, preview, capture)
            imageCapture = capture
            flashOn = false
            capture.flashMode = ImageCapture.FLASH_MODE_OFF
            refreshLensLabels()
            refreshZoom()
            refreshExposure()
            refreshFlash()
            statusView.text = "Камера ${descriptor.id} активна • ${if (ultraHdrRequested) "Ultra HDR" else "JPEG"}"
            refreshFeatureLabels()
            refreshProControlLabels()
        } catch (e: Exception) {
            activeCamera = null
            imageCapture = null
            statusView.text = "Не удалось открыть Camera ID ${descriptor.id}: ${e.message}"
        }
    }

    private fun buildBaseSelector(descriptor: CameraDescriptor): CameraSelector =
        CameraSelector.Builder().addCameraFilter { infos ->
            infos.filter { Camera2CameraInfo.from(it).cameraId == descriptor.id }
        }.build()

    private fun extensionModesForCurrentCamera(): List<Pair<Int, String>> {
        val descriptor = appCameras.getOrNull(selectedIndex) ?: return listOf(-1 to "обычный")
        val base = buildBaseSelector(descriptor)
        val manager = extensionsManager ?: return listOf(-1 to "обычный")
        val options = mutableListOf(-1 to "обычный")
        val candidates = listOf(
            ExtensionMode.AUTO to "AUTO",
            ExtensionMode.HDR to "HDR",
            ExtensionMode.NIGHT to "NIGHT",
            ExtensionMode.BOKEH to "PORTRAIT",
            ExtensionMode.FACE_RETOUCH to "FACE"
        )
        candidates.forEach { (mode, label) ->
            if (runCatching { manager.isExtensionAvailable(base, mode) }.getOrDefault(false)) {
                options += mode to label
            }
        }
        return options
    }

    private fun cycleExtensionMode() {
        val modes = extensionModesForCurrentCamera()
        val current = modes.indexOfFirst { it.first == selectedExtensionMode }.coerceAtLeast(0)
        selectedExtensionMode = modes[(current + 1) % modes.size].first
        if (selectedExtensionMode >= 0) ultraHdrRequested = false
        bindSelectedCamera()
    }

    private fun refreshFeatureLabels() {
        val current = extensionModesForCurrentCamera().firstOrNull { it.first == selectedExtensionMode }
        featureButton.text = "Режим: ${current?.second ?: "обычный"}"
        ultraHdrButton.isEnabled = ultraHdrSupported && selectedExtensionMode < 0
        ultraHdrButton.text = when {
            !ultraHdrSupported -> "Ultra HDR: нет"
            ultraHdrRequested -> "Ultra HDR: вкл."
            else -> "Ultra HDR: выкл."
        }
    }

    private fun toggleUltraHdr() {
        if (!ultraHdrSupported || selectedExtensionMode >= 0) {
            toast("Ultra HDR недоступен для текущего объектива или режима.")
            return
        }
        ultraHdrRequested = !ultraHdrRequested
        bindSelectedCamera()
    }

    private fun switchCamera() {
        if (appCameras.size < 2) {
            toast("CameraX видит только один доступный модуль.")
            return
        }
        selectedIndex = (selectedIndex + 1) % appCameras.size
        selectedExtensionMode = -1
        ultraHdrRequested = false
        bindSelectedCamera()
    }

    private fun capturePhoto() {
        val capture = imageCapture ?: run {
            toast("Камера ещё не готова.")
            return
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "POCO_$stamp.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/POCO Camera")
        }
        val output = ImageCapture.OutputFileOptions.Builder(
            contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ).build()
        statusView.text = "Съёмка…"
        capture.takePicture(output, mainExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                statusView.text = "Сохранено: ${result.savedUri ?: "Pictures/POCO Camera"}"
                toast("Фото сохранено")
                refreshLensLabels()
            }
            override fun onError(error: ImageCaptureException) {
                statusView.text = "Ошибка съёмки: ${error.message}"
                toast("Не удалось сохранить фото")
            }
        })
    }

    private fun toggleFlash() {
        val desc = appCameras.getOrNull(selectedIndex)
        if (desc?.flashAvailable != true) {
            toast("Вспышка не заявлена для этого объектива.")
            return
        }
        flashOn = !flashOn
        imageCapture?.flashMode =
            if (flashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
        refreshFlash()
    }

    private fun changeZoom(factor: Float) {
        val state = activeCamera?.cameraInfo?.zoomState?.value ?: return
        val ratio = (state.zoomRatio * factor).coerceIn(state.minZoomRatio, state.maxZoomRatio)
        activeCamera?.cameraControl?.setZoomRatio(ratio)
        zoomView.text = String.format(Locale.US, "%.1f×", ratio)
    }

    private fun refreshZoom() {
        val state = activeCamera?.cameraInfo?.zoomState?.value
        zoomView.text = state?.let { String.format(Locale.US, "%.1f×", it.zoomRatio) } ?: "—"
    }

    private fun changeExposure(delta: Int) {
        val active = activeCamera ?: return
        val state = active.cameraInfo.exposureState
        val range = state.exposureCompensationRange
        if (range.lower == range.upper) {
            toast("HAL не предоставляет экспокоррекцию.")
            return
        }
        val index = (state.exposureCompensationIndex + delta).coerceIn(range.lower, range.upper)
        active.cameraControl.setExposureCompensationIndex(index)
        evView.text = String.format(Locale.US, "EV %.1f", index * state.exposureCompensationStep.toFloat())
    }

    private fun refreshExposure() {
        val state = activeCamera?.cameraInfo?.exposureState
        evView.text = state?.let {
            String.format(Locale.US, "EV %.1f", it.exposureCompensationIndex * it.exposureCompensationStep.toFloat())
        } ?: "EV —"
    }

    private fun refreshFlash() {
        val supported = appCameras.getOrNull(selectedIndex)?.flashAvailable == true
        flashButton.isEnabled = supported
        flashButton.text = when {
            !supported -> "Вспышка: нет"
            flashOn -> "Вспышка: вкл."
            else -> "Вспышка: выкл."
        }
    }

    private fun refreshLensLabels() {
        val d = appCameras.getOrNull(selectedIndex) ?: return
        val focal = d.focalLengths?.joinToString("/") { String.format(Locale.US, "%.1f", it) }
            ?.takeIf { it.isNotBlank() }?.let { " • $it мм" } ?: ""
        val actual = imageCapture?.resolutionInfo?.resolution
        val resolution = actual?.let { "\\nФото ${it.width}×${it.height}" } ?: ""
        val pref = d.preferredJpegSize()?.let { "\\nЦель ${it.width}×${it.height}" } ?: ""
        lensView.text = "${d.friendlyName()} • ID ${d.id}$focal$resolution$pref"
        switchButton.text = "Объектив ${selectedIndex + 1}/${appCameras.size} ↻"
    }

    private fun exportReport() {
        val file = "poco-m8-pro-camera2-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.json"
        reportPicker.launch(file)
    }

    private fun writeReport(uri: Uri) {
        try {
            contentResolver.openOutputStream(uri)?.use {
                it.write(buildReport().toString(2).toByteArray(Charsets.UTF_8))
            } ?: throw IOException("Не удалось открыть файл")
            statusView.text = "Camera2 JSON сохранён. Отправь его для точной настройки."
            toast("Отчёт сохранён")
        } catch (e: Exception) {
            toast("Ошибка экспорта: ${e.message}")
        }
    }

    private fun buildReport(): JSONObject {
        val cameraJson = JSONArray()
        for (d in descriptors) {
            val c = runCatching { cameraManager.getCameraCharacteristics(d.id) }.getOrNull() ?: continue
            val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
            val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val jpeg = map?.getOutputSizes(ImageFormat.JPEG)?.map { "${it.width}x${it.height}" }.orEmpty()
            val raw = if (d.rawSupported) map?.getOutputSizes(ImageFormat.RAW_SENSOR)
                ?.map { "${it.width}x${it.height}" }.orEmpty() else emptyList()

            val item = JSONObject()
                .put("camera_id", d.id)
                .put("camera_x_available", d.cameraXAvailable)
                .put("lens_facing", facingName(d.facing))
                .put("hardware_level", hardwareLevelName(c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)))
                .put("flash_available", d.flashAvailable)
                .put("raw_capability", d.rawSupported)
                .put("physical_camera_ids", JSONArray(d.physicalCameraIds))
                .put("pixel_array_size", sizeJson(c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)))
                .put("active_array_size", rectJson(c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)))
                .put("pre_correction_active_array_size", rectJson(c.get(CameraCharacteristics.SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE)))
                .put("physical_sensor_size_mm", sizeFJson(c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)))
                .put("color_filter_arrangement", colorFilterName(c.get(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT)))
                .put("black_level_pattern_2x2", blackLevelJson(c.get(CameraCharacteristics.SENSOR_BLACK_LEVEL_PATTERN)))
                .put("sensor_white_level", c.get(CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL) ?: JSONObject.NULL)
                .put("sensor_orientation_degrees", c.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: JSONObject.NULL)
                .put("sensor_max_frame_duration_ns", c.get(CameraCharacteristics.SENSOR_INFO_MAX_FRAME_DURATION) ?: JSONObject.NULL)
                .put("focal_lengths_mm", floatArrayJson(d.focalLengths))
                .put("apertures_f", floatArrayJson(d.apertures))
                .put("minimum_focus_distance_diopters", c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: JSONObject.NULL)
                .put("ae_compensation_range", rangeJson(c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)))
                .put("exposure_time_range_ns", rangeJson(c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)))
                .put("sensitivity_iso_range", rangeJson(c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)))
                .put("available_capabilities", JSONArray().apply { caps.forEach { put(capabilityName(it)) } })
                .put("available_af_modes", intArrayJson(c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)))
                .put("available_ae_modes", intArrayJson(c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES)))
                .put("available_awb_modes", intArrayJson(c.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)))
                .put("optical_stabilization_modes", intArrayJson(c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)))
                .put("video_stabilization_modes", intArrayJson(c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)))
                .put("max_output_streams", JSONObject()
                    .put("raw", c.get(CameraCharacteristics.REQUEST_MAX_NUM_OUTPUT_RAW) ?: JSONObject.NULL)
                    .put("processed", c.get(CameraCharacteristics.REQUEST_MAX_NUM_OUTPUT_PROC) ?: JSONObject.NULL)
                    .put("processed_stalling", c.get(CameraCharacteristics.REQUEST_MAX_NUM_OUTPUT_PROC_STALLING) ?: JSONObject.NULL))
                .put("jpeg_output_sizes", stringArrayJson(jpeg))
                .put("bsg_config_preferred_jpeg_target", sizeJson(d.preferredJpegSize()))
                .put("raw_output_sizes", stringArrayJson(raw))
                .put("all_available_characteristics", allCharacteristicsJson(c))
            cameraJson.put(item)
        }

        val sensors = JSONArray()
        sensorManager.getSensorList(Sensor.TYPE_ALL).forEach { s ->
            sensors.put(JSONObject()
                .put("name", s.name)
                .put("vendor", s.vendor)
                .put("type", s.type)
                .put("type_string", s.stringType)
                .put("version", s.version)
                .put("maximum_range", s.maximumRange.toDouble())
                .put("resolution", s.resolution.toDouble())
                .put("power_ma", s.power.toDouble())
                .put("min_delay_us", s.minDelay)
                .put("max_delay_us", s.maxDelay)
                .put("reporting_mode", s.reportingMode)
                .put("wake_up", s.isWakeUpSensor))
        }

        return JSONObject()
            .put("schema", "poco-camera-lab-camera2-v1")
            .put("generated_at_utc", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date()))
            .put("device", JSONObject()
                .put("manufacturer", Build.MANUFACTURER)
                .put("brand", Build.BRAND)
                .put("model", Build.MODEL)
                .put("device", Build.DEVICE)
                .put("product", Build.PRODUCT)
                .put("hardware", Build.HARDWARE)
                .put("fingerprint", Build.FINGERPRINT)
                .put("android_release", Build.VERSION.RELEASE)
                .put("sdk_int", Build.VERSION.SDK_INT))
            .put("camerax_camera_ids", stringArrayJson(appCameras.map { it.id }))
            .put("camera2_cameras", cameraJson)
            .put("android_sensors", sensors)
            .put("interpretation", "Camera2 metadata reflects values exposed by this firmware. It generally does not disclose the physical sensor part number.")
    }

    private fun allCharacteristicsJson(c: CameraCharacteristics): JSONObject {
        val values = JSONObject()
        for (key in c.keys) {
            @Suppress("UNCHECKED_CAST")
            val v = try {
                c.get(key as CameraCharacteristics.Key<Any>)
            } catch (e: Throwable) {
                values.put(key.name, JSONObject().put("read_error", e.javaClass.simpleName))
                continue
            }
            values.put(key.name, jsonValue(v))
        }
        return values
    }

    private fun jsonValue(v: Any?): Any = when (v) {
        null -> JSONObject.NULL
        is String, is Boolean, is Int, is Long, is Double -> v
        is Float -> v.toDouble()
        is Byte -> v.toInt()
        is IntArray -> intArrayJson(v)
        is FloatArray -> floatArrayJson(v)
        is LongArray -> JSONArray().apply { v.forEach { put(it) } }
        is BooleanArray -> JSONArray().apply { v.forEach { put(it) } }
        is Size -> sizeJson(v)
        is SizeF -> sizeFJson(v)
        is Rect -> rectJson(v)
        is Range<*> -> rangeJson(v)
        is Rational -> JSONObject().put("numerator", v.numerator).put("denominator", v.denominator)
        is BlackLevelPattern -> blackLevelJson(v)
        is Array<*> -> JSONArray().apply { v.forEach { put(jsonValue(it)) } }
        else -> v.toString()
    }

    private fun capabilityName(value: Int): String = when (value) {
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE -> "BACKWARD_COMPATIBLE"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR -> "MANUAL_SENSOR"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING -> "MANUAL_POST_PROCESSING"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW -> "RAW"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE -> "BURST_CAPTURE"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_YUV_REPROCESSING -> "YUV_REPROCESSING"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_PRIVATE_REPROCESSING -> "PRIVATE_REPROCESSING"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA -> "LOGICAL_MULTI_CAMERA"
        CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT -> "DEPTH_OUTPUT"
        else -> "UNKNOWN_$value"
    }

    private fun facingName(value: Int?): String = when (value) {
        CameraCharacteristics.LENS_FACING_BACK -> "BACK"
        CameraCharacteristics.LENS_FACING_FRONT -> "FRONT"
        CameraCharacteristics.LENS_FACING_EXTERNAL -> "EXTERNAL"
        else -> "UNKNOWN"
    }

    private fun colorFilterName(value: Int?): String = when (value) {
        CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_RGGB -> "RGGB"
        CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_GRBG -> "GRBG"
        CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_GBRG -> "GBRG"
        CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_BGGR -> "BGGR"
        CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_RGB -> "RGB"
        CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_MONO -> "MONO"
        else -> value?.toString() ?: "UNKNOWN"
    }

    private fun hardwareLevelName(value: Int?): String = when (value) {
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
        else -> "UNKNOWN"
    }

    private fun sizeJson(v: Size?): Any = v?.let { JSONObject().put("width", it.width).put("height", it.height) } ?: JSONObject.NULL
    private fun sizeFJson(v: SizeF?): Any = v?.let { JSONObject().put("width_mm", it.width).put("height_mm", it.height) } ?: JSONObject.NULL
    private fun rectJson(v: Rect?): Any = v?.let {
        JSONObject().put("left", it.left).put("top", it.top).put("right", it.right).put("bottom", it.bottom)
            .put("width", it.width()).put("height", it.height())
    } ?: JSONObject.NULL
    private fun rangeJson(v: Range<*>?): Any = v?.let { JSONArray().put(it.lower).put(it.upper) } ?: JSONObject.NULL
    private fun blackLevelJson(v: BlackLevelPattern?): Any = v?.let {
        JSONArray().apply {
            for (y in 0..1) put(JSONArray().apply {
                for (x in 0..1) put(it.getOffsetForIndex(x, y))
            })
        }
    } ?: JSONObject.NULL
    private fun floatArrayJson(v: FloatArray?): JSONArray = JSONArray().apply { v?.forEach { put(it.toDouble()) } }
    private fun intArrayJson(v: IntArray?): JSONArray = JSONArray().apply { v?.forEach { put(it) } }
    private fun stringArrayJson(v: List<String>): JSONArray = JSONArray().apply { v.forEach { put(it) } }

    private fun CameraDescriptor.preferredJpegSize(): Size? = when (facing) {
        CameraCharacteristics.LENS_FACING_FRONT -> Size(3264, 2448)
        CameraCharacteristics.LENS_FACING_BACK -> Size(4096, 3072)
        else -> null
    }

    private fun CameraDescriptor.friendlyName(): String {
        if (facing == CameraCharacteristics.LENS_FACING_FRONT) return "Фронтальная"
        if (facing == CameraCharacteristics.LENS_FACING_EXTERNAL) return "Внешняя камера"
        return if ((focalLengths?.minOrNull() ?: 99f) < 3f) "Широкая / сверхширокая" else "Основная / задняя"
    }

    private fun text(value: String, size: Float) = TextView(this).apply {
        text = value
        setTextColor(Color.WHITE)
        textSize = size
        gravity = Gravity.CENTER
    }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    private fun button(label: String, size: Float = 12f, onClick: () -> Unit) =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = size
            setOnClickListener { onClick() }
        }

    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )
    private fun weightParams(weight: Float) = LinearLayout.LayoutParams(0, dp(48), weight).apply {
        setMargins(dp(2), dp(1), dp(2), dp(1))
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun toast(value: String) = Toast.makeText(this, value, Toast.LENGTH_SHORT).show()

    private data class CameraDescriptor(
        val id: String,
        val facing: Int?,
        val focalLengths: FloatArray?,
        val apertures: FloatArray?,
        val flashAvailable: Boolean,
        val rawSupported: Boolean,
        val cameraXAvailable: Boolean,
        val physicalCameraIds: List<String>,
        val jpegSizes: List<Size>,
        val manualSensorSupported: Boolean,
        val isoRange: Range<Int>?,
        val exposureTimeRange: Range<Long>?,
        val minimumFocusDistance: Float,
        val availableAwbModes: IntArray,
        val depthOutputSupported: Boolean
    )
}
