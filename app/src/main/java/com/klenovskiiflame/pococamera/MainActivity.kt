package com.klenovskiiflame.pococamera

import android.Manifest
import android.content.ContentValues
import android.content.Intent
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Rect
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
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
import android.graphics.drawable.GradientDrawable
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.SeekBar
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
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
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.ZoomState
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.FocusMeteringAction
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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Observer
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.sqrt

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
    private lateinit var evHelpView: TextView
    private lateinit var switchButton: TextView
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
    private lateinit var gridButton: Button
    private lateinit var levelButton: Button
    private lateinit var videoQualityButton: Button
    private lateinit var videoAudioButton: Button
    private lateinit var overlayView: CameraOverlayView
    private lateinit var shutterView: TextView
    private lateinit var thumbnailButton: ImageView
    private lateinit var lensContainer: LinearLayout
    private lateinit var zoomSlider: SeekBar
    private lateinit var zoomReadout: TextView
    private lateinit var modeContainer: LinearLayout
    private lateinit var moreMenuControls: LinearLayout
    private val zoomButtons = mutableListOf<Button>()
    private val lensButtons = mutableListOf<Button>()
    private var currentLensOptions: List<LensOption> = emptyList()
    private val modeButtons = linkedMapOf<String, Button>()
    private var selectedUiMode = "PHOTO"
    private var selectedZoomPreset = 1f
    private var selectedLensBase = 1f
    private var selectedLensKey = "main"
    private var pendingCameraZoomRatio = 1f
    private var applyZoomAfterBind = false
    private var observedCameraInfo: CameraInfo? = null
    private val zoomStateObserver = Observer<ZoomState> { state ->
        if (applyZoomAfterBind) {
            applyZoomAfterBind = false
            val requested = pendingCameraZoomRatio.coerceIn(state.minZoomRatio, state.maxZoomRatio)
            if (kotlin.math.abs(state.zoomRatio - requested) > 0.015f) {
                activeCamera?.cameraControl?.setZoomRatio(requested)
            }
        }
        updateZoomUi(state)
        refreshLensSelector()
    }
    private var suppressZoomSlider = false
    private lateinit var scaleGestureDetector: ScaleGestureDetector
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var touchStartAt = 0L
    private var pinchZoomRatio = 1f
    private var zoomGestureOccurred = false
    private var latestPhotoUri: Uri? = null

    private val cameraManager: CameraManager
        get() = getSystemService(CAMERA_SERVICE) as CameraManager
    private val sensorManager: SensorManager
        get() = getSystemService(SENSOR_SERVICE) as SensorManager
    private val rotationSensor: Sensor? by lazy {
        sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    }
    private val rotationMatrix = FloatArray(9)
    private val displayRotationMatrix = FloatArray(9)
    private var filteredRollDegrees: Float? = null
    private var gridEnabled = false
    private var levelEnabled = false
    private val rotationListener = object : SensorEventListener {
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

        override fun onSensorChanged(event: SensorEvent) {
            if (!levelEnabled) return
            if (event.sensor.type != Sensor.TYPE_ROTATION_VECTOR &&
                event.sensor.type != Sensor.TYPE_GAME_ROTATION_VECTOR
            ) return

            SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
            @Suppress("DEPRECATION")
            val axes = when (windowManager.defaultDisplay.rotation) {
                Surface.ROTATION_90 ->
                    SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                Surface.ROTATION_180 ->
                    SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                Surface.ROTATION_270 ->
                    SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
            }
            if (!SensorManager.remapCoordinateSystem(
                    rotationMatrix, axes.first, axes.second, displayRotationMatrix
                )
            ) return

            // R maps display-device coordinates to the world frame. The final
            // row of Rᵀ is gravity expressed in display coordinates.
            val gravityX = displayRotationMatrix[6]
            val gravityY = displayRotationMatrix[7]
            if (sqrt(gravityX * gravityX + gravityY * gravityY) < 0.18f) return

            // The horizon is perpendicular to projected gravity. Treat the
            // guide as a 180°-periodic line, then apply a circular low-pass.
            var raw = Math.toDegrees(
                atan2(gravityX.toDouble(), -gravityY.toDouble())
            ).toFloat()
            raw = wrapHorizonAngle(raw)

            val previous = filteredRollDegrees
            val smoothed = if (previous == null) raw else {
                val shortestLineDelta = wrapHorizonAngle(raw - previous)
                wrapHorizonAngle(previous + 0.22f * shortestLineDelta)
            }
            filteredRollDegrees = smoothed
            if (::overlayView.isInitialized) overlayView.updateRoll(smoothed)
        }
    }

    private var provider: ProcessCameraProvider? = null
    private var activeCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var descriptors: List<CameraDescriptor> = emptyList()
    private var appCameras: List<CameraDescriptor> = emptyList()
    private var selectedIndex = 0
    private var flashOn = false
    private var flashModeIndex = 0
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
    private var selectedVideoQuality: Quality = Quality.FHD
    private var videoAudioEnabled = true
    private var nightSceneModeApplied = false
    private var lowLightBoostApplied = false
    private val rawDngCapture by lazy { RawDngCapture(this) }
    private val mainHandler = Handler(Looper.getMainLooper())

    private val uiExecutor by lazy { ContextCompat.getMainExecutor(this) }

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

    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_VOLUME_UP ||
            keyCode == android.view.KeyEvent.KEYCODE_VOLUME_DOWN
        ) {
            capturePhoto()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onResume() {
        super.onResume()
        rotationSensor?.let {
            sensorManager.registerListener(rotationListener, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onPause() {
        sensorManager.unregisterListener(rotationListener)
        super.onPause()
    }

    override fun onDestroy() {
        activeRecording?.stop()
        provider?.unbindAll()
        observedCameraInfo?.zoomState?.removeObserver(zoomStateObserver)
        observedCameraInfo = null
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun buildUi() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            isFocusableInTouchMode = true
        }

        previewView = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        }
        scaleGestureDetector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                    pinchZoomRatio = activeCamera?.cameraInfo?.zoomState?.value?.zoomRatio ?: 1f
                    zoomGestureOccurred = true
                    return activeCamera != null
                }

                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val state = activeCamera?.cameraInfo?.zoomState?.value ?: return false
                    pinchZoomRatio = (pinchZoomRatio * detector.scaleFactor)
                        .coerceIn(state.minZoomRatio, state.maxZoomRatio)
                    applyCameraZoomRatio(pinchZoomRatio)
                    return true
                }
            }
        )
        previewView.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchStartX = event.x
                    touchStartY = event.y
                    touchStartAt = event.eventTime
                    zoomGestureOccurred = false
                }
                MotionEvent.ACTION_POINTER_DOWN -> zoomGestureOccurred = true
            }
            scaleGestureDetector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - touchStartX
                    val dy = event.y - touchStartY
                    val isTap = !zoomGestureOccurred &&
                        dx * dx + dy * dy < dp(18) * dp(18) &&
                        event.eventTime - touchStartAt < 500L
                    if (isTap) {
                        val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                        val action = FocusMeteringAction.Builder(
                            point,
                            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
                        ).setAutoCancelDuration(3, TimeUnit.SECONDS).build()
                        activeCamera?.cameraControl?.startFocusAndMetering(action)
                        statusView.text = "Фокус / экспозиция"
                    }
                    zoomGestureOccurred = false
                }
                MotionEvent.ACTION_CANCEL -> zoomGestureOccurred = false
            }
            true
        }

        val previewLayer = FrameLayout(this)
        previewLayer.addView(
            previewView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        overlayView = CameraOverlayView(this)
        previewLayer.addView(
            overlayView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        root.addView(
            previewLayer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        val topPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(6))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(218, 0, 0, 0), Color.argb(0, 0, 0, 0))
            )
        }

        val topRow = row()
        flashButton = cameraPill("⚡ Авто") { toggleFlash() }
        topRow.addView(flashButton, weightParams(1f))
        featureButton = cameraPill("Режим") {
            if (selectedUiMode == "VIDEO") showVideoQualityDialog() else cycleExtensionMode()
        }
        topRow.addView(featureButton, weightParams(1f))
        val gridQuickButton = cameraPill("▦") { toggleGrid() }
        topRow.addView(gridQuickButton, LinearLayout.LayoutParams(dp(48), dp(44)))
        val settingsButton = cameraPill("⚙") { showMoreMenu() }
        topRow.addView(settingsButton, LinearLayout.LayoutParams(dp(48), dp(44)))
        topPanel.addView(topRow)

        lensView = text("POCO CAMERA", 12f).apply {
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(5), dp(6), dp(5))
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.argb(75, 0, 0, 0), dp(14))
        }
        val lensParams = matchWrap().apply {
            topMargin = dp(7)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        topPanel.addView(lensView, lensParams)

        root.addView(
            topPanel,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            ).apply {
                topMargin = dp(30)
            }
        )

        val bottomPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(12), dp(16), dp(12), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(0, 0, 0, 0), Color.argb(220, 0, 0, 0), Color.argb(245, 0, 0, 0))
            ).apply {
                cornerRadii = floatArrayOf(
                    dp(24).toFloat(), dp(24).toFloat(),
                    dp(24).toFloat(), dp(24).toFloat(),
                    0f, 0f, 0f, 0f
                )
            }
        }

        lensContainer = row().apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(2))
        }
        bottomPanel.addView(
            lensContainer,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42))
        )

        val zoomControlRow = row().apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(8), 0)
        }
        zoomReadout = text("1.0×", 14f).apply {
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        zoomControlRow.addView(zoomReadout, LinearLayout.LayoutParams(dp(58), dp(40)))
        zoomSlider = SeekBar(this).apply {
            max = 1000
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(157, 199, 255))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser && !suppressZoomSlider) {
                        setCameraLinearZoom(progress)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        zoomControlRow.addView(
            zoomSlider,
            LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                setMargins(dp(4), 0, dp(4), 0)
            }
        )
        bottomPanel.addView(
            zoomControlRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44))
        )

        val quickZoomRow = row().apply { gravity = Gravity.CENTER }
        listOf(2f, 5f).forEach { zoom ->
            val chip = cameraPill(String.format(Locale.US, "%.0f×", zoom), zoom == 1f) {
                selectZoomPreset(zoom)
            }
            zoomButtons.add(chip)
            quickZoomRow.addView(
                chip,
                LinearLayout.LayoutParams(dp(58), dp(34)).apply {
                    setMargins(dp(4), 0, dp(4), 0)
                }
            )
        }
        bottomPanel.addView(
            quickZoomRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38))
        )

        val modeScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = ViewGroup.OVER_SCROLL_NEVER
        }
        modeContainer = row().apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
        }
        val modes = listOf(
            "NIGHT" to "Ночь",
            "PORTRAIT" to "Портрет",
            "PHOTO" to "Фото",
            "VIDEO" to "Видео",
            "MORE" to "Ещё"
        )
        modes.forEach { (key, label) ->
            val chip = cameraPill(label, key == selectedUiMode) {
                selectUiMode(key)
            }
            modeButtons[key] = chip
            modeContainer.addView(
                chip,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)).apply {
                    setMargins(dp(5), 0, dp(5), 0)
                }
            )
        }
        modeScroll.addView(modeContainer)
        bottomPanel.addView(
            modeScroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(56)
            )
        )

        val shutterRow = row().apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(3), dp(12), dp(5))
        }
        thumbnailButton = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Последний снимок"
            background = roundedBackground(Color.argb(155, 35, 35, 35), dp(32))
            clipToOutline = true
            setOnClickListener { openLatestPhoto() }
            setImageResource(android.R.drawable.ic_menu_gallery)
            imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
        }
        shutterRow.addView(
            thumbnailButton,
            LinearLayout.LayoutParams(dp(56), dp(56)).apply {
                weight = 1f
                gravity = Gravity.CENTER
            }
        )

        shutterView = TextView(this).apply {
            text = " "
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
                setStroke(dp(5), Color.WHITE)
            }
            setOnClickListener {
                when (selectedUiMode) {
                    "VIDEO" -> toggleVideoRecording()
                    else -> capturePhoto()
                }
            }
        }
        val shutterOuter = FrameLayout(this).apply {
            background = roundedBackground(Color.TRANSPARENT, dp(48)).apply {
                setStroke(dp(2), Color.WHITE)
            }
            setPadding(dp(5), dp(5), dp(5), dp(5))
            addView(shutterView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        shutterRow.addView(
            shutterOuter,
            LinearLayout.LayoutParams(dp(82), dp(82)).apply {
                gravity = Gravity.CENTER
            }
        )

        switchButton = TextView(this).apply {
            text = "⟳"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.argb(155, 35, 35, 35), dp(32))
            setOnClickListener { switchFacing() }
        }
        shutterRow.addView(
            switchButton,
            LinearLayout.LayoutParams(dp(56), dp(56)).apply {
                weight = 1f
                gravity = Gravity.CENTER
            }
        )
        bottomPanel.addView(shutterRow)

        val exposurePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(2))
        }
        val exposureRow = row().apply { gravity = Gravity.CENTER }
        exposureRow.addView(cameraPill("−") { changeExposure(-1) },
            LinearLayout.LayoutParams(dp(46), dp(40)))
        evView = text("Яркость 0.0", 13f).apply {
            setTextColor(Color.WHITE)
            background = roundedBackground(Color.argb(150, 25, 27, 31), dp(20))
            gravity = Gravity.CENTER
            isClickable = true
            contentDescription = "Поправка экспозиции. Нажми для объяснения, удерживай для сброса."
            setOnClickListener { showExposureHelp() }
            setOnLongClickListener {
                resetExposure()
                true
            }
        }
        exposureRow.addView(evView, LinearLayout.LayoutParams(dp(142), dp(40)))
        exposureRow.addView(cameraPill("+") { changeExposure(1) },
            LinearLayout.LayoutParams(dp(46), dp(40)))
        exposurePanel.addView(exposureRow)
        evHelpView = text("− темнее     •     + светлее     •     0 — без поправки", 9.5f).apply {
            setTextColor(Color.argb(190, 235, 235, 235))
            setPadding(0, dp(2), 0, 0)
        }
        exposurePanel.addView(evHelpView)
        bottomPanel.addView(exposurePanel, matchWrap())

        statusView = text("POCO CAMERA LAB", 10f).apply {
            setTextColor(Color.argb(190, 255, 255, 255))
            setPadding(0, dp(7), 0, 0)
        }

        root.addView(
            bottomPanel,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val topParams = topPanel.layoutParams as FrameLayout.LayoutParams
            topParams.topMargin = bars.top + dp(6)
            topPanel.layoutParams = topParams
            bottomPanel.setPadding(dp(12), dp(16), dp(12), bars.bottom + dp(8))
            insets
        }

        buildMoreMenuControls()
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun cameraPill(
        label: String,
        selected: Boolean = false,
        action: () -> Unit
    ): Button = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 12.5f
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        setTextColor(if (selected) Color.rgb(17, 26, 38) else Color.rgb(246, 247, 250))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(if (selected) Color.rgb(176, 208, 255) else Color.argb(208, 39, 42, 48))
            cornerRadius = dp(24).toFloat()
            if (!selected) setStroke(dp(1), Color.argb(55, 255, 255, 255))
        }
        stateListAnimator = null
        minHeight = dp(40)
        minimumHeight = dp(40)
        minWidth = dp(42)
        minimumWidth = dp(42)
        setPadding(dp(12), 0, dp(12), 0)
        setOnClickListener { action() }
    }

    private fun roundedBackground(color: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    private fun buildMoreMenuControls() {
        moreMenuControls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(14))
        }

        fun addSection(title: String, description: String) {
            val heading = TextView(this).apply {
                text = title
                setTextColor(Color.rgb(190, 210, 230))
                textSize = 11f
                setTypeface(null, android.graphics.Typeface.BOLD)
                letterSpacing = 0.08f
                setPadding(dp(3), dp(14), dp(3), dp(3))
            }
            moreMenuControls.addView(heading, matchWrap())
            val sub = TextView(this).apply {
                text = description
                setTextColor(Color.rgb(165, 165, 170))
                textSize = 11f
                setPadding(dp(3), 0, dp(3), dp(8))
            }
            moreMenuControls.addView(sub, matchWrap())
        }

        fun addSetting(
            title: String,
            description: String,
            value: String,
            action: () -> Unit
        ): Button {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(8), dp(8), dp(8))
                background = roundedBackground(Color.rgb(34, 36, 41), dp(14))
            }
            val copy = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val name = TextView(this).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 13f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val explanation = TextView(this).apply {
                text = description
                setTextColor(Color.rgb(180, 183, 190))
                textSize = 10.5f
                setPadding(0, dp(3), dp(5), 0)
            }
            copy.addView(name, matchWrap())
            copy.addView(explanation, matchWrap())
            card.addView(copy, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val actionButton = cameraPill(value) { action() }.apply {
                textSize = 10f
                minWidth = dp(78)
                setPadding(dp(8), 0, dp(8), 0)
            }
            card.addView(
                actionButton,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42))
            )
            moreMenuControls.addView(
                card,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { bottomMargin = dp(6) }
            )
            return actionButton
        }

        addSection("ФОТО", "Как сохранить снимок и когда срабатывать затвору.")
        timerButton = addSetting(
            "Автоспуск",
            "Камера делает снимок через 3 или 10 секунд.",
            "Выкл.",
            ::cycleTimer
        )
        rawButton = addSetting(
            "RAW / DNG",
            "Файл с минимальной обработкой. Нужен для последующей ручной обработки.",
            "Снять RAW",
            ::captureRawDng
        )
        ultraHdrButton = addSetting(
            "Ultra HDR",
            "Расширенная яркость и детали в светах. Работает только на совместимых камерах.",
            "Выключен",
            ::toggleUltraHdr
        )
        bracketButton = addSetting(
            "Эксповилка 3 кадра",
            "Сохранить три фото с разной яркостью: темнее, обычно и светлее.",
            "Снять 3",
            ::captureBracket
        )
        burstButton = addSetting(
            "Серия фотографий",
            "Сделать пять последовательных кадров.",
            "×5 кадров",
            ::captureBurst
        )

        addSection("КОМПОЗИЦИЯ", "Вспомогательные линии видны только на экране и не попадают в фото.")
        gridButton = addSetting(
            "Сетка третей",
            "Помогает ровно расположить горизонт и объект в кадре.",
            "Выключена",
            ::toggleGrid
        )
        levelButton = addSetting(
            "Электронный уровень",
            "Показывает наклон телефона в градусах. Зелёный цвет означает, что кадр ровный.",
            "Включить",
            ::toggleLevel
        )

        addSection("PRO • РУЧНЫЕ НАСТРОЙКИ", "Для тех случаев, когда автоматика камеры не даёт нужный результат.")
        manualButton = addSetting(
            "ISO и выдержка",
            "ISO отвечает за чувствительность, выдержка — за время съёмки. Повышение ISO добавляет шум.",
            "Авто",
            ::cycleManualPreset
        )
        whiteBalanceButton = addSetting(
            "Баланс белого",
            "Меняет оттенок изображения: авто, лампа, дневной свет, облачно и другие режимы.",
            "Авто",
            ::cycleWhiteBalance
        )
        focusButton = addSetting(
            "Ручной фокус",
            "Позволяет выбрать дальний, средний или близкий фокус вместо автофокуса.",
            "Авто",
            ::cycleManualFocus
        )

        addSection("НОЧНАЯ СЪЁМКА", "Ночная обработка зависит от прошивки. Подсветка предпросмотра помогает видеть кадр, но не делает многокадровый ночной снимок.")
        addSetting(
            "Как работает режим «Ночь»",
            "Приоритет: фирменный ночной режим камеры, затем штатная ночная сцена, затем подсветка предпросмотра. Если ничего не предоставлено, снимок будет обычным.",
            if (selectedExtensionMode == ExtensionMode.NIGHT) "HAL" else if (lowLightBoostApplied) "Экран" else if (nightSceneModeApplied) "Сцена" else "Авто",
            {
                AlertDialog.Builder(this)
                    .setTitle("Что делает режим «Ночь»")
                    .setMessage("Приложение сначала ищет ночной режим, который предоставляет прошивка. На Android 15+ может включить Low Light Boost — он осветляет только предпросмотр и видео. Если HAL не даёт ночную обработку для фото, снимок будет обычным. Это не Google Night Sight.")
                    .setPositiveButton("Понятно", null)
                    .show()
            }
        )

        addSection("ВИДЕО", "Разрешение влияет на детализацию и размер файла. Частоту кадров выбирает камера.")
        videoQualityButton = addSetting(
            "Разрешение записи",
            "Выбери максимальное разрешение, которое поддерживает текущий объектив.",
            videoQualityLabel(selectedVideoQuality),
            ::showVideoQualityDialog
        )
        videoAudioButton = addSetting(
            "Звук в видео",
            "Записывать ли звук с микрофона вместе с видео.",
            if (videoAudioEnabled) "Включён" else "Выключен",
            ::toggleVideoAudio
        )
        videoButton = addSetting(
            "Запись видео",
            "Начать или остановить запись с выбранным разрешением.",
            "Начать",
            ::toggleVideoRecording
        )

        addSection("СИСТЕМА", "Сведения о камерах и возможностях прошивки телефона.")
        addSetting(
            "Отчёт Camera2",
            "Сохранить технический отчёт, чтобы проверить доступные объективы и режимы.",
            "Экспорт JSON",
            ::exportReport
        )
    }

    private fun showMoreMenu() {
        (moreMenuControls.parent as? ViewGroup)?.removeView(moreMenuControls)
        val scroll = ScrollView(this).apply {
            addView(moreMenuControls)
            isFillViewport = false
            overScrollMode = ViewGroup.OVER_SCROLL_NEVER
        }
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(8))
            background = roundedBackground(Color.rgb(22, 23, 27), dp(22))
        }
        val heading = TextView(this).apply {
            text = "Настройки камеры"
            setTextColor(Color.WHITE)
            textSize = 20f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(dp(4), dp(4), dp(4), dp(2))
        }
        val explanation = TextView(this).apply {
            text = "Каждый пункт подписан: что он меняет и когда нужен."
            setTextColor(Color.rgb(175, 178, 185))
            textSize = 11f
            setPadding(dp(4), 0, dp(4), dp(10))
        }
        sheet.addView(heading, matchWrap())
        sheet.addView(explanation, matchWrap())
        sheet.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        val dialog = AlertDialog.Builder(this)
            .setView(sheet)
            .setPositiveButton("Готово", null)
            .create()
        dialog.show()
        dialog.window?.setBackgroundDrawable(roundedBackground(Color.rgb(22, 23, 27), dp(22)))
        dialog.window?.setLayout(
            resources.displayMetrics.widthPixels - dp(20),
            (resources.displayMetrics.heightPixels * 0.84f).toInt()
        )
        refreshSettingsLabels()
    }

    private fun refreshSettingsLabels() {
        if (!::videoQualityButton.isInitialized) return
        timerButton.text = when (timerSeconds) {
            0 -> "Выкл."
            else -> timerSeconds.toString() + " с"
        }
        gridButton.text = if (gridEnabled) "Включена" else "Выключена"
        levelButton.text = if (levelEnabled) "Включён" else "Выключен"
        videoQualityButton.text = videoQualityLabel(selectedVideoQuality)
        videoAudioButton.text = if (videoAudioEnabled) "Включён" else "Выключен"
        if (activeRecording != null) {
            videoButton.text = "Остановить"
        } else {
            videoButton.text = "Начать"
        }
    }

    private fun toggleVideoAudio() {
        videoAudioEnabled = !videoAudioEnabled
        if (::videoAudioButton.isInitialized) {
            videoAudioButton.text = if (videoAudioEnabled) "Включён" else "Выключен"
        }
    }

    private fun selectUiMode(mode: String) {
        if (mode == "MORE") {
            showMoreMenu()
            return
        }

        var requestedExtension = -1
        var targetCameraIndex = selectedIndex
        when (mode) {
            "NIGHT" -> {
                val nightCamera = findCameraWithExtension(ExtensionMode.NIGHT)
                if (nightCamera != null) {
                    targetCameraIndex = nightCamera
                    requestedExtension = ExtensionMode.NIGHT
                } else {
                    // Stay in Night mode: some firmware exposes a Camera2
                    // night scene even when CameraX OEM Extensions are absent.
                    requestedExtension = -1
                    toast("Ночь: проверю штатную ночную сцену камеры. Это не Google Night Sight.")
                }
            }
            "PORTRAIT" -> {
                val portraitCamera = findCameraWithExtension(ExtensionMode.BOKEH)
                if (portraitCamera == null) {
                    toast("Портретное размытие не предоставлено прошивкой для доступных камер.")
                    return
                }
                targetCameraIndex = portraitCamera
                requestedExtension = ExtensionMode.BOKEH
            }
            else -> requestedExtension = -1
        }

        if (mode != selectedUiMode && activeRecording != null) {
            activeRecording?.stop()
        }
        selectedIndex = targetCameraIndex
        if (mode == "NIGHT" || mode == "PORTRAIT") {
            val descriptor = appCameras.getOrNull(selectedIndex)
            if (descriptor?.facing == CameraCharacteristics.LENS_FACING_BACK) {
                selectedLensKey = "main"
                selectedLensBase = 1f
                pendingCameraZoomRatio = 1f
            }
        }
        selectedUiMode = mode
        selectedExtensionMode = requestedExtension
        if (mode != "PHOTO") ultraHdrRequested = false
        if (mode == "VIDEO") {
            selectedExtensionMode = -1
        }
        refreshModeButtons()
        refreshShutterStyle()
        refreshFeatureLabels()
        bindSelectedCamera()
    }

    private fun refreshModeButtons() {
        modeButtons.forEach { (key, button) ->
            val selected = key == selectedUiMode
            button.setTextColor(if (selected) Color.rgb(15, 25, 38) else Color.WHITE)
            button.background = roundedBackground(
                if (selected) Color.rgb(157, 199, 255) else Color.argb(120, 25, 25, 25),
                dp(22)
            )
        }
    }

    private fun findCameraWithExtension(mode: Int): Int? {
        val manager = extensionsManager ?: return null
        val order = appCameras.indices.sortedWith(
            compareBy<Int> {
                if (appCameras[it].facing == CameraCharacteristics.LENS_FACING_BACK) 0 else 1
            }.thenByDescending {
                appCameras[it].focalLengths?.maxOrNull() ?: Float.MIN_VALUE
            }
        )
        return order.firstOrNull { index ->
            runCatching {
                manager.isExtensionAvailable(buildBaseSelector(appCameras[index]), mode)
            }.getOrDefault(false)
        }
    }

    private fun refreshShutterStyle() {
        if (!::shutterView.isInitialized) return
        if (selectedUiMode == "VIDEO") {
            shutterView.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(235, 65, 65))
                setStroke(dp(5), Color.WHITE)
            }
            shutterView.text = " "
        } else {
            shutterView.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
                setStroke(dp(5), Color.WHITE)
            }
        }
    }

    private fun availableLensOptions(): List<LensOption> {
        val rear = appCameras.mapIndexedNotNull { index, descriptor ->
            if (descriptor.facing == CameraCharacteristics.LENS_FACING_BACK) index to descriptor else null
        }
        if (rear.isEmpty()) return emptyList()

        // Separate Camera2/CameraX IDs are the most reliable path when the
        // vendor HAL exposes rear sensors independently.
        if (rear.size >= 2) {
            val widePair = rear.minByOrNull {
                it.second.focalLengths?.minOrNull() ?: Float.MAX_VALUE
            }
            val mainPair = rear.maxByOrNull {
                it.second.focalLengths?.maxOrNull() ?: Float.MIN_VALUE
            }
            val wideFocal = widePair?.second?.focalLengths?.minOrNull()
            val mainFocal = mainPair?.second?.focalLengths?.maxOrNull()
            if (widePair != null && mainPair != null &&
                widePair.first != mainPair.first && wideFocal != null &&
                mainFocal != null && wideFocal < mainFocal * 0.85f
            ) {
                return listOf(
                    LensOption(widePair.first, "0.6×", 0.6f, "wide", false),
                    LensOption(mainPair.first, "1×", 1f, "main", false)
                )
            }
        }

        // If Xiaomi publishes one logical rear camera, CameraX exposes the
        // physical sensor metadata and its intrinsic zoom ratio.
        val current = appCameras.getOrNull(selectedIndex)
        val info = if (current?.facing == CameraCharacteristics.LENS_FACING_BACK) {
            activeCamera?.cameraInfo
        } else null
        val state = info?.zoomState?.value
        if (info != null && state != null) {
            val physicalWideRatio = runCatching {
                info.physicalCameraInfos
                    .map { it.intrinsicZoomRatio }
                    .filter { it in 0.25f..0.95f }
                    .minOrNull()
            }.getOrNull()
            val wideStep = physicalWideRatio
                ?.takeIf { it >= state.minZoomRatio - 0.02f }
                ?: state.minZoomRatio.takeIf { it < 0.95f }
            if (wideStep != null && wideStep < 0.95f) {
                val label = String.format(Locale.US, "%.1f×", wideStep)
                return listOf(
                    LensOption(selectedIndex, label, wideStep, "wide", true),
                    LensOption(selectedIndex, "1×", 1f, "main", true)
                )
            }
        }

        val main = rear.maxByOrNull {
            it.second.focalLengths?.maxOrNull() ?: Float.MIN_VALUE
        } ?: return emptyList()
        return listOf(LensOption(main.first, "1×", 1f, "main", false))
    }

    private fun refreshLensSelector() {
        if (!::lensContainer.isInitialized) return
        val current = appCameras.getOrNull(selectedIndex)
        if (current?.facing != CameraCharacteristics.LENS_FACING_BACK) {
            lensContainer.visibility = android.view.View.GONE
            return
        }
        lensContainer.visibility = android.view.View.VISIBLE
        val options = availableLensOptions()
        if (options != currentLensOptions) {
            lensContainer.removeAllViews()
            lensButtons.clear()
            currentLensOptions = options
            val caption = text("ОБЪЕКТИВ", 9f).apply {
                setTextColor(Color.argb(175, 235, 235, 235))
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            lensContainer.addView(
                caption,
                LinearLayout.LayoutParams(dp(54), dp(36)).apply {
                    setMargins(0, 0, dp(4), 0)
                }
            )
            options.forEach { option ->
                val chip = cameraPill(option.label, false) {
                    selectLensOption(option)
                }
                chip.contentDescription = if (option.key == "wide") {
                    "Переключить на сверхширокоугольный объектив"
                } else {
                    "Переключить на основную камеру"
                }
                lensButtons.add(chip)
                lensContainer.addView(
                    chip,
                    LinearLayout.LayoutParams(dp(58), dp(36)).apply {
                        setMargins(dp(3), 0, dp(3), 0)
                    }
                )
            }
            if (options.none { it.key == "wide" }) {
                val unavailable = cameraPill("0.6×", false) { }
                unavailable.isEnabled = false
                unavailable.alpha = 0.38f
                unavailable.contentDescription =
                    "Сверхширокий модуль не опубликован для сторонних приложений прошивкой"
                lensContainer.addView(
                    unavailable,
                    LinearLayout.LayoutParams(dp(58), dp(36)).apply {
                        setMargins(dp(3), 0, dp(3), 0)
                    }
                )
            }
        }
        refreshLensButtonStates()
    }

    private fun refreshLensButtonStates() {
        if (lensButtons.size != currentLensOptions.size) return
        currentLensOptions.forEachIndexed { index, option ->
            val selected = selectedLensKey == option.key &&
                selectedIndex == option.cameraIndex
            val button = lensButtons[index]
            button.background = roundedBackground(
                if (selected) Color.rgb(157, 199, 255) else Color.argb(155, 36, 36, 36),
                dp(20)
            )
            button.setTextColor(if (selected) Color.rgb(15, 25, 38) else Color.WHITE)
        }
    }

    private fun selectLensOption(option: LensOption) {
        val changedCamera = option.cameraIndex != selectedIndex
        selectedLensKey = option.key
        selectedLensBase = if (option.logical) 1f else option.equivalentZoom
        pendingCameraZoomRatio = if (option.logical) {
            option.equivalentZoom
        } else {
            1f
        }

        if (changedCamera) {
            selectedIndex = option.cameraIndex
            bindSelectedCamera()
        } else {
            applyCameraZoomRatio(pendingCameraZoomRatio)
            refreshLensLabels()
            refreshLensSelector()
        }
        refreshZoomButtons()
        statusView.text = if (option.key == "wide") {
            "Выбран сверхширокоугольный объектив"
        } else {
            "Выбрана основная камера"
        }
    }

    private fun selectZoomPreset(zoom: Float) {
        val current = appCameras.getOrNull(selectedIndex)
        if (current?.facing == CameraCharacteristics.LENS_FACING_FRONT) {
            applyCameraZoomRatio(zoom)
            return
        }

        if (zoom < 0.9f) {
            val wide = availableLensOptions().firstOrNull { it.key == "wide" }
            if (wide == null) {
                toast("Сверхширокий модуль не опубликован прошивкой.")
                return
            }
            selectLensOption(wide)
            return
        }

        val main = availableLensOptions().firstOrNull { it.key == "main" }
        if (main != null) {
            val changed = main.cameraIndex != selectedIndex
            selectedLensKey = "main"
            selectedIndex = main.cameraIndex
            selectedLensBase = 1f
            pendingCameraZoomRatio = zoom
            if (changed) bindSelectedCamera() else applyCameraZoomRatio(zoom)
        } else {
            applyCameraZoomRatio(zoom)
        }
        refreshLensSelector()
        refreshZoomButtons()
    }

    private fun applyZoomPresetToCurrentCamera(zoom: Float) {
        applyCameraZoomRatio(zoom)
    }

    private fun applyCameraZoomRatio(requestedRatio: Float) {
        val active = activeCamera ?: return
        val state = active.cameraInfo.zoomState.value
        if (state == null) {
            pendingCameraZoomRatio = requestedRatio
            return
        }
        val ratio = requestedRatio.coerceIn(state.minZoomRatio, state.maxZoomRatio)
        pendingCameraZoomRatio = ratio
        active.cameraControl.setZoomRatio(ratio)
        if (requestedRatio > state.maxZoomRatio + 0.01f) {
            toast("Максимум для этого модуля: " +
                String.format(Locale.US, "%.1f×", state.maxZoomRatio * selectedLensBase))
        }
    }

    private fun observeZoomState(camera: Camera?) {
        observedCameraInfo?.zoomState?.removeObserver(zoomStateObserver)
        observedCameraInfo = camera?.cameraInfo
        applyZoomAfterBind = true
        observedCameraInfo?.zoomState?.observe(this, zoomStateObserver)
    }

    private fun updateZoomUi(state: ZoomState) {
        if (!::zoomSlider.isInitialized || !::zoomReadout.isInitialized) return
        pendingCameraZoomRatio = state.zoomRatio
        val effectiveZoom = selectedLensBase * state.zoomRatio
        selectedZoomPreset = effectiveZoom
        zoomReadout.text = String.format(Locale.US, "%.1f×", effectiveZoom)
        suppressZoomSlider = true
        zoomSlider.progress = (state.linearZoom * zoomSlider.max)
            .toInt().coerceIn(0, zoomSlider.max)
        suppressZoomSlider = false
        refreshZoomButtons()
        refreshLensButtonStates()
    }

    private fun setCameraLinearZoom(progress: Int) {
        activeCamera?.cameraControl?.setLinearZoom(
            progress.coerceIn(0, 1000) / 1000f
        )
    }

    private fun refreshZoomButtons() {
        if (zoomButtons.isEmpty()) return
        val values = listOf(2f, 5f)
        zoomButtons.forEachIndexed { index, button ->
            val selected = kotlin.math.abs(selectedZoomPreset - values[index]) < 0.08f
            button.background = roundedBackground(
                if (selected) Color.rgb(157, 199, 255) else Color.argb(155, 36, 36, 36),
                dp(18)
            )
            button.setTextColor(if (selected) Color.rgb(15, 25, 38) else Color.WHITE)
        }
    }

    private fun switchFacing() {
        val current = appCameras.getOrNull(selectedIndex) ?: return
        val desiredFacing = if (current.facing == CameraCharacteristics.LENS_FACING_FRONT) {
            CameraCharacteristics.LENS_FACING_BACK
        } else {
            CameraCharacteristics.LENS_FACING_FRONT
        }
        val candidates = appCameras.mapIndexedNotNull { index, descriptor ->
            if (descriptor.facing == desiredFacing) index to descriptor else null
        }
        val candidate = if (desiredFacing == CameraCharacteristics.LENS_FACING_BACK) {
            candidates.maxByOrNull {
                it.second.focalLengths?.maxOrNull() ?: Float.MIN_VALUE
            }?.first
        } else {
            candidates.firstOrNull()?.first
        }
        if (candidate == null) {
            toast("Вторая сторона камеры недоступна через CameraX.")
            return
        }
        selectedIndex = candidate
        selectedLensBase = 1f
        selectedLensKey = if (desiredFacing == CameraCharacteristics.LENS_FACING_FRONT) "front" else "main"
        pendingCameraZoomRatio = 1f
        selectedZoomPreset = 1f
        selectedExtensionMode = when (selectedUiMode) {
            "NIGHT" -> if (findCameraWithExtension(ExtensionMode.NIGHT) == candidate) ExtensionMode.NIGHT else -1
            "PORTRAIT" -> if (findCameraWithExtension(ExtensionMode.BOKEH) == candidate) ExtensionMode.BOKEH else -1
            else -> -1
        }
        manualMode = false
        bindSelectedCamera()
        refreshZoomButtons()
        refreshLensSelector()
    }

    private fun updateGalleryThumbnail(uri: Uri) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val target = dp(112)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= target &&
                bounds.outHeight / (sample * 2) >= target
            ) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            }
            if (bitmap != null) {
                thumbnailButton.setImageDrawable(null)
                thumbnailButton.setImageBitmap(bitmap)
                thumbnailButton.imageTintList = null
            }
        } catch (_: Exception) {
            // Keep the gallery placeholder if the media provider cannot decode the thumbnail.
        }
    }

    private fun openLatestPhoto() {
        val uri = latestPhotoUri
        if (uri == null) {
            toast("Здесь появится последнее сделанное фото.")
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "image/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (_: Exception) {
            toast("Не найдено приложение для просмотра фото.")
        }
    }

    private fun toggleGrid() {
        gridEnabled = !gridEnabled
        overlayView.gridEnabled = gridEnabled
        if (::gridButton.isInitialized) {
            gridButton.text = if (gridEnabled) "Включена" else "Выключена"
        }
    }

    private fun toggleLevel() {
        levelEnabled = !levelEnabled
        filteredRollDegrees = null
        overlayView.levelEnabled = levelEnabled
        if (::levelButton.isInitialized) {
            levelButton.text = when {
                !levelEnabled -> "Выключен"
                rotationSensor != null -> "Включён"
                else -> "Нет датчика"
            }
        }
        if (levelEnabled && rotationSensor == null) {
            toast("Датчик ориентации не найден. Уровень недоступен на этой прошивке.")
        } else if (levelEnabled) {
            toast("Уровень включён. Наклон показывается в градусах над центром кадра.")
        }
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
                }, uiExecutor)
            } catch (e: Exception) {
                statusView.text = "Ошибка запуска: ${e.message ?: e.javaClass.simpleName}"
            }
        }, uiExecutor)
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
                    maximumFrameDurationNs = c.get(CameraCharacteristics.SENSOR_INFO_MAX_FRAME_DURATION) ?: 0L,
                    minimumFocusDistance = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f,
                    availableAwbModes = c.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES) ?: intArrayOf(),
                    sceneModes = c.get(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES) ?: intArrayOf(),
                    depthOutputSupported = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT),
                    noiseReductionModes = c.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES) ?: intArrayOf(),
                    edgeModes = c.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES) ?: intArrayOf(),
                    hotPixelModes = c.get(CameraCharacteristics.HOT_PIXEL_AVAILABLE_HOT_PIXEL_MODES) ?: intArrayOf(),
                    shadingModes = c.get(CameraCharacteristics.SHADING_AVAILABLE_MODES) ?: intArrayOf(),
                    opticalStabilizationModes = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: intArrayOf()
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
            observeZoomState(activeCamera)
            imageCapture = capture
            flashOn = false
            flashModeIndex = 0
            capture.flashMode = ImageCapture.FLASH_MODE_AUTO
            applyMaxQualityPipeline()
            refreshLensLabels()
            refreshZoom()
            refreshExposure()
            refreshFlash()
            refreshProControlLabels()
            refreshFeatureLabels()
            refreshShutterStyle()
            refreshZoomButtons()
            refreshLensSelector()
            statusView.text = "Готово • ${descriptor.friendlyName()} • ${if (ultraHdrRequested) "Ultra HDR" else "JPEG"}"
            applyNightSceneMode()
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

    @OptIn(ExperimentalCamera2Interop::class)
    private fun applyNightSceneMode() {
        nightSceneModeApplied = false
        lowLightBoostApplied = false
        if (selectedUiMode != "NIGHT" || selectedExtensionMode >= 0) {
            refreshFeatureLabels()
            return
        }

        val descriptor = appCameras.getOrNull(selectedIndex) ?: return
        val active = activeCamera ?: return

        // Android 15+ devices may expose low-light boost. It improves the
        // live preview/video, but it does not merge a still-photo burst.
        if (Build.VERSION.SDK_INT >= 35 &&
            runCatching { active.cameraInfo.isLowLightBoostSupported }.getOrDefault(false)
        ) {
            val request = runCatching {
                active.cameraControl.enableLowLightBoostAsync(true)
            }.getOrNull()
            if (request != null) {
                request.addListener({
                    val enabled = runCatching { request.get(); true }.getOrDefault(false)
                    // Ignore a completion from a camera session that has
                    // already been replaced or left because the user changed mode.
                    if (activeCamera !== active || selectedUiMode != "NIGHT") return@addListener
                    if (enabled) {
                        lowLightBoostApplied = true
                        statusView.text =
                            "Ночная подсветка предпросмотра включена. Фото снимается обычным кадром."
                        refreshFeatureLabels()
                    } else {
                        applyNightSceneFallback(descriptor, active)
                    }
                }, uiExecutor)
                return
            }
        }

        applyNightSceneFallback(descriptor, active)
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun applyNightSceneFallback(
        descriptor: CameraDescriptor,
        active: Camera
    ) {
        if (!descriptor.sceneModes.contains(CaptureRequest.CONTROL_SCENE_MODE_NIGHT)) {
            statusView.text =
                "Прошивка не предоставляет ночную обработку для сторонних камер. Фото будет обычным."
            refreshFeatureLabels()
            return
        }
        try {
            val options = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(
                    CaptureRequest.CONTROL_MODE,
                    CaptureRequest.CONTROL_MODE_USE_SCENE_MODE
                )
                .setCaptureRequestOption(
                    CaptureRequest.CONTROL_SCENE_MODE,
                    CaptureRequest.CONTROL_SCENE_MODE_NIGHT
                )
                .build()
            Camera2CameraControl.from(active.cameraControl).setCaptureRequestOptions(options)
            nightSceneModeApplied = true
            statusView.text = "Используется ночная сцена, предоставленная камерой"
        } catch (e: Exception) {
            statusView.text =
                "Ночная сцена отклонена камерой: " + (e.message ?: "ошибка HAL")
        }
        refreshFeatureLabels()
    }

    private fun extensionModesForCurrentCamera(): List<Pair<Int, String>> {
        val descriptor = appCameras.getOrNull(selectedIndex) ?: return listOf(-1 to "обычный")
        val base = buildBaseSelector(descriptor)
        val manager = extensionsManager ?: return listOf(-1 to "обычный")
        val options = mutableListOf(-1 to "обычный")
        val candidates = listOf(
            ExtensionMode.AUTO to "Авто",
            ExtensionMode.HDR to "HDR",
            ExtensionMode.NIGHT to "Ночь+",
            ExtensionMode.BOKEH to "Портрет",
            ExtensionMode.FACE_RETOUCH to "Ретушь"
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
        featureButton.text = when {
            selectedUiMode == "VIDEO" -> videoQualityShortLabel(selectedVideoQuality)
            selectedUiMode == "NIGHT" && selectedExtensionMode == ExtensionMode.NIGHT -> "Ночь · HAL"
            selectedUiMode == "NIGHT" && lowLightBoostApplied -> "Ночь · экран"
            selectedUiMode == "NIGHT" && nightSceneModeApplied -> "Ночь · HAL"
            selectedUiMode == "NIGHT" -> "Ночь · обычное фото"
            selectedUiMode == "PORTRAIT" -> "Портрет"
            else -> current?.second ?: "HDR"
        }
        ultraHdrButton.isEnabled = ultraHdrSupported && selectedExtensionMode < 0
        ultraHdrButton.text = when {
            !ultraHdrSupported -> "Недоступен"
            ultraHdrRequested -> "Включён"
            else -> "Выключен"
        }
        if (::videoQualityButton.isInitialized) {
            videoQualityButton.text = videoQualityLabel(selectedVideoQuality)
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
        switchFacing()
    }

    private fun capturePhoto() {
        if (timerSeconds > 0) {
            if (timerPending) return
            timerPending = true
            val delay = timerSeconds
            statusView.text = "Таймер: $delay сек."
            mainHandler.postDelayed({
                timerPending = false
                takeJpeg("POCO")
            }, delay * 1000L)
            return
        }
        takeJpeg("POCO")
    }

    private fun takeJpeg(prefix: String, onFinished: () -> Unit = {}) {
        val capture = imageCapture ?: run {
            toast("Камера ещё не готова.")
            onFinished()
            return
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "${prefix}_$stamp.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/POCO Camera")
        }
        val output = ImageCapture.OutputFileOptions.Builder(
            contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ).build()
        statusView.text = "Съёмка…"
        capture.takePicture(output, uiExecutor, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                latestPhotoUri = result.savedUri
                result.savedUri?.let { updateGalleryThumbnail(it) }
                statusView.text = "Сохранено: ${result.savedUri ?: "Pictures/POCO Camera"}"
                toast("Фото сохранено")
                refreshLensLabels()
                onFinished()
            }
            override fun onError(error: ImageCaptureException) {
                statusView.text = "Ошибка съёмки: ${error.message}"
                toast("Не удалось сохранить фото")
                onFinished()
            }
        })
    }

    private fun cycleTimer() {
        timerSeconds = when (timerSeconds) {
            0 -> 3
            3 -> 10
            else -> 0
        }
        timerButton.text = when (timerSeconds) {
            0 -> "Выкл."
            else -> timerSeconds.toString() + " с"
        }
    }

    private fun captureBurst() {
        if (imageCapture == null) {
            toast("Камера ещё не готова.")
            return
        }
        if (manualMode) {
            toast("Для серии временно отключи ручную выдержку/ISO.")
            return
        }
        burstButton.isEnabled = false
        captureBurstFrame(1)
    }

    private fun captureBurstFrame(index: Int) {
        if (index > 5) {
            burstButton.isEnabled = true
            statusView.text = "Серия из 5 кадров сохранена."
            return
        }
        takeJpeg("BURST_$index") {
            if (index == 5) {
                burstButton.isEnabled = true
                statusView.text = "Серия из 5 кадров завершена."
            } else {
                mainHandler.postDelayed({ captureBurstFrame(index + 1) }, 100L)
            }
        }
    }

    private fun captureBracket() {
        val active = activeCamera ?: return
        if (manualMode) {
            toast("HDR-брекетинг использует автоэкспозицию. Отключи PRO.")
            return
        }
        val state = active.cameraInfo.exposureState
        val range = state.exposureCompensationRange
        val step = state.exposureCompensationStep.toFloat()
        if (range.lower == range.upper || step <= 0f) {
            toast("HAL не предоставляет брекетинг экспозиции.")
            return
        }
        val offset = kotlin.math.ceil(1.0 / step).toInt().coerceAtLeast(1)
        val base = state.exposureCompensationIndex
        val targets = listOf(
            (base - offset).coerceIn(range.lower, range.upper),
            base.coerceIn(range.lower, range.upper),
            (base + offset).coerceIn(range.lower, range.upper)
        ).distinct()
        bracketButton.isEnabled = false
        captureBracketFrame(targets, 0, base, step)
    }

    private fun captureBracketFrame(
        targets: List<Int>,
        position: Int,
        originalIndex: Int,
        evStep: Float
    ) {
        val active = activeCamera
        if (active == null || position >= targets.size) {
            active?.cameraControl?.setExposureCompensationIndex(originalIndex)
            bracketButton.isEnabled = true
            statusView.text = "HDR-брекетинг завершён: ${targets.size} экспозиции. Кадры сохранены отдельно."
            return
        }
        val index = targets[position]
        active.cameraControl.setExposureCompensationIndex(index).addListener({
            val ev = index * evStep
            val suffix = String.format(Locale.US, "%s%.1f", if (ev >= 0) "P" else "M", kotlin.math.abs(ev))
            takeJpeg("HDR_EV_$suffix") {
                captureBracketFrame(targets, position + 1, originalIndex, evStep)
            }
        }, uiExecutor)
    }

    private fun captureRawDng() {
        val descriptor = appCameras.getOrNull(selectedIndex) ?: return
        if (!descriptor.rawSupported) {
            toast("Этот Camera ID не объявляет RAW_SENSOR.")
            return
        }
        val cameraProvider = provider ?: return
        rawButton.isEnabled = false
        cameraProvider.unbindAll()
        activeCamera = null
        imageCapture = null
        statusView.text = "Подготовка RAW/DNG…"
        rawDngCapture.capture(descriptor.id) { success, message ->
            uiExecutor.execute {
                statusView.text = message
                toast(if (success) "RAW/DNG сохранён" else "RAW/DNG недоступен")
                rawButton.isEnabled = true
                bindSelectedCamera()
            }
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun cycleManualPreset() {
        val descriptor = appCameras.getOrNull(selectedIndex) ?: return
        val active = activeCamera ?: return
        if (!descriptor.manualSensorSupported || descriptor.isoRange == null ||
            descriptor.exposureTimeRange == null
        ) {
            toast("HAL не объявляет MANUAL_SENSOR для этого модуля.")
            return
        }
        if (!manualMode) {
            manualMode = true
            manualPresetIndex = 0
        } else if (manualPresetIndex >= 9) {
            resetManualMode()
            statusView.text = "Автоэкспозиция включена."
            return
        } else {
            manualPresetIndex++
        }
        val isoPresets = listOf(100, 100, 200, 200, 400, 400, 800, 800, 1600, 3200)
        val shutterNs = listOf(
            8_000_000L, 16_666_667L, 33_333_333L, 66_666_667L,
            125_000_000L, 250_000_000L, 500_000_000L,
            1_000_000_000L, 2_000_000_000L, 4_000_000_000L
        )
        val iso = isoPresets[manualPresetIndex].coerceIn(
            descriptor.isoRange.lower, descriptor.isoRange.upper
        )
        val minExposure = descriptor.exposureTimeRange.lower
        val maxExposure = if (descriptor.maximumFrameDurationNs > 0L) {
            minOf(descriptor.exposureTimeRange.upper, descriptor.maximumFrameDurationNs)
        } else descriptor.exposureTimeRange.upper
        val exposure = shutterNs[manualPresetIndex].coerceIn(minExposure, maxExposure)
        val frameDuration = maxOf(exposure, 33_333_333L).let { candidate ->
            if (descriptor.maximumFrameDurationNs > 0L) candidate.coerceAtMost(descriptor.maximumFrameDurationNs)
            else candidate
        }
        try {
            val options = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
                .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, exposure)
                .setCaptureRequestOption(
                    CaptureRequest.SENSOR_FRAME_DURATION,
                    frameDuration
                )
                .build()
            Camera2CameraControl.from(active.cameraControl).setCaptureRequestOptions(options)
            val shutterLabel = if (exposure >= 1_000_000_000L) {
                String.format(Locale.US, "%.1fс", exposure / 1_000_000_000.0)
            } else {
                "1/${(1_000_000_000.0 / exposure).toInt()}"
            }
            manualButton.text = "PRO: ISO $iso"
            statusView.text = "Ручной режим • ISO $iso • $shutterLabel"
        } catch (e: Exception) {
            manualMode = false
            manualButton.text = "PRO: авто"
            toast("HAL отклонил ручную экспозицию: ${e.message}")
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun resetManualMode() {
        val active = activeCamera ?: return
        manualMode = false
        manualPresetIndex = 0
        runCatching {
            val options = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                .setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                .build()
            Camera2CameraControl.from(active.cameraControl).setCaptureRequestOptions(options)
        }
        manualButton.text = "PRO: авто"
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun cycleWhiteBalance() {
        val active = activeCamera ?: return
        val descriptor = appCameras.getOrNull(selectedIndex) ?: return
        val available = descriptor.availableAwbModes.toList()
        if (available.isEmpty()) {
            toast("HAL не предоставил режимы баланса белого.")
            return
        }
        val next = available[whiteBalanceIndex % available.size]
        whiteBalanceIndex++
        try {
            val options = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, next)
                .build()
            Camera2CameraControl.from(active.cameraControl).setCaptureRequestOptions(options)
            whiteBalanceButton.text = awbModeName(next)
        } catch (e: Exception) {
            toast("Баланс белого не поддерживается: ${e.message}")
        }
    }

    private fun awbModeName(mode: Int): String = when (mode) {
        CaptureRequest.CONTROL_AWB_MODE_AUTO -> "Авто"
        CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT -> "Лампа"
        CaptureRequest.CONTROL_AWB_MODE_FLUORESCENT -> "Люминесцентный"
        CaptureRequest.CONTROL_AWB_MODE_WARM_FLUORESCENT -> "Тёплый свет"
        CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT -> "Дневной свет"
        CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT -> "Облачно"
        CaptureRequest.CONTROL_AWB_MODE_TWILIGHT -> "Сумерки"
        CaptureRequest.CONTROL_AWB_MODE_SHADE -> "Тень"
        else -> "Режим " + mode
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun cycleManualFocus() {
        val active = activeCamera ?: return
        val descriptor = appCameras.getOrNull(selectedIndex) ?: return
        val maxDiopters = descriptor.minimumFocusDistance
        if (maxDiopters <= 0f) {
            toast("Этот модуль фиксированного фокуса.")
            return
        }
        focusIndex = (focusIndex + 1) % 4
        try {
            val builder = CaptureRequestOptions.Builder()
            if (focusIndex == 0) {
                builder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
                focusButton.text = "Фокус: AF"
            } else {
                val fraction = when (focusIndex) {
                    1 -> 0f
                    2 -> 0.5f
                    else -> 1f
                }
                val distance = maxDiopters * fraction
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                    .setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, distance)
                focusButton.text = when (focusIndex) {
                    1 -> "Фокус: ∞"
                    2 -> "Фокус: средний"
                    else -> "Фокус: близко"
                }
            }
            Camera2CameraControl.from(active.cameraControl).setCaptureRequestOptions(builder.build())
        } catch (e: Exception) {
            toast("Ручной фокус недоступен: ${e.message}")
        }
    }

    private fun refreshProControlLabels() {
        val descriptor = appCameras.getOrNull(selectedIndex)
        rawButton.isEnabled = descriptor?.rawSupported == true
        rawButton.text = if (descriptor?.rawSupported == true) "Снять" else "Нет RAW"
        manualButton.isEnabled = descriptor?.manualSensorSupported == true
        if (descriptor?.manualSensorSupported != true) {
            manualButton.text = "Недоступно"
        } else if (!manualMode) {
            manualButton.text = "Авто"
        }
        focusButton.isEnabled = (descriptor?.minimumFocusDistance ?: 0f) > 0f
        if (!focusButton.isEnabled) focusButton.text = "Фиксированный"
        else if (focusIndex == 0) focusButton.text = "Автофокус"
        refreshSettingsLabels()
    }

    private fun toggleVideoRecording() {
        if (activeRecording != null) {
            videoButton.text = "Остановка…"
            videoButton.isEnabled = false
            activeRecording?.stop()
            return
        }
        if (videoAudioEnabled &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            audioPermission.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            startVideoRecording(withAudio = videoAudioEnabled)
        }
    }

    private fun supportedVideoQualities(): List<Quality> {
        val cameraProvider = provider ?: return emptyList()
        val descriptor = appCameras.getOrNull(selectedIndex) ?: return emptyList()
        val reported = runCatching {
            QualitySelector.getSupportedQualities(
                cameraProvider.getCameraInfo(buildBaseSelector(descriptor))
            )
        }.getOrDefault(emptyList())
        val order = listOf(Quality.UHD, Quality.FHD, Quality.HD, Quality.SD)
        return order.filter { reported.contains(it) }
    }

    private fun videoQualityLabel(quality: Quality): String = when (quality) {
        Quality.UHD -> "4K · 2160p"
        Quality.FHD -> "Full HD · 1080p"
        Quality.HD -> "HD · 720p"
        Quality.SD -> "SD · 480p"
        else -> "Авто"
    }

    private fun videoQualityShortLabel(quality: Quality): String = when (quality) {
        Quality.UHD -> "4K"
        Quality.FHD -> "1080p"
        Quality.HD -> "720p"
        Quality.SD -> "480p"
        else -> "Видео"
    }

    private fun showVideoQualityDialog() {
        val supported = supportedVideoQualities()
        if (supported.isEmpty()) {
            toast("Камера не сообщила поддерживаемые разрешения видео.")
            return
        }
        val current = supported.indexOf(selectedVideoQuality).let {
            if (it >= 0) it else supported.indexOf(Quality.FHD).coerceAtLeast(0)
        }
        val labels = supported.map { videoQualityLabel(it) + "  •  " +
            (if (it == Quality.UHD) "максимальная детализация" else "меньше размер файла") }
        AlertDialog.Builder(this)
            .setTitle("Качество видео")
            .setMessage("Выбери разрешение для следующей записи. Реальные варианты зависят от объектива и прошивки.")
            .setSingleChoiceItems(labels.toTypedArray(), current) { dialog, which ->
                selectedVideoQuality = supported[which]
                refreshFeatureLabels()
                refreshSettingsLabels()
                dialog.dismiss()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun startVideoRecording(withAudio: Boolean) {
        val cameraProvider = provider ?: return
        val descriptor = appCameras.getOrNull(selectedIndex) ?: return
        try {
            cameraProvider.unbindAll()
            val selector = buildBaseSelector(descriptor)
            val cameraInfo = cameraProvider.getCameraInfo(selector)
            val supported = runCatching {
                QualitySelector.getSupportedQualities(cameraInfo)
            }.getOrDefault(emptyList())
            val priority = listOf(Quality.UHD, Quality.FHD, Quality.HD, Quality.SD)
                .filter { supported.contains(it) }
            val chosen = if (priority.contains(selectedVideoQuality)) {
                selectedVideoQuality
            } else {
                priority.firstOrNull() ?: Quality.FHD
            }
            selectedVideoQuality = chosen
            val orderedQualities = listOf(chosen) + priority.filterNot { it == chosen }
            val quality = QualitySelector.fromOrderedList(
                orderedQualities,
                FallbackStrategy.lowerQualityOrHigherThan(chosen)
            )
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val recorder = Recorder.Builder().setQualitySelector(quality).build()
            val video = VideoCapture.withOutput(recorder)
            activeCamera = cameraProvider.bindToLifecycle(this, selector, preview, video)
            observeZoomState(activeCamera)
            videoCapture = video
            refreshLensLabels()
            refreshZoom()
            refreshFeatureLabels()

            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "POCO_VIDEO_" + stamp + ".mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/POCO Camera")
            }
            val output = MediaStoreOutputOptions.Builder(
                contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            ).setContentValues(values).build()
            var pending = recorder.prepareRecording(this, output)
            if (withAudio) pending = pending.withAudioEnabled()
            activeRecording = pending.start(uiExecutor) { event ->
                if (event is VideoRecordEvent.Finalize) {
                    activeRecording = null
                    videoCapture = null
                    videoButton.isEnabled = true
                    videoButton.text = "Начать"
                    shutterView.text = " "
                    statusView.text = if (event.hasError()) {
                        "Ошибка записи видео: " + event.error
                    } else {
                        "Видео сохранено в DCIM/POCO Camera"
                    }
                    refreshSettingsLabels()
                    bindSelectedCamera()
                }
            }
            videoButton.text = "Остановить"
            videoButton.isEnabled = true
            shutterView.text = "■"
            refreshSettingsLabels()
            statusView.text = if (withAudio) {
                "Запись видео • " + videoQualityLabel(chosen) + " • звук включён"
            } else {
                "Запись видео • " + videoQualityLabel(chosen) + " • без звука"
            }
        } catch (e: Exception) {
            videoCapture = null
            activeRecording = null
            videoButton.text = "Начать"
            videoButton.isEnabled = true
            statusView.text = "Видео недоступно: " + (e.message ?: "ошибка камеры")
            refreshSettingsLabels()
            bindSelectedCamera()
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun applyMaxQualityPipeline() {
        val active = activeCamera ?: return
        val descriptor = appCameras.getOrNull(selectedIndex) ?: return
        try {
            val options = CaptureRequestOptions.Builder()
            var configured = false
            if (descriptor.noiseReductionModes.contains(CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY)) {
                options.setCaptureRequestOption(
                    CaptureRequest.NOISE_REDUCTION_MODE,
                    CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY
                )
                configured = true
            }
            if (descriptor.edgeModes.contains(CaptureRequest.EDGE_MODE_HIGH_QUALITY)) {
                options.setCaptureRequestOption(
                    CaptureRequest.EDGE_MODE,
                    CaptureRequest.EDGE_MODE_HIGH_QUALITY
                )
                configured = true
            }
            if (descriptor.hotPixelModes.contains(CaptureRequest.HOT_PIXEL_MODE_HIGH_QUALITY)) {
                options.setCaptureRequestOption(
                    CaptureRequest.HOT_PIXEL_MODE,
                    CaptureRequest.HOT_PIXEL_MODE_HIGH_QUALITY
                )
                configured = true
            }
            if (descriptor.shadingModes.contains(CaptureRequest.SHADING_MODE_HIGH_QUALITY)) {
                options.setCaptureRequestOption(
                    CaptureRequest.SHADING_MODE,
                    CaptureRequest.SHADING_MODE_HIGH_QUALITY
                )
                configured = true
            }
            if (descriptor.opticalStabilizationModes.contains(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON)) {
                options.setCaptureRequestOption(
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                )
                configured = true
            }
            if (configured) {
                Camera2CameraControl.from(active.cameraControl).setCaptureRequestOptions(options.build())
                statusView.text = "Активирован HAL quality pipeline • NR/edge/OIS по возможностям модуля"
            }
        } catch (e: Exception) {
            // OEM Camera2 pipelines can reject optional quality requests. Keep
            // the standard CameraX capture path alive instead of failing preview.
            statusView.text = "Стандартный HAL pipeline: ${e.message ?: "доп. режимы не приняты"}"
        }
    }

    private fun toggleFlash() {
        val desc = appCameras.getOrNull(selectedIndex)
        if (desc?.flashAvailable != true) {
            toast("Вспышка недоступна на этом объективе.")
            return
        }
        flashModeIndex = (flashModeIndex + 1) % 3
        flashOn = flashModeIndex == 1
        imageCapture?.flashMode = when (flashModeIndex) {
            0 -> ImageCapture.FLASH_MODE_AUTO
            1 -> ImageCapture.FLASH_MODE_ON
            else -> ImageCapture.FLASH_MODE_OFF
        }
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
        if (state != null) updateZoomUi(state)
        refreshLensSelector()
    }

    private fun changeExposure(delta: Int) {
        val active = activeCamera ?: return
        val state = active.cameraInfo.exposureState
        val range = state.exposureCompensationRange
        if (range.lower == range.upper) {
            toast("Камера не поддерживает поправку яркости.")
            return
        }
        val index = (state.exposureCompensationIndex + delta).coerceIn(range.lower, range.upper)
        active.cameraControl.setExposureCompensationIndex(index).addListener({
            refreshExposure()
        }, uiExecutor)
        refreshExposure()
    }

    private fun refreshExposure() {
        val state = activeCamera?.cameraInfo?.exposureState
        evView.text = state?.let {
            val value = it.exposureCompensationIndex * it.exposureCompensationStep.toFloat()
            val formatted = if (kotlin.math.abs(value) < 0.05f) "0.0"
                else String.format(Locale.US, "%+.1f", value)
            "Яркость " + formatted
        } ?: "Яркость —"
    }

    private fun resetExposure() {
        val active = activeCamera ?: return
        active.cameraControl.setExposureCompensationIndex(0).addListener({
            refreshExposure()
        }, uiExecutor)
        toast("Поправка яркости сброшена")
    }

    private fun showExposureHelp() {
        AlertDialog.Builder(this)
            .setTitle("Поправка яркости")
            .setMessage(
                "Это подсказка для автоматики камеры, чтобы сделать снимок светлее или темнее.\n\n" +
                    "0.0 — камера использует обычный автоматический замер без поправки.\n" +
                    "Значение со знаком «+» осветляет кадр, «−» затемняет.\n\n" +
                    "+1 EV — примерно вдвое больше экспозиции; −1 EV — примерно вдвое меньше. " +
                    "Это не измерение яркости готового фото."
            )
            .setNeutralButton("Сбросить в 0", { _, _ -> resetExposure() })
            .setPositiveButton("Понятно", null)
            .show()
    }

    private fun refreshFlash() {
        val supported = appCameras.getOrNull(selectedIndex)?.flashAvailable == true
        flashButton.isEnabled = supported
        flashButton.alpha = if (supported) 1f else 0.45f
        flashButton.text = when {
            !supported -> "⚡ Нет"
            flashModeIndex == 0 -> "⚡ Авто"
            flashModeIndex == 1 -> "⚡ Вкл."
            else -> "⚡ Выкл."
        }
        flashButton.contentDescription = "Вспышка: " + when (flashModeIndex) {
            0 -> "автоматически"
            1 -> "включена"
            else -> "выключена"
        }
    }

    private fun refreshLensLabels() {
        val descriptor = appCameras.getOrNull(selectedIndex) ?: return
        lensView.text = when (descriptor.facing) {
            CameraCharacteristics.LENS_FACING_FRONT -> "ФРОНТАЛЬНАЯ КАМЕРА"
            else -> if (selectedLensKey == "wide") "СВЕРХШИРОКИЙ МОДУЛЬ"
                else "ОСНОВНАЯ КАМЕРА"
        }
        switchButton.contentDescription = "Переключить переднюю и заднюю камеру"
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

    private fun CameraDescriptor.preferredJpegSize(): Size? = when {
        facing == CameraCharacteristics.LENS_FACING_FRONT -> Size(3264, 2448)
        facing == CameraCharacteristics.LENS_FACING_BACK &&
            (focalLengths?.maxOrNull() ?: 0f) >= 3f -> Size(4096, 3072)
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

    /** Normalize an undirected horizon line to its 180-degree period. */
    private fun wrapHorizonAngle(value: Float): Float {
        var result = value
        while (result > 90f) result -= 180f
        while (result < -90f) result += 180f
        return result
    }

    private data class LensOption(
        val cameraIndex: Int,
        val label: String,
        val equivalentZoom: Float,
        val key: String,
        val logical: Boolean
    )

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
        val maximumFrameDurationNs: Long,
        val minimumFocusDistance: Float,
        val availableAwbModes: IntArray,
        val sceneModes: IntArray,
        val depthOutputSupported: Boolean,
        val noiseReductionModes: IntArray,
        val edgeModes: IntArray,
        val hotPixelModes: IntArray,
        val shadingModes: IntArray,
        val opticalStabilizationModes: IntArray
    )
}
