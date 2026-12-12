package com.junuh.v30playerhome

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.Button

/** Replaces the play/pause glyph swap with a compact shape transformation. */
class MorphingPlayPauseButton(context: Context) : Button(context) {
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.mono_control_active_text)
    }
    private val leftShape = Path()
    private val rightShape = Path()
    private var progress = 0f
    private var playing = false
    private var morphAnimator: ValueAnimator? = null

    fun setPlaying(nextPlaying: Boolean) {
        if (playing == nextPlaying) return
        playing = nextPlaying
        morphAnimator?.cancel()
        if (width == 0) {
            progress = if (nextPlaying) 1f else 0f
            invalidate()
            return
        }
        morphAnimator = ValueAnimator.ofFloat(progress, if (nextPlaying) 1f else 0f).apply {
            duration = 220
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        morphAnimator?.cancel()
        progress = if (playing) 1f else 0f
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height) * .43f
        val cx = width / 2f
        val cy = height / 2f
        val t = progress
        // The triangle separates into two vertical pause bars while it animates.
        val triangleLeft = cx - size * .42f
        val triangleRight = cx + size * .54f
        val triangleTop = cy - size * .58f
        val triangleBottom = cy + size * .58f
        val pauseTop = cy - size * .46f
        val pauseBottom = cy + size * .46f
        val barWidth = size * .23f
        val gap = size * .20f
        val leftBarStart = cx - gap * .5f - barWidth
        val leftBarEnd = cx - gap * .5f
        val rightBarStart = cx + gap * .5f
        val rightBarEnd = cx + gap * .5f + barWidth

        leftShape.reset()
        leftShape.moveTo(lerp(triangleLeft, leftBarStart, t), lerp(triangleTop, pauseTop, t))
        leftShape.lineTo(lerp(triangleLeft, leftBarStart, t), lerp(triangleBottom, pauseBottom, t))
        leftShape.lineTo(lerp(triangleRight, leftBarEnd, t), lerp(cy, pauseBottom, t))
        leftShape.lineTo(lerp(triangleRight, leftBarEnd, t), lerp(cy, pauseTop, t))
        leftShape.close()

        rightShape.reset()
        rightShape.moveTo(lerp(triangleLeft, rightBarStart, t), lerp(triangleTop, pauseTop, t))
        rightShape.lineTo(lerp(triangleLeft, rightBarStart, t), lerp(triangleBottom, pauseBottom, t))
        rightShape.lineTo(lerp(triangleRight, rightBarEnd, t), lerp(cy, pauseBottom, t))
        rightShape.lineTo(lerp(triangleRight, rightBarEnd, t), lerp(cy, pauseTop, t))
        rightShape.close()
        canvas.drawPath(leftShape, iconPaint)
        canvas.drawPath(rightShape, iconPaint)
    }

    private fun lerp(start: Float, end: Float, amount: Float): Float =
        start + (end - start) * amount
}
