package com.junuh.v30playerhome

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable

/** Covers the four outer corners; reliable on the V30 renderer where ImageView clipping is ignored. */
class RoundedCornerMaskDrawable(private val radiusPx: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
    }
    private val outside = Path()
    private val maskBounds = RectF()

    override fun draw(canvas: Canvas) {
        maskBounds.set(bounds)
        outside.reset()
        outside.fillType = Path.FillType.EVEN_ODD
        outside.addRect(maskBounds, Path.Direction.CW)
        outside.addRoundRect(maskBounds, radiusPx, radiusPx, Path.Direction.CW)
        canvas.drawPath(outside, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}
