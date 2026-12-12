package cn.xiaoduola.gameboost;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.Base64;
import android.view.View;
import org.json.JSONObject;

/** Small account-owned presentation values; credentials remain in AccountClient. */
final class AccountProfile {
    private AccountProfile() {}

    private static JSONObject profile(Context context) {
        if (!AccountClient.logged(context)) return new JSONObject();
        JSONObject cached = AccountClient.state(context).optJSONObject("account_profile");
        JSONObject value = cached == null ? null : cached.optJSONObject("profile");
        return value == null ? new JSONObject() : value;
    }

    static String nickname(Context context) {
        return profile(context).optString("nickname", "").trim().isEmpty()
                ? "游戏玩家" : profile(context).optString("nickname");
    }

    static String avatar(Context context) { return profile(context).optString("avatar", "bell"); }

    static String maskedEmail(Context context) {
        String email = AccountClient.email(context);
        int at = email.indexOf('@');
        if (at <= 0) return email;
        return email.substring(0, Math.min(3, at)) + "***" + email.substring(at);
    }

    static View avatarView(Context context, int sizeDp) {
        return avatarView(context, sizeDp, avatar(context));
    }

    static View avatarView(Context context, int sizeDp, String value) {
        AvatarView view = new AvatarView(context, value);
        int size = Math.round(sizeDp * context.getResources().getDisplayMetrics().density);
        view.setMinimumWidth(size);
        view.setMinimumHeight(size);
        view.setContentDescription("个人头像");
        return view;
    }

    private static final class AvatarView extends View {
        private final String value;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Path path = new Path();
        private final Bitmap image;
        private android.graphics.Shader nightBase;

        AvatarView(Context context, String value) {
            super(context);
            this.value = value;
            Bitmap decoded = null;
            if (value != null && value.startsWith("data:image/jpeg;base64,") && value.length() <= 98304) {
                try {
                    byte[] bytes = Base64.decode(value.substring(23), Base64.DEFAULT);
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
                    if (options.outWidth > 0 && options.outWidth <= 512 && options.outHeight > 0 && options.outHeight <= 512)
                        decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                } catch (IllegalArgumentException ignored) {}
            }
            image = decoded;
        }

        @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
            super.onSizeChanged(w,h,oldw,oldh);float size=Math.min(w,h);if(size<=0)return;
            ThemePalette night=ThemePalette.matrix(ThemePalette.current().id,true);
            nightBase=new android.graphics.LinearGradient(0,0,size,size,night.surface,night.surfaceRaised,android.graphics.Shader.TileMode.CLAMP);
        }

        @Override protected void onDraw(Canvas canvas) {
            float size = Math.min(getWidth(), getHeight());
            float left = (getWidth() - size) / 2f, top = (getHeight() - size) / 2f;
            canvas.save();
            canvas.translate(left, top);
            path.reset(); path.addCircle(size / 2, size / 2, size / 2, Path.Direction.CW);
            canvas.clipPath(path);
            paint.setColor(ThemePalette.current().surface);
            canvas.drawRect(0, 0, size, size, paint);
            if (image != null) {
                int crop = Math.min(image.getWidth(), image.getHeight());
                int x = (image.getWidth() - crop) / 2, y = (image.getHeight() - crop) / 2;
                canvas.drawBitmap(image, new Rect(x, y, x + crop, y + crop), new RectF(0, 0, size, size), paint);
            } else if ("mountain".equals(value)) {
                paint.setColor(ThemePalette.tonal(ThemePalette.C_FF23445E)); canvas.drawRect(0, 0, size, size, paint);
                paint.setColor(ThemePalette.tonal(ThemePalette.C_FFF5C451)); canvas.drawCircle(size * .72f, size * .28f, size * .09f, paint);
                path.reset(); path.moveTo(0, size); path.lineTo(size * .38f, size * .3f);
                path.lineTo(size * .73f, size); path.close(); paint.setColor(ThemePalette.tonal(ThemePalette.C_FF81C4CB)); canvas.drawPath(path, paint);
                path.reset(); path.moveTo(size * .4f, size); path.lineTo(size * .72f, size * .49f);
                path.lineTo(size, size); path.close(); paint.setColor(ThemePalette.tonal(ThemePalette.C_FF50DCB6)); canvas.drawPath(path, paint);
            } else if ("wave".equals(value)) {
                paint.setColor(ThemePalette.tonal(ThemePalette.C_FF24566B)); canvas.drawRect(0, 0, size, size, paint);
                path.reset(); path.moveTo(0, size * .5f);
                path.cubicTo(size * .35f, size * .25f, size * .55f, size * .8f, size, size * .4f);
                path.lineTo(size, size); path.lineTo(0, size); path.close();
                paint.setColor(ThemePalette.tonal(ThemePalette.C_FF50DCB6)); canvas.drawPath(path, paint);
                path.reset(); path.moveTo(0, size * .72f);
                path.cubicTo(size * .4f, size * .5f, size * .6f, size, size, size * .64f);
                path.lineTo(size, size); path.lineTo(0, size); path.close();
                paint.setColor(ThemePalette.tonal(ThemePalette.C_FF459CAA)); canvas.drawPath(path, paint);
            } else {
                paint.setColor(0xFFFFFFFF);
                if(ThemePalette.current().dark)paint.setShader(nightBase);
                canvas.drawRect(0,0,size,size,paint);paint.setShader(null);
                Drawable bell = getContext().getDrawable(R.drawable.ic_bell_foreground);
                if (bell != null) {
                    bell.setBounds((int)(-size * .12f), (int)(-size * .12f), (int)(size * 1.12f), (int)(size * 1.12f));
                    bell.draw(canvas);
                }
            }
            canvas.restore();
        }
    }
}
