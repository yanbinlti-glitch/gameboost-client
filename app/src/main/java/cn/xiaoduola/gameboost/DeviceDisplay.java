package cn.xiaoduola.gameboost;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import java.util.Locale;
import org.json.JSONObject;

/** Display information for the device center. The existing device key remains its identity. */
final class DeviceDisplay {
    static final int NAME_LIMIT = 60;

    private DeviceDisplay() {}

    static String model() {
        String systemModel = Build.MODEL == null ? "" : Build.MODEL
                .replaceAll("[\\p{Cc}\\p{Cf}\\p{Cs}]", "").trim();
        if (systemModel.isEmpty() || Build.UNKNOWN.equalsIgnoreCase(systemModel)) return "Android 设备";
        String normalized = systemModel.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
        if ("mi9".equals(normalized) || "xiaomi9".equals(normalized)) return "小米 9";
        int count = systemModel.codePointCount(0, systemModel.length());
        return count <= NAME_LIMIT ? systemModel : systemModel.substring(0, systemModel.offsetByCodePoints(0, NAME_LIMIT));
    }

    static String type(Context context) {
        int width = context.getApplicationContext().getResources().getConfiguration().smallestScreenWidthDp;
        boolean telephony = context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY);
        if (telephony && width > 0 && width < 600) return "android_phone";
        if (!telephony && width >= 600) return "android_tablet";
        return "android";
    }

    static String typeLabel(JSONObject device) {
        switch (device.optString("device_type", "")) {
            case "android_phone": return "Android 手机";
            case "android_tablet": return "Android 平板";
            case "android": return "Android";
            case "ios": return "iPhone（iOS）";
            case "ipados": return "iPad（iPadOS）";
            default: return "未识别";
        }
    }
}
