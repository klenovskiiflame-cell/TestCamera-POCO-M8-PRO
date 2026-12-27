package com.klenovskiiflame.pococamera

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import java.util.Locale
import kotlin.math.abs

/**
 * Viewfinder-only composition aids. Nothing drawn here is written into a photo.
 */
class CameraOverlayView(context: Context) : View(context) {

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        alpha = 88
        strokeWidth = resources.displayMetrics.density
        style = Paint.Style.STROKE
    }

    private val levelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 190, 70)
        strokeWidth = 2.2f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }

    private val levelCenterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val levelPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(205, 18, 20, 23)
        style = Paint.Style.FILL
    }

    private val levelTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 13f * resources.displayMetrics.scaledDensity
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        setShadowLayer(2f * resources.displayMetrics.density, 0f, 1f, Color.BLACK)
    }

    var gridEnabled: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var levelEnabled: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private var rollDegrees = 0f
    private var isLevel = false

    fun updateRoll(degrees: Float) {
        var normalized = degrees
        while (normalized > 90f) normalized -= 180f
        while (normalized < -90f) normalized += 180f
        rollDegrees = normalized
        isLevel = abs(normalized) <= 1.2f
        levelPaint.color = if (isLevel) Color.rgb(72, 224, 154)
            else Color.rgb(255, 190, 70)
        levelTextPaint.color = if (isLevel) Color.rgb(100, 245, 175)
            else Color.WHITE
        if (levelEnabled) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val density = resources.displayMetrics.density

        if (gridEnabled) {
            canvas.drawLine(w / 3f, 0f, w / 3f, h, gridPaint)
            canvas.drawLine(2f * w / 3f, 0f, 2f * w / 3f, h, gridPaint)
            canvas.drawLine(0f, h / 3f, w, h / 3f, gridPaint)
            canvas.drawLine(0f, 2f * h / 3f, w, 2f * h / 3f, gridPaint)
        }

        if (levelEnabled) {
            val cx = w / 2f
            val cy = h / 2f
            val halfLength = (w * 0.19f).coerceAtMost(180f * density)
            canvas.save()
            canvas.rotate(rollDegrees, cx, cy)
            canvas.drawLine(cx - halfLength, cy, cx + halfLength, cy, levelPaint)
            val markerRadius = 5f * density
            canvas.drawCircle(cx, cy, markerRadius + 2f * density, levelCenterPaint)
            canvas.drawCircle(cx, cy, markerRadius, levelPaint)
            canvas.restore()

            val angle = if (abs(rollDegrees) < 0.05f) "0.0°"
                else String.format(Locale.US, "%+.1f°", rollDegrees)
            val label = (if (isLevel) "РОВНО  ·  " else "НАКЛОН  ·  ") + angle
            val textWidth = levelTextPaint.measureText(label)
            val horizontalPadding = 13f * density
            val pillHeight = 32f * density
            val baseline = cy + halfLength + 28f * density
            val pill = RectF(
                cx - textWidth / 2f - horizontalPadding,
                baseline - 22f * density,
                cx + textWidth / 2f + horizontalPadding,
                baseline + 8f * density
            )
            canvas.drawRoundRect(pill, 16f * density, 16f * density, levelPillPaint)
            canvas.drawText(label, cx, baseline, levelTextPaint)
        }
    }
}
