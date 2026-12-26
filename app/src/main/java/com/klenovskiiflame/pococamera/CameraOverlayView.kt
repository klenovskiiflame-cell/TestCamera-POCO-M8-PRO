package com.klenovskiiflame.pococamera

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/**
 * Lightweight composition overlay. It draws no pixels into the captured image.
 */
class CameraOverlayView(context: Context) : View(context) {

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        alpha = 115
        strokeWidth = resources.displayMetrics.density
        style = Paint.Style.STROKE
    }

    private val levelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(80, 220, 180)
        strokeWidth = 2.0f * resources.displayMetrics.density
        style = Paint.Style.STROKE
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
        rollDegrees = degrees.coerceIn(-180f, 180f)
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
            canvas.save()
            canvas.rotate(-rollDegrees, w / 2f, h / 2f)
            val halfLength = w * 0.22f
            canvas.drawLine(
                w / 2f - halfLength,
                h / 2f,
                w / 2f + halfLength,
                h / 2f,
                levelPaint
            )
            canvas.drawCircle(w / 2f, h / 2f, 5f * resources.displayMetrics.density, levelPaint)
            canvas.restore()
        }
    }
}
