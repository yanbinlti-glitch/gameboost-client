package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

final class RouteLoadIcon extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final DeviceClient.RouteLoad load;

    RouteLoadIcon(Context context, DeviceClient.RouteLoad load) {
        super(context);
        this.load = load;
        // The route row announces the load along with its name and selection state.
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int save = canvas.save();
        canvas.scale(getWidth() / 24f, getHeight() / 20f);
        int filled = load.color();
        int unfilled = ThemePalette.alpha(ThemePalette.current().muted, .28f);
        for (int i = 0; i < 4; i++) {
            float left = 2 + i * 5.5f;
            paint.setColor(i < load.filledBars ? filled : unfilled);
            canvas.drawRoundRect(left, 13 - i * 4, left + 3.5f, 18, 1f, 1f, paint);
        }
        canvas.restoreToCount(save);
    }
}
