package com.junuh.v30playerhome

import android.content.Context
import android.graphics.Rect
import android.text.TextUtils
import android.util.AttributeSet
import android.widget.TextView

/**
 * Uses Android's own marquee engine instead of manually translating the text.
 * The framework handles clipping, the full final glyph, and the pause before
 * restarting; this view only keeps the marquee eligible for focus.
 */
class SmoothMarqueeTextView : TextView {
    constructor(context: Context) : super(context) {
        init()
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init()
    }

    private fun init() {
        setSingleLine(true)
        setHorizontallyScrolling(true)
        ellipsize = TextUtils.TruncateAt.MARQUEE
        marqueeRepeatLimit = -1
        isFocusable = true
        isFocusableInTouchMode = true
        isSelected = true
    }

    override fun setText(text: CharSequence?, type: BufferType?) {
        super.setText(text, type)
        // Metadata changes must not leave the replacement title unselected.
        isSelected = true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isSelected = true
    }

    // The player controls own normal focus, so marquee cannot rely on it.
    override fun isFocused(): Boolean = true

    override fun onFocusChanged(focused: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        if (focused) super.onFocusChanged(true, direction, previouslyFocusedRect)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        if (hasWindowFocus) super.onWindowFocusChanged(true)
    }
}
