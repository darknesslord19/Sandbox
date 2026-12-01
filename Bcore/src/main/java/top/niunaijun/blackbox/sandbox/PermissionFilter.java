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
        return null;
    }
}
