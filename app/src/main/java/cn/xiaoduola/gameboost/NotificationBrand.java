package cn.xiaoduola.gameboost;

import android.app.Notification;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import java.lang.reflect.Field;
import java.util.Locale;

/** Keep artwork out of the right-hand large-icon slot; MIUI can use our own left icon. */
final class NotificationBrand {
    private NotificationBrand() {}

    interface CustomIconAccess { boolean enable(Notification notification); }
    private static final CustomIconAccess MIUI = miuiAccess(Notification.class, Build.MANUFACTURER);
    private static Icon blueIcon;

    static Notification build(Context context, Notification.Builder builder) {
        return build(context, builder, MIUI);
    }

    static Notification build(Context context, Notification.Builder builder, CustomIconAccess access) {
        // Always retain a valid monochrome status-bar icon on standard Android or denied OEM APIs.
        if (access == null) return builder.build();
        Notification colored = builder.setSmallIcon(blueIcon(context)).build();
        return access.enable(colored) ? colored : builder.setSmallIcon(R.drawable.ic_stat_gameboost).build();
    }

    static CustomIconAccess miuiAccess(Class<? extends Notification> type, String manufacturer) {
        String maker = manufacturer.toLowerCase(Locale.ROOT);
        if (!maker.equals("xiaomi") && !maker.equals("redmi") && !maker.equals("poco")) return null;
        try {
            // MIUI's existing extension is optional. Never replace it or change other notification settings.
            Field extra = type.getField("extraNotification");
            Field custom = extra.getType().getField("customizedIcon");
            return new CustomIconAccess() {
                private volatile boolean unavailable;
                @Override public boolean enable(Notification n) {
                    if (unavailable) return false;
                    try {
                        Object extension = extra.get(n);
                        if (extension == null) { unavailable = true; return false; }
                        custom.setBoolean(extension, true);
                        return true;
                    } catch (ReflectiveOperationException | RuntimeException ignored) {
                        unavailable = true;
                        return false;
                    }
                }
            };
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    static synchronized Icon blueIcon(Context context) {
        if (blueIcon == null) {
            // Send actual pixels, avoiding an OEM resource/app-icon cache and its legacy mint artwork.
            Bitmap bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.WHITE);
            canvas.drawRoundRect(0, 0, 96, 96, 22, 22, paint);
            Drawable bell = context.getDrawable(R.drawable.ic_launcher_bell_blue);
            bell.setBounds(2, 2, 94, 94);
            bell.draw(canvas);
            blueIcon = Icon.createWithBitmap(bitmap);
        }
        return blueIcon;
    }
}
