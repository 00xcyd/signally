package org.signalscout.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat

class ScanPulseView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.status_dot)
    }

    private var phase = 0f
    private var active = false

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1600
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    fun setActive(active: Boolean) {
        if (this.active == active) return
        this.active = active
        if (active) {
            animator.start()
        } else {
            animator.cancel()
            phase = 0f
        }
        invalidate()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!active) return

        val centerX = width / 2f
        val centerY = height / 2f
        val minRadius = 12f * density
        val maxRadius = (minOf(width, height) / 2f) - 2.5f * density
        if (maxRadius <= minRadius) return

        for (index in 0 until 3) {
            val progress = (phase + index / 3f) % 1f
            val radius = minRadius + (maxRadius - minRadius) * progress
            paint.alpha = ((1f - progress) * 210f).toInt().coerceIn(0, 255)
            paint.strokeWidth = (2.2f - 0.9f * progress) * density
            canvas.drawCircle(centerX, centerY, radius, paint)
        }
    }
}
