package com.nova.gpsjoystick

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

class JoystickView(context: Context, private val changed: (Float, Float) -> Unit) : View(context) {
    private val bg = Paint(3).apply { color = 0xAA111827.toInt() }
    private val ring = Paint(3).apply { color = 0xCCFFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 4f }
    private val knob = Paint(3).apply { color = 0xFF38BDF8.toInt() }
    private var dx = 0f
    private var dy = 0f
    private var active = false

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val cx = width / 2f; val cy = height / 2f
        val radius = minOf(width, height) * 0.43f
        c.drawCircle(cx, cy, radius, bg)
        c.drawCircle(cx, cy, radius, ring)
        val maxMove = radius * 0.62f
        c.drawCircle(cx + dx * maxMove, cy + dy * maxMove, radius * 0.30f, knob)
        val label = Paint(3).apply { color = Color.WHITE; textSize = 18f; textAlign = Paint.Align.CENTER }
        c.drawText("GPS", cx, cy + radius + 18f, label)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val cx = width / 2f; val cy = height / 2f
        val maxMove = minOf(width, height) * 0.43f * 0.62f
        when (e.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                var x = (e.x - cx) / maxMove
                var y = (e.y - cy) / maxMove
                val length = hypot(x, y)
                if (length > 1f) { x /= length; y /= length }
                dx = x; dy = y; active = true
                changed(dx, dy); invalidate(); return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dx = 0f; dy = 0f; active = false
                changed(0f, 0f); invalidate(); performClick(); return true
            }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
}
