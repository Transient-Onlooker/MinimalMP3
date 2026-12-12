package com.junuh.v30playerhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.widget.ImageView;

/** A true 1:1 album-art surface; the image is clipped to its rounded background. */
public class SquareAlbumArtView extends ImageView {
    private final Path clipPath = new Path();
    private final RectF clipBounds = new RectF();
    private float cornerRadiusDp = 18f;

    public SquareAlbumArtView(Context context) { super(context); init(); }
    public SquareAlbumArtView(Context context, AttributeSet attrs) { super(context, attrs); init(); }

    private void init() {
        setBackgroundResource(R.drawable.cover_placeholder);
        // V30's legacy renderer ignores clipToOutline on this dynamically sized ImageView.
        // Render this one view in software and clip its complete draw pass ourselves.
        setClipToOutline(false);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        setForeground(new RoundedCornerMaskDrawable(cornerRadiusDp * getResources().getDisplayMetrics().density));
    }

    public void setCornerRadiusDp(float value) {
        cornerRadiusDp = value;
        setForeground(new RoundedCornerMaskDrawable(cornerRadiusDp * getResources().getDisplayMetrics().density));
        invalidate();
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        setMeasuredDimension(width, width);
    }

    @Override public void draw(Canvas canvas) {
        float radius = cornerRadiusDp * getResources().getDisplayMetrics().density;
        clipBounds.set(0, 0, getWidth(), getHeight());
        clipPath.reset();
        clipPath.addRoundRect(clipBounds, radius, radius, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clipPath);
        super.draw(canvas);
        canvas.restoreToCount(save);
    }

}
