package com.vignesh.applock.lock

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.min

/** 3x3 dot grid. Draw a line through the dots; result is like "0-4-8-5". */
class PatternView(ctx: Context) : View(ctx) {

    var onComplete: ((List<Int>) -> Unit)? = null

    private val selected = mutableListOf<Int>()
    private val centers = Array(9) { PointF() }
    private var cell = 0f
    private var fingerX = 0f
    private var fingerY = 0f
    private var tracking = false
    private var error = false
    private val dp = resources.displayMetrics.density

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#5C6672") }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5 * dp
        strokeCap = Paint.Cap.ROUND
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val max = (300 * dp).toInt()
        var size = min(w, max)
        if (h > 0) size = min(size, h)
        setMeasuredDimension(size, size)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        cell = min(w, h) / 3f
        for (i in 0 until 9) {
            centers[i].set(cell * (i % 3) + cell / 2, cell * (i / 3) + cell / 2)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val color = if (error) Color.parseColor("#FF6B6B") else Color.parseColor("#8C9EFF")
        activePaint.color = color
        linePaint.color = color
        for (i in 1 until selected.size) {
            val a = centers[selected[i - 1]]; val b = centers[selected[i]]
            canvas.drawLine(a.x, a.y, b.x, b.y, linePaint)
        }
        if (tracking && selected.isNotEmpty()) {
            val a = centers[selected.last()]
            canvas.drawLine(a.x, a.y, fingerX, fingerY, linePaint)
        }
        for (i in 0 until 9) {
            val c = centers[i]
            if (i in selected) {
                canvas.drawCircle(c.x, c.y, 14 * dp, activePaint)
            } else {
                canvas.drawCircle(c.x, c.y, 7 * dp, dotPaint)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                reset()
                tracking = true
                hit(e.x, e.y)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return true
                fingerX = e.x; fingerY = e.y
                hit(e.x, e.y)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!tracking) return true
                tracking = false
                invalidate()
                if (selected.isNotEmpty() && e.actionMasked == MotionEvent.ACTION_UP) {
                    onComplete?.invoke(selected.toList())
                }
            }
        }
        return true
    }

    private fun hit(x: Float, y: Float) {
        fingerX = x; fingerY = y
        for (i in 0 until 9) {
            if (i in selected) continue
            val c = centers[i]
            if (hypot(x - c.x, y - c.y) < cell * 0.32f) {
                // Add the dot in between if you skip over one (like 0 -> 2 adds 1).
                selected.lastOrNull()?.let { last ->
                    val r1 = last / 3; val c1 = last % 3; val r2 = i / 3; val c2 = i % 3
                    if ((r1 + r2) % 2 == 0 && (c1 + c2) % 2 == 0) {
                        val mid = ((r1 + r2) / 2) * 3 + (c1 + c2) / 2
                        if (mid !in selected) selected.add(mid)
                    }
                }
                selected.add(i)
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                invalidate()
                break
            }
        }
    }

    fun showError() {
        error = true
        invalidate()
        postDelayed({ reset() }, 700)
    }

    fun reset() {
        selected.clear()
        error = false
        tracking = false
        invalidate()
    }
}
