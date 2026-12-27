package cn.xiaoduola.gameboost;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;

/** Optional onboarding. Only Android's settings screen can grant this permission. */
final class OverlayPermissionGuide {
    static final int OVERLAY_REQUEST=103;
    private final Activity activity;
    private final Runnable completed;
    private final boolean force;
    private AlertDialog dialog;
    private boolean done;

    OverlayPermissionGuide(Activity activity,boolean force,Runnable completed) {
        this.activity=activity; this.force=force; this.completed=completed;
    }

    void start() {
        if (StartupSettings.floatingOverlay(activity) && !Settings.canDrawOverlays(activity)
                && (force || !asked("overlay_permission_asked"))) {
            ask(R.string.overlay_permission_title,R.string.overlay_permission_message,"overlay_permission_asked",
                    () -> open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:"+activity.getPackageName())),OVERLAY_REQUEST),this::finish);
        } else finish();
    }

    private boolean asked(String key) { return StartupSettings.preferences(activity).getBoolean(key,false); }
    private void ask(int title,int text,String key,Runnable enable,Runnable skip) {
        if (done || activity.isFinishing() || activity.isDestroyed()) return;
        dialog=new PaletteDialogBuilder(activity).setTitle(title).setMessage(text)
                .setPositiveButton(R.string.permission_enable,(d,w) -> {
                    StartupSettings.preferences(activity).edit().putBoolean(key,true).apply(); enable.run();
                })
                .setNegativeButton(R.string.permission_skip,(d,w) -> {
                    StartupSettings.preferences(activity).edit().putBoolean(key,true).apply(); skip.run();
                }).create();
        dialog.setOnCancelListener(d -> {
            StartupSettings.preferences(activity).edit().putBoolean(key,true).apply(); skip.run();
        });
        dialog.show();
    }

    private void open(Intent intent,int code) {
        try { activity.startActivityForResult(intent,code); }
        catch (RuntimeException error) {
            Toast.makeText(activity,R.string.permission_unavailable,Toast.LENGTH_LONG).show();
            finish();
        }
    }

    boolean result(int code) {
        if (code!=OVERLAY_REQUEST) return false;
        if (!done) { finish(); }
        return true;
    }

    private void finish() {
        if (done) return;
        done=true;
        TunnelService.refreshOverlay();
        if (!activity.isFinishing() && !activity.isDestroyed()) completed.run();
    }

    void close() {
        done=true;
        if (dialog!=null) { dialog.setOnCancelListener(null); dialog.dismiss(); }
    }

}
