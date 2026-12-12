package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

/** A circular preview; the stored square is displayed through the existing circular avatar view. */
@android.annotation.SuppressLint("ViewConstructor") // Built only with a decoded image; never inflated from XML.
final class AvatarCropView extends View {
    private final Bitmap image;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path shade = new Path();
    private final RectF crop = new RectF();
    private final RectF destination = new RectF();
    private final ScaleGestureDetector gestures;
    private float scale, minimum, x, y, lastX, lastY;
    private Bundle pending;

    AvatarCropView(Context context, Bitmap image, Bundle saved) {
        super(context); this.image = image; pending = saved;
        setTag("avatar_crop_view"); setContentDescription("圆形头像裁剪框，可单指拖动、双指缩放");
        gestures = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector detector) {
                zoom(detector.getScaleFactor(), detector.getFocusX(), detector.getFocusY()); return true;
            }
        });
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        Bundle position = minimum > 0 ? position() : pending;
        float edge = Math.min(w, h) * .84f;
        crop.set((w - edge) / 2, (h - edge) / 2, (w + edge) / 2, (h + edge) / 2);
        minimum = edge / Math.min(image.getWidth(), image.getHeight());
        float zoom = position == null ? 1 : position.getFloat("zoom", 1);
        scale = minimum * Math.max(1, Math.min(6, zoom));
        x = crop.centerX() - (position == null ? .5f : position.getFloat("cx", .5f)) * image.getWidth() * scale;
        y = crop.centerY() - (position == null ? .5f : position.getFloat("cy", .5f)) * image.getHeight() * scale;
        pending = null; clamp();
    }

    Bundle position() {
        Bundle value = new Bundle();
        if (minimum <= 0) return pending == null ? value : new Bundle(pending);
        value.putFloat("zoom", scale / minimum);
        value.putFloat("cx", (crop.centerX() - x) / (image.getWidth() * scale));
        value.putFloat("cy", (crop.centerY() - y) / (image.getHeight() * scale));
        return value;
    }

    void move(float dx, float dy) { x += dx; y += dy; clamp(); invalidate(); }
    void zoom(float factor, float focusX, float focusY) {
        if (minimum <= 0 || !Float.isFinite(factor) || factor <= 0) return;
        float next = Math.max(minimum, Math.min(minimum * 6, scale * factor));
        x = focusX - (focusX - x) * next / scale; y = focusY - (focusY - y) * next / scale;
        scale = next; clamp(); invalidate();
    }
    private void clamp() {
        x = Math.max(crop.right - image.getWidth() * scale, Math.min(crop.left, x));
        y = Math.max(crop.bottom - image.getHeight() * scale, Math.min(crop.top, y));
    }

    @Override protected void onDraw(Canvas canvas) {
        // The shared glass UI allows child shadows outside bounds. The photo must stay in its own viewport.
        canvas.save(); canvas.clipRect(0, 0, getWidth(), getHeight());
        canvas.drawColor(Color.BLACK);
        if (image.isRecycled() || minimum <= 0) { canvas.restore(); return; }
        paint.setStyle(Paint.Style.FILL); paint.setColor(Color.WHITE);
        destination.set(x, y, x + image.getWidth() * scale, y + image.getHeight() * scale);
        canvas.drawBitmap(image, null, destination, paint);
        shade.reset(); shade.setFillType(Path.FillType.EVEN_ODD);
        shade.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
        shade.addCircle(crop.centerX(), crop.centerY(), crop.width() / 2, Path.Direction.CW);
        paint.setColor(0xA6000000); canvas.drawPath(shade, paint);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(SoftUi.dp(getContext(), 1.5f)); paint.setColor(Color.WHITE);
        canvas.drawCircle(crop.centerX(), crop.centerY(), crop.width() / 2, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.restore();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        gestures.onTouchEvent(event);
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        if (event.getActionMasked() == MotionEvent.ACTION_MOVE && !gestures.isInProgress() && event.getPointerCount() == 1)
            move(event.getX() - lastX, event.getY() - lastY);
        // Rebase after a pointer leaves, so the remaining finger cannot jump the image.
        int index = event.getActionMasked() == MotionEvent.ACTION_POINTER_UP && event.getActionIndex() == 0 ? 1 : 0;
        lastX = event.getX(index); lastY = event.getY(index);
        if (event.getActionMasked() == MotionEvent.ACTION_UP) performClick();
        return true;
    }
    @Override public boolean performClick() { super.performClick(); return true; }

    Bitmap cropped() {
        if (minimum <= 0 || image.isRecycled()) throw new IllegalStateException("图片尚未准备好");
        float left = (crop.left - x) / scale, top = (crop.top - y) / scale, edge = crop.width() / scale;
        Bitmap output = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output); canvas.drawColor(Color.BLACK);
        Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float factor = 192 / edge;
        canvas.save(); canvas.scale(factor, factor); canvas.translate(-left, -top); canvas.drawBitmap(image, 0, 0, ink); canvas.restore();
        return output;
    }
}
