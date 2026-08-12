package com.junuh.v30playerhome;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.Button;

/** Replaces the play/pause glyph swap with a compact shape transformation. */
public final class MorphingPlayPauseButton extends Button {
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path leftShape = new Path();
    private final Path rightShape = new Path();
    private float progress;
    private boolean playing;

    public MorphingPlayPauseButton(Context context) {
        super(context);
        iconPaint.setColor(Color.rgb(238, 244, 239));
        setTextColor(Color.TRANSPARENT);
    }

    @Override public void setText(CharSequence text, BufferType type) {
        boolean nextPlaying = isPauseGlyph(text);
        boolean changed = playing != nextPlaying;
        playing = nextPlaying;
        super.setText("", type);
        if (!changed || getWidth() == 0) { progress = nextPlaying ? 1f : 0f; invalidate(); return; }
        ValueAnimator animation = ValueAnimator.ofFloat(progress, nextPlaying ? 1f : 0f);
        animation.setDuration(220);
        animation.setInterpolator(new AccelerateDecelerateInterpolator());
        animation.addUpdateListener(value -> { progress = (float) value.getAnimatedValue(); invalidate(); });
        animation.start();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(getWidth(), getHeight()) * .51f;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float t = progress;
        // The triangle separates into two vertical pause bars (Ⅱ) while it animates.
        float triangleLeft = cx - size * .42f, triangleRight = cx + size * .54f;
        float triangleTop = cy - size * .58f, triangleBottom = cy + size * .58f;
        float pauseTop = cy - size * .46f, pauseBottom = cy + size * .46f;
        float barWidth = size * .23f, gap = size * .20f;
        float leftBarStart = cx - gap * .5f - barWidth, leftBarEnd = cx - gap * .5f;
        float rightBarStart = cx + gap * .5f, rightBarEnd = cx + gap * .5f + barWidth;

        leftShape.reset();
        leftShape.moveTo(lerp(triangleLeft, leftBarStart, t), lerp(triangleTop, pauseTop, t));
        leftShape.lineTo(lerp(triangleLeft, leftBarStart, t), lerp(triangleBottom, pauseBottom, t));
        leftShape.lineTo(lerp(triangleRight, leftBarEnd, t), lerp(cy, pauseBottom, t));
        leftShape.lineTo(lerp(triangleRight, leftBarEnd, t), lerp(cy, pauseTop, t));
        leftShape.close();

        rightShape.reset();
        rightShape.moveTo(lerp(triangleLeft, rightBarStart, t), lerp(triangleTop, pauseTop, t));
        rightShape.lineTo(lerp(triangleLeft, rightBarStart, t), lerp(triangleBottom, pauseBottom, t));
        rightShape.lineTo(lerp(triangleRight, rightBarEnd, t), lerp(cy, pauseBottom, t));
        rightShape.lineTo(lerp(triangleRight, rightBarEnd, t), lerp(cy, pauseTop, t));
        rightShape.close();
        canvas.drawPath(leftShape, iconPaint);
        canvas.drawPath(rightShape, iconPaint);
    }

    private static boolean isPauseGlyph(CharSequence text) {
        if (text == null) return false;
        String value = text.toString();
        return value.indexOf('\u2161') >= 0 || value.indexOf('\u23f8') >= 0;
    }
    private static float lerp(float start, float end, float amount) { return start + (end - start) * amount; }
}
