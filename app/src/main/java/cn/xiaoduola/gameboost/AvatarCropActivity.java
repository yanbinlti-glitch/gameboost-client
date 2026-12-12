package cn.xiaoduola.gameboost;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Account-owned local crop. Only confirmation returns a new avatar draft. */
public final class AvatarCropActivity extends ClientActivity {
    static final String OWNER = "avatar_owner", AVATAR = "cropped_avatar";
    static final int SELECT_AGAIN = RESULT_FIRST_USER;
    private String owner;
    private Bitmap image;
    private AvatarCropView crop;
    private Bundle restored;
    private FrameLayout stage;
    private TextView confirm, hint;
    private boolean failed;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        owner = getIntent().getStringExtra(OWNER);
        if (!ownsAccount()) { finish(); return; }
        restored = state == null ? null : state.getBundle("crop_position");
        root = column(); root.setBackground(GlassStyle.background(this)); root.setFitsSystemWindows(true);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        LinearLayout header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18), dp(8), dp(18), dp(8)); header.setMinimumHeight(dp(72));
        header.addView(SoftUi.backButton(this, this::finish), new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView title = label("移动和缩放", 18, ThemePalette.current().text, true); title.setTag("page_title");
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1); titleParams.setMarginStart(dp(10));
        header.addView(title, titleParams); root.addView(header);
        stage = new FrameLayout(this); stage.setBackgroundColor(android.graphics.Color.BLACK);
        TextView loading = label("正在读取照片…", 14, android.graphics.Color.WHITE, false); loading.setGravity(Gravity.CENTER);
        stage.addView(loading, new FrameLayout.LayoutParams(-1, -1)); root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout footer = new LinearLayout(this); footer.setGravity(Gravity.CENTER_VERTICAL); footer.setPadding(dp(18), dp(16), dp(18), dp(20));
        hint = label("拖动调整位置，双指缩放", 12, ThemePalette.current().muted, false);
        footer.addView(hint, new LinearLayout.LayoutParams(0, -2, 1));
        confirm = label("完成", 15, ThemePalette.current().onAccent, true); confirm.setTag("avatar_crop_confirm");
        confirm.setGravity(Gravity.CENTER); confirm.setPadding(dp(20), dp(12), dp(20), dp(12)); confirm.setMinHeight(dp(48));
        confirm.setBackground(GlassStyle.primary(this)); confirm.setEnabled(false); confirm.setAlpha(.45f);
        confirm.setOnClickListener(v -> { if (failed) reselect(); else complete(); });
        LinearLayout.LayoutParams button = new LinearLayout.LayoutParams(-2, -2); button.setMarginStart(dp(12)); footer.addView(confirm, button);
        root.addView(footer); setContentView(root);
        worker.execute(() -> {
            Bitmap decoded = null;
            try {
                decoded = AvatarImage.read(getContentResolver(), getIntent().getData());
                Bitmap ready = decoded;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || !ownsAccount()) { ready.recycle(); return; }
                    image = ready; crop = new AvatarCropView(this, image, restored); stage.removeAllViews();
                    stage.addView(crop, new FrameLayout.LayoutParams(-1, -1)); confirm.setEnabled(true); confirm.setAlpha(1);
                });
            } catch (Exception e) {
                if (decoded != null && !decoded.isRecycled()) decoded.recycle();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || !ownsAccount()) return;
                    failed = true; stage.removeAllViews();
                    TextView error = label(e instanceof java.io.InterruptedIOException ? "读取已取消，请重新选择照片" : e instanceof IllegalArgumentException && e.getMessage() != null ? e.getMessage() : "无法读取照片，请返回相册重新选择", 15, android.graphics.Color.WHITE, false);
                    error.setGravity(Gravity.CENTER); error.setPadding(dp(24), dp(24), dp(24), dp(24)); stage.addView(error, new FrameLayout.LayoutParams(-1, -1));
                    hint.setText(""); confirm.setText("重新选择"); confirm.setEnabled(true); confirm.setAlpha(1);
                });
            }
        });
    }

    private boolean ownsAccount() { return owner != null && !owner.isEmpty() && AccountClient.logged(this) && owner.equals(AccountClient.email(this)); }
    @Override protected void onResume() { super.onResume(); if (!ownsAccount()) finish(); }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state); state.putBundle("crop_position", crop == null ? restored : crop.position());
    }
    private void reselect() { if (ownsAccount()) setResult(SELECT_AGAIN, new Intent().putExtra(OWNER, owner)); finish(); }
    private void complete() {
        if (crop == null || !ownsAccount()) { finish(); return; }
        Bitmap output = null;
        try {
            output = crop.cropped(); String avatar = AvatarImage.encode(output);
            setResult(RESULT_OK, new Intent().putExtra(OWNER, owner).putExtra(AVATAR, avatar)); finish();
        } catch (Exception e) {
            new PaletteDialogBuilder(this).setTitle("暂时无法使用这张照片").setMessage("请返回相册重新选择。").setPositiveButton("知道了", null).show();
        } finally { if (output != null) output.recycle(); }
    }
    @Override protected void onDestroy() { if (image != null && !image.isRecycled()) image.recycle(); super.onDestroy(); }
}
