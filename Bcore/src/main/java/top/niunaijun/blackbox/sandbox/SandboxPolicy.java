package top.niunaijun.blackbox.sandbox;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.EnumSet;
import java.util.Properties;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.utils.Slog;

/** Per virtual app (package + user) rules, stored in the host app's private files. */
public final class SandboxPolicy {
    private static final String TAG = "SandboxPolicy";

    public static final int TIME_REAL = 0;
    /** The wall clock always returns the chosen instant. */
    public static final int TIME_FROZEN = 1;
    /** The wall clock starts at the chosen instant and keeps running. */
    public static final int TIME_SHIFTED = 2;

    public enum Group {
        /** Enforced natively on sockets, not through a permission check. */
        NETWORK,
        LOCATION("android.permission.ACCESS_FINE_LOCATION",
                "android.permission.ACCESS_COARSE_LOCATION",
                "android.permission.ACCESS_BACKGROUND_LOCATION"),
        CAMERA("android.permission.CAMERA"),
        MICROPHONE("android.permission.RECORD_AUDIO"),
        CONTACTS("android.permission.READ_CONTACTS",
                "android.permission.WRITE_CONTACTS",
                "android.permission.GET_ACCOUNTS"),
        CALENDAR("android.permission.READ_CALENDAR",
                "android.permission.WRITE_CALENDAR"),
        SMS("android.permission.READ_SMS", "android.permission.SEND_SMS",
                "android.permission.RECEIVE_SMS"),
        CALL_LOG("android.permission.READ_CALL_LOG", "android.permission.WRITE_CALL_LOG"),
        PHONE("android.permission.READ_PHONE_STATE", "android.permission.READ_PHONE_NUMBERS"),
        MEDIA("android.permission.READ_EXTERNAL_STORAGE",
                "android.permission.WRITE_EXTERNAL_STORAGE",
                "android.permission.MANAGE_EXTERNAL_STORAGE",
                "android.permission.READ_MEDIA_AUDIO",
                "android.permission.READ_MEDIA_VIDEO",
                "android.permission.READ_MEDIA_IMAGES",
                "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
                "android.permission.ACCESS_MEDIA_LOCATION");

        private final String[] permissions;

        Group(String... permissions) {
            this.permissions = permissions;
        }

        public boolean covers(String permission) {
            for (String candidate : permissions) {
                if (candidate.equals(permission)) return true;
            }
            return false;
        }
    }

    /** Rules of the virtual app running in this process. Empty until bound. */
    private static volatile SandboxPolicy sCurrent = new SandboxPolicy();

    public int timeMode = TIME_REAL;
    /** Chosen date as epoch milliseconds. */
    public long timeValue;
    /** Real epoch milliseconds when the date was chosen (used by TIME_SHIFTED). */
    public long timeAnchor;
    /** True once the user has seen and confirmed this app's permissions. */
    public boolean reviewed;
    public final EnumSet<Group> blocked = EnumSet.noneOf(Group.class);

    public static SandboxPolicy current() {
        return sCurrent;
    }

    public static void bind(String packageName, int userId) {
        sCurrent = load(packageName, userId);
    }

    private static File file(String packageName, int userId) {
        File dir = new File(BlackBoxCore.getContext().getFilesDir(), "sandbox_policy");
        return new File(dir, userId + "_" + packageName + ".properties");
    }

    public static SandboxPolicy load(String packageName, int userId) {
        SandboxPolicy policy = new SandboxPolicy();
        File file = file(packageName, userId);
        if (!file.isFile()) return policy;
        try (InputStream in = new FileInputStream(file)) {
            Properties p = new Properties();
            p.load(in);
            policy.timeMode = Integer.parseInt(p.getProperty("time.mode", "0"));
            policy.timeValue = Long.parseLong(p.getProperty("time.value", "0"));
            policy.timeAnchor = Long.parseLong(p.getProperty("time.anchor", "0"));
            policy.reviewed = Boolean.parseBoolean(p.getProperty("reviewed", "false"));
            for (String name : p.getProperty("blocked", "").split(",")) {
                for (Group g : Group.values()) {
                    if (g.name().equals(name)) policy.blocked.add(g);
                }
            }
        } catch (IOException | NumberFormatException e) {
            Slog.e(TAG, "Cannot read policy for " + packageName, e);
            // Fail closed: an unreadable rule file must not silently grant access.
            policy.blocked.addAll(EnumSet.allOf(Group.class));
        }
        return policy;
    }

    public boolean save(String packageName, int userId) {
        File file = file(packageName, userId);
        File dir = file.getParentFile();
        if (dir == null || (!dir.isDirectory() && !dir.mkdirs())) return false;
        Properties p = new Properties();
        p.setProperty("time.mode", String.valueOf(timeMode));
        p.setProperty("time.value", String.valueOf(timeValue));
        p.setProperty("time.anchor", String.valueOf(timeAnchor));
        p.setProperty("reviewed", String.valueOf(reviewed));
        StringBuilder names = new StringBuilder();
        for (Group g : blocked) names.append(g.name()).append(',');
        p.setProperty("blocked", names.toString());
        try (OutputStream out = new FileOutputStream(file)) {
            p.store(out, null);
            return true;
        } catch (IOException e) {
            Slog.e(TAG, "Cannot save policy for " + packageName, e);
            return false;
        }
    }

    public boolean isBlocked(Group group) {
        return blocked.contains(group);
    }

    public boolean isPermissionBlocked(String permission) {
        for (Group g : blocked) {
            if (g.covers(permission)) return true;
        }
        return false;
    }

    public boolean isAuthorityBlocked(String authority) {
        switch (authority) {
            case "contacts":
            case "com.android.contacts":
            case "icc":
                return isBlocked(Group.CONTACTS);
            case "media":
                return isBlocked(Group.MEDIA);
            case "com.android.calendar":
                return isBlocked(Group.CALENDAR);
            case "sms":
            case "mms":
            case "mms-sms":
                return isBlocked(Group.SMS);
            case "call_log":
            case "call_log_shadow":
                return isBlocked(Group.CALL_LOG);
            default:
                return false;
        }
    }
}
