package com.junuh.v30playerhome;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Covers the four outer corners; reliable on the V30 renderer where ImageView clipping is ignored. */
public final class RoundedCornerMaskDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outside = new Path();
    private final RectF bounds = new RectF();
    private float radiusPx;

    public RoundedCornerMaskDrawable(float radiusPx) { this.radiusPx = radiusPx; paint.setColor(Color.BLACK); }
    @Override public void draw(Canvas canvas) {
        android.graphics.Rect raw = getBounds();
        bounds.set(raw.left, raw.top, raw.right, raw.bottom);
        outside.reset();
        outside.setFillType(Path.FillType.EVEN_ODD);
        outside.addRect(bounds, Path.Direction.CW);
        outside.addRoundRect(bounds, radiusPx, radiusPx, Path.Direction.CW);
        canvas.drawPath(outside, paint);
    }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter colorFilter) { }
    @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
}
