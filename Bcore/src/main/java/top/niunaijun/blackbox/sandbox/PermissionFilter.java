package top.niunaijun.blackbox.sandbox;

import android.content.pm.PackageManager;

import java.lang.reflect.Method;

/** Single choke point for the binder proxies. */
public final class PermissionFilter {
    private PermissionFilter() {
    }

    /** Returns PERMISSION_DENIED for a blocked permission check, otherwise null. */
    public static Integer check(Method method, Object[] args) {
        if (args == null || method.getReturnType() != int.class) return null;
        String name = method.getName();
        if (!name.startsWith("check") || !name.contains("Permission")) return null;
        SandboxPolicy policy = SandboxPolicy.current();
        for (Object arg : args) {
            if (arg instanceof String && policy.isPermissionBlocked((String) arg)) {
                return PackageManager.PERMISSION_DENIED;
            }
        }
        useLegacyStorageForMedia(args);
        return null;
    }

    /**
     * The host targets an old API level, so what Android really grants it for media is the legacy
     * storage permission. Android 13+ apps ask about READ_MEDIA_* instead, and newer releases do
     * so through calls (checkPermissionForDevice) that the per-method hooks do not cover. Asking
     * the system about the legacy permission gives them the host's real answer.
     */
    private static void useLegacyStorageForMedia(Object[] args) {
        for (int i = 0; i < args.length; i++) {
            if ("android.permission.READ_MEDIA_AUDIO".equals(args[i])
                    || "android.permission.READ_MEDIA_VIDEO".equals(args[i])
                    || "android.permission.READ_MEDIA_IMAGES".equals(args[i])) {
                args[i] = "android.permission.READ_EXTERNAL_STORAGE";
            }
        }
    }
}
