package com.junuh.v30playerhome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.widget.ImageView

/** A true 1:1 album-art surface; the image is clipped to its rounded background. */
class SquareAlbumArtView : ImageView {
    private val clipPath = Path()
    private val clipBounds = RectF()
    private var cornerRadiusDp = 18f

    constructor(context: Context) : super(context) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init()
    }

    private fun init() {
        setBackgroundResource(R.drawable.cover_placeholder)
        // V30's legacy renderer ignores clipToOutline on this dynamically sized ImageView.
        // Render this one view in software and clip its complete draw pass ourselves.
        clipToOutline = false
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        foreground = RoundedCornerMaskDrawable(cornerRadiusDp * resources.displayMetrics.density)
    }

    fun setCornerRadiusDp(value: Float) {
        cornerRadiusDp = value
        foreground = RoundedCornerMaskDrawable(cornerRadiusDp * resources.displayMetrics.density)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(width, width)
    }

    override fun draw(canvas: Canvas) {
        val radius = cornerRadiusDp * resources.displayMetrics.density
        clipBounds.set(0f, 0f, width.toFloat(), height.toFloat())
        clipPath.reset()
        clipPath.addRoundRect(clipBounds, radius, radius, Path.Direction.CW)
        val save = canvas.save()
        canvas.clipPath(clipPath)
        super.draw(canvas)
        canvas.restoreToCount(save)
    }
}
