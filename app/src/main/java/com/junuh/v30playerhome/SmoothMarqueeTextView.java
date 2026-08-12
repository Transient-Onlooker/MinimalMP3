package com.junuh.v30playerhome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.animation.LinearInterpolator;
import android.widget.TextView;

/** A deterministic title scroller that does not restart when media metadata is refreshed. */
public final class SmoothMarqueeTextView extends TextView {
    private ValueAnimator animation;
    private final Runnable startScroll = this::startScroll;

    public SmoothMarqueeTextView(Context context) { super(context); init(); }
    public SmoothMarqueeTextView(Context context, AttributeSet attrs) { super(context, attrs); init(); }

    private void init() {
        setSingleLine(true);
        setHorizontallyScrolling(true);
        setEllipsize(null);
    }
    @Override public void setText(CharSequence text, BufferType type) {
        super.setText(text, type);
        restartAfterDelay();
    }
    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        restartAfterDelay();
    }
    private void restartAfterDelay() {
        removeCallbacks(startScroll);
        if (animation != null) { animation.cancel(); animation = null; }
        scrollTo(0, 0);
        postDelayed(startScroll, 2000);
    }
    private void startScroll() {
        if (getLayout() == null || getLineCount() == 0) return;
        int textWidth = (int) Math.ceil(getLayout().getLineWidth(0));
        int overflow = textWidth - getWidth();
        if (overflow <= 0) return;
        animation = ValueAnimator.ofInt(0, overflow);
        animation.setDuration(Math.max(1800, Math.round(overflow / 42f * 1000f)));
        animation.setInterpolator(new LinearInterpolator());
        animation.setRepeatCount(ValueAnimator.INFINITE);
        animation.setRepeatMode(ValueAnimator.REVERSE);
        animation.addUpdateListener(value -> scrollTo((Integer) value.getAnimatedValue(), 0));
        animation.start();
    }
    @Override protected void onDetachedFromWindow() {
        removeCallbacks(startScroll);
        if (animation != null) animation.cancel();
        super.onDetachedFromWindow();
    }
}
