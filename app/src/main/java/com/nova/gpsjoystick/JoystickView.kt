package com.nova.gpsjoystick

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import kotlin.math.hypot
import kotlin.math.min

/** Joystick flutuante com zona morta, retorno animado e alça para reposicionar a janela. */
class JoystickView(context: Context, private val changed: (Float, Float) -> Unit) : View(context) {
    var onDragHandleDown: ((Float, Float) -> Unit)? = null
    var onDragHandleMoved: ((Float, Float) -> Unit)? = null

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC111827.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xD9FFFFFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 3.5f
    }
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF38BDF8.toInt() }
    private val knobEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xCC0F172A.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f
    }
    private val gripBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6FFFFFF.toInt() }
    private val gripLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF334155.toInt(); strokeWidth = 2.5f; strokeCap = Paint.Cap.ROUND
    }
    private var dx = 0f
    private var dy = 0f
    private var activePointerId = -1
    private var dragPointerId = -1
    private var knobAnimator: ValueAnimator? = null
    private val deadZone = 0.10f
    private val gripHit = RectF()
    private val centerX get() = width / 2f
    private val centerY get() = height / 2f
    private val outerRadius get() = min(width, height) * 0.43f
    private val maxMove get() = outerRadius * 0.62f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        gripHit.set(0f, 0f, w * 0.27f, h * 0.27f)
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        c.drawCircle(centerX, centerY, outerRadius, bg)
        c.drawCircle(centerX, centerY, outerRadius, ring)
        val radius = outerRadius * 0.29f
        val kx = centerX + dx * maxMove
        val ky = centerY + dy * maxMove
        c.drawCircle(kx, ky, radius, knob)
        c.drawCircle(kx, ky, radius, knobEdge)
        val gr = min(width, height) * 0.105f
        val gx = gr * 1.25f
        val gy = gr * 1.25f
        c.drawCircle(gx, gy, gr, gripBg)
        for (i in -1..1) {
            val yy = gy + i * gr * 0.30f
            c.drawLine(gx - gr * 0.48f, yy, gx + gr * 0.48f, yy, gripLine)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val idx = e.actionIndex
        val pointerId = e.getPointerId(idx)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (gripHit.contains(e.x, e.y)) {
                    dragPointerId = pointerId
                    onDragHandleDown?.invoke(e.rawX, e.rawY)
                } else {
                    activePointerId = pointerId
                    updateStick(e.x, e.y)
                }
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (dragPointerId == -1 && gripHit.contains(e.getX(idx), e.getY(idx))) {
                    dragPointerId = pointerId
                    onDragHandleDown?.invoke(e.getRawX(idx), e.getRawY(idx))
                    return true
                }
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragPointerId != -1) {
                    val di = e.findPointerIndex(dragPointerId)
                    if (di >= 0) onDragHandleMoved?.invoke(e.getRawX(di), e.getRawY(di))
                }
                if (activePointerId != -1) {
                    val ai = e.findPointerIndex(activePointerId)
                    if (ai >= 0) updateStick(e.getX(ai), e.getY(ai))
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (pointerId == dragPointerId) dragPointerId = -1
                if (pointerId == activePointerId) {
                    activePointerId = -1
                    animateToCenter()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragPointerId = -1
                activePointerId = -1
                animateToCenter()
                performClick()
                return true
            }
        }
        return true
    }

    private fun updateStick(x: Float, y: Float) {
        knobAnimator?.cancel()
        val rawX = (x - centerX) / maxMove
        val rawY = (y - centerY) / maxMove
        val length = hypot(rawX, rawY)
        val scale = if (length > 1f) 1f / length else 1f
        val nx = rawX * scale
        val ny = rawY * scale
        val magnitude = length.coerceAtMost(1f)
        val force = if (magnitude <= deadZone) 0f else
            ((magnitude - deadZone) / (1f - deadZone)).coerceIn(0f, 1f)
        dx = if (force == 0f) 0f else nx * magnitude
        dy = if (force == 0f) 0f else ny * magnitude
        changed(if (force == 0f) 0f else nx * force, if (force == 0f) 0f else ny * force)
        invalidate()
    }

    private fun animateToCenter() {
        val startX = dx
        val startY = dy
        knobAnimator?.cancel()
        changed(0f, 0f)
        knobAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 180L
            interpolator = OvershootInterpolator(1.4f)
            addUpdateListener {
                val f = it.animatedValue as Float
                dx = startX * f
                dy = startY * f
                invalidate()
            }
            start()
        }
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDetachedFromWindow() {
        knobAnimator?.cancel()
        knobAnimator = null
        super.onDetachedFromWindow()
    }
}
