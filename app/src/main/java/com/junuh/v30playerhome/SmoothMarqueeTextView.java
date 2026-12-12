package com.junuh.v30playerhome;

import android.content.Context;
import android.graphics.Rect;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.widget.TextView;

/**
 * Uses Android's own marquee engine instead of manually translating the text.
 * The framework handles clipping, the full final glyph, and the pause before
 * restarting; this view only keeps the marquee eligible for focus.
 */
public final class SmoothMarqueeTextView extends TextView {
    public SmoothMarqueeTextView(Context context) { super(context); init(); }
    public SmoothMarqueeTextView(Context context, AttributeSet attrs) { super(context, attrs); init(); }

    private void init() {
        setSingleLine(true);
        setHorizontallyScrolling(true);
        setEllipsize(TextUtils.TruncateAt.MARQUEE);
        setMarqueeRepeatLimit(-1);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setSelected(true);
    }

    @Override public void setText(CharSequence text, BufferType type) {
        super.setText(text, type);
        // Metadata changes must not leave the replacement title unselected.
        setSelected(true);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        setSelected(true);
    }

    // The player controls own normal focus, so marquee cannot rely on it.
    @Override public boolean isFocused() { return true; }
    @Override protected void onFocusChanged(boolean focused, int direction, Rect previouslyFocusedRect) {
        if (focused) super.onFocusChanged(true, direction, previouslyFocusedRect);
    }
    @Override public void onWindowFocusChanged(boolean hasWindowFocus) {
        if (hasWindowFocus) super.onWindowFocusChanged(true);
    }
}
