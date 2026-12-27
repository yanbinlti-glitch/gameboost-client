package cn.xiaoduola.gameboost;

import android.content.Context;
import android.content.SharedPreferences;

final class StartupSettings {
    private static final String DUAL_NETWORK = "dual_network";
    static final String FLOATING_OVERLAY = "floating_overlay_enabled";

    static boolean dualNetwork(Context context) {
        return preferences(context).getBoolean(DUAL_NETWORK, true);
    }

    static void setDualNetwork(Context context, boolean enabled) {
        preferences(context).edit().putBoolean(DUAL_NETWORK, enabled).apply();
    }

    static boolean autoLaunchGame(Context context) {
        return preferences(context).getBoolean("auto_launch_game",true);
    }

    static void setAutoLaunchGame(Context context,boolean enabled) {
        preferences(context).edit().putBoolean("auto_launch_game",enabled).apply();
    }

    static boolean googleBilling(Context context) {
        return preferences(context).getBoolean("google_billing_enabled",true);
    }

    static void setGoogleBilling(Context context,boolean enabled) {
        preferences(context).edit().putBoolean("google_billing_enabled",enabled).apply();
    }

    static boolean floatingOverlay(Context context) {
        return preferences(context).getBoolean(FLOATING_OVERLAY,true);
    }

    static void setFloatingOverlay(Context context,boolean enabled) {
        preferences(context).edit().putBoolean(FLOATING_OVERLAY,enabled).apply();
    }

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("startup", Context.MODE_PRIVATE);
    }
}
