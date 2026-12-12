package cn.xiaoduola.gameboost;

import cn.duola.kernel.mobilev2.Mobilev2;
import java.security.SecureRandom;
import java.util.Base64;
import org.json.JSONObject;

/** Keeps the account device identifier stable across transport upgrades. */
final class DeviceIdentity {
    private static final String PUBLIC_KEY = "public_key";
    private static final String PREVIOUS_KEY = "private_key";

    static boolean requiresCleanup(JSONObject store) {
        return store.has(PREVIOUS_KEY) || store.has("credential") || store.has("platform_url");
    }

    static String prepare(JSONObject store) throws Exception {
        String identity;
        if (store.has(PUBLIC_KEY)) {
            identity = store.getString(PUBLIC_KEY);
        } else if (store.has(PREVIOUS_KEY)) {
            String previous = store.getString(PREVIOUS_KEY);
            try {
                if (!valid(previous)) throw new IllegalArgumentException("无效的原设备密钥");
                identity = Mobilev2.migrateDeviceIdentity(previous);
            } catch (Exception | LinkageError error) {
                throw new IllegalStateException("无法保留原设备身份，请在设置中重新登记或重建设备身份", error);
            }
        } else {
            if (store.has("account_device_id")) throw new IllegalStateException("原设备身份缺失，请在设置中重建设备身份");
            identity = generate();
        }
        if (!valid(identity)) throw new IllegalStateException("本机设备身份无效，请在设置中重建设备身份");
        store.put(PUBLIC_KEY, identity);
        discardOldCredentials(store);
        return identity;
    }

    static void replace(JSONObject store) throws Exception {
        store.put(PUBLIC_KEY, generate());
        discardOldCredentials(store);
    }

    private static void discardOldCredentials(JSONObject store) {
        store.remove(PREVIOUS_KEY);
        store.remove("credential");
        store.remove("platform_url");
    }

    private static String generate() {
        byte[] id = new byte[32];
        new SecureRandom().nextBytes(id);
        return Base64.getEncoder().encodeToString(id);
    }

    private static boolean valid(String value) {
        if (!value.matches("[A-Za-z0-9+/]{43}=")) return false;
        byte[] decoded = Base64.getDecoder().decode(value);
        if (decoded.length != 32 || !Base64.getEncoder().encodeToString(decoded).equals(value)) return false;
        for (byte b : decoded) if (b != 0) return true;
        return false;
    }
}
