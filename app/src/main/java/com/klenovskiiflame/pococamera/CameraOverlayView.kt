package com.klenovskiiflame.pococamera

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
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
        strokeWidth = 2f * resources.displayMetrics.density
        style = Paint.Style.FILL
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

    fun updateRoll(degrees: Float) {
        var normalized = degrees
        while (normalized > 90f) normalized -= 180f
        while (normalized < -90f) normalized += 180f
        rollDegrees = normalized
        levelPaint.color = if (abs(normalized) <= 1.2f) Color.rgb(72, 224, 154)
            else Color.rgb(255, 190, 70)
        if (levelEnabled) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()

        if (gridEnabled) {
            canvas.drawLine(w / 3f, 0f, w / 3f, h, gridPaint)
            canvas.drawLine(2f * w / 3f, 0f, 2f * w / 3f, h, gridPaint)
            canvas.drawLine(0f, h / 3f, w, h / 3f, gridPaint)
            canvas.drawLine(0f, 2f * h / 3f, w, 2f * h / 3f, gridPaint)
        }

        if (levelEnabled) {
            val cx = w / 2f
            val cy = h / 2f
            val halfLength = (w * 0.19f).coerceAtMost(180f * resources.displayMetrics.density)
            canvas.save()
            canvas.rotate(-rollDegrees, cx, cy)
            canvas.drawLine(cx - halfLength, cy, cx + halfLength, cy, levelPaint)
            val markerRadius = 5f * resources.displayMetrics.density
            canvas.drawCircle(cx, cy, markerRadius + 2f * resources.displayMetrics.density, levelCenterPaint)
            canvas.drawCircle(cx, cy, markerRadius, levelPaint)
            canvas.restore()
        }
    }
}
