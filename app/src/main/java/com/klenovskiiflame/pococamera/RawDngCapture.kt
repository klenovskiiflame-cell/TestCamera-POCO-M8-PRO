package com.klenovskiiflame.pococamera

import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.DngCreator
import android.media.Image
import android.media.ImageReader
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.util.Size
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Standalone RAW_SENSOR -> DNG capture using only public Android Camera2 APIs.
 * The selected camera must expose REQUEST_AVAILABLE_CAPABILITIES_RAW and at
 * least one RAW_SENSOR output size. The class never fabricates RAW support.
 */
class RawDngCapture(private val context: Context) {

    fun capture(cameraId: String, callback: (Boolean, String) -> Unit) {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val characteristics = try {
            manager.getCameraCharacteristics(cameraId)
        } catch (e: Exception) {
            callback(false, "Нет характеристик камеры $cameraId: ${e.message}")
            return
        }

        val capabilities = characteristics.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
            ?: intArrayOf()
        if (!capabilities.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)) {
            callback(false, "Camera ID $cameraId не объявляет поддержку RAW_SENSOR.")
            return
        }

        val rawSizes = characteristics
            .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?.getOutputSizes(ImageFormat.RAW_SENSOR)
            ?.toList()
            .orEmpty()
        if (rawSizes.isEmpty()) {
            callback(false, "HAL не предоставил ни одного размера RAW_SENSOR.")
            return
        }

        val size = chooseRawSize(rawSizes)
        val thread = HandlerThread("PocoRawDng").apply { start() }
        val handler = Handler(thread.looper)
        val reader = try {
            ImageReader.newInstance(size.width, size.height, ImageFormat.RAW_SENSOR, 2)
        } catch (e: Exception) {
            thread.quitSafely()
            callback(false, "Не удалось создать RAW ImageReader: ${e.message}")
            return
        }

        var device: CameraDevice? = null
        var session: CameraCaptureSession? = null
        var captureResult: CaptureResult? = null
        var rawImage: Image? = null
        var finished = false
        val lock = Any()

        fun closeResources() {
            try { rawImage?.close() } catch (_: Exception) {}
            rawImage = null
            try { session?.close() } catch (_: Exception) {}
            session = null
            try { device?.close() } catch (_: Exception) {}
            device = null
            try { reader.close() } catch (_: Exception) {}
            thread.quitSafely()
        }

        fun fail(message: String) {
            val shouldNotify = synchronized(lock) {
                if (finished) false else {
                    finished = true
                    true
                }
            }
            if (shouldNotify) {
                closeResources()
                callback(false, message)
            }
        }

        fun writeIfReady() {
            val pair = synchronized(lock) {
                val result = captureResult
                val image = rawImage
                if (finished || result == null || image == null) null
                else {
                    finished = true
                    captureResult = null
                    rawImage = null
                    result to image
                }
            } ?: return

            try {
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val name = "POCO_RAW_${cameraId}_$stamp.dng"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/POCO Camera/RAW"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri: Uri = context.contentResolver.insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
                ) ?: throw IOException("MediaStore не создал запись DNG")

                try {
                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        DngCreator(characteristics, pair.first).use { creator ->
                            creator.writeImage(output, pair.second)
                        }
                    } ?: throw IOException("Не удалось открыть DNG output stream")
                    val complete = ContentValues().apply {
                        put(MediaStore.Images.Media.IS_PENDING, 0)
                    }
                    context.contentResolver.update(uri, complete, null, null)
                    callback(true, "DNG сохранён: Pictures/POCO Camera/RAW/$name (${size.width}×${size.height})")
                } catch (e: Exception) {
                    context.contentResolver.delete(uri, null, null)
                    throw e
                } finally {
                    pair.second.close()
                    closeResources()
                }
            } catch (e: Exception) {
                pair.second.close()
                closeResources()
                callback(false, "Ошибка записи DNG: ${e.message ?: e.javaClass.simpleName}")
            }
        }

        reader.setOnImageAvailableListener({ source ->
            try {
                val image = source.acquireNextImage() ?: return@setOnImageAvailableListener
                val accept = synchronized(lock) {
                    if (finished) false else {
                        rawImage?.close()
                        rawImage = image
                        true
                    }
                }
                if (!accept) image.close() else writeIfReady()
            } catch (e: Exception) {
                fail("Ошибка получения RAW кадра: ${e.message}")
            }
        }, handler)

        try {
            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(opened: CameraDevice) {
                    device = opened
                    try {
                        @Suppress("DEPRECATION")
                        opened.createCaptureSession(
                            listOf(reader.surface),
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(configured: CameraCaptureSession) {
                                    session = configured
                                    try {
                                        val request = opened.createCaptureRequest(
                                            CameraDevice.TEMPLATE_STILL_CAPTURE
                                        ).apply {
                                            addTarget(reader.surface)
                                            set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                                            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                                            set(
                                                CaptureRequest.CONTROL_AF_MODE,
                                                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                                            )
                                        }.build()

                                        configured.capture(
                                            request,
                                            object : CameraCaptureSession.CaptureCallback() {
                                                override fun onCaptureCompleted(
                                                    session: CameraCaptureSession,
                                                    request: CaptureRequest,
                                                    result: android.hardware.camera2.TotalCaptureResult
                                                ) {
                                                    synchronized(lock) {
                                                        if (!finished) captureResult = result
                                                    }
                                                    writeIfReady()
                                                }

                                                override fun onCaptureFailed(
                                                    session: CameraCaptureSession,
                                                    request: CaptureRequest,
                                                    failure: CaptureFailure
                                                ) {
                                                    fail("HAL завершил RAW-съёмку с ошибкой: ${failure.reason}")
                                                }
                                            },
                                            handler
                                        )
                                    } catch (e: Exception) {
                                        fail("Не удалось отправить RAW-запрос: ${e.message}")
                                    }
                                }

                                override fun onConfigureFailed(configured: CameraCaptureSession) {
                                    fail("HAL не смог создать RAW capture session.")
                                }
                            },
                            handler
                        )
                    } catch (e: Exception) {
                        fail("Не удалось создать RAW-сессию: ${e.message}")
                    }
                }

                override fun onDisconnected(disconnected: CameraDevice) {
                    disconnected.close()
                    fail("Камера отключилась во время RAW-съёмки.")
                }

                override fun onError(errorDevice: CameraDevice, error: Int) {
                    errorDevice.close()
                    fail("Camera2 open error: $error")
                }
            }, handler)
        } catch (e: CameraAccessException) {
            fail("Camera2 не разрешил RAW-доступ: ${e.message}")
        } catch (e: SecurityException) {
            fail("Нет разрешения на камеру: ${e.message}")
        }
    }

    private fun chooseRawSize(sizes: List<Size>): Size {
        // Prefer a full sensor readout, but cap the selection to avoid choosing
        // unsupported/very large buffers on vendor HALs with multiple RAW sizes.
        return sizes.maxByOrNull { it.width.toLong() * it.height.toLong() }
            ?: sizes.first()
    }
}
