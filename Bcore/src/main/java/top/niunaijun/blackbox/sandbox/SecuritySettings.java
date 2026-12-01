package top.niunaijun.blackbox.sandbox;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Properties;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.utils.Slog;

/** App-wide security switches. A file, because guest processes read it too. */
public final class SecuritySettings {
    private static final String TAG = "SecuritySettings";

    public enum Option {
        RISK_REPORT(true),
        VIRUSTOTAL(true),
        SAFE_DEFAULTS(true),
        BLOCK_NETWORK_NEW(false),
        BLOCK_GUEST_INSTALL(true),
        ALL_FILES_ACCESS(false);

        private final boolean defaultValue;

        Option(boolean defaultValue) {
            this.defaultValue = defaultValue;
        }
    }

    private SecuritySettings() {
    }

    private static File file() {
        return new File(BlackBoxCore.getContext().getFilesDir(), "sandbox_security.properties");
    }

    private static Properties read() {
        Properties p = new Properties();
        File file = file();
        if (file.isFile()) {
            try (InputStream in = new FileInputStream(file)) {
                p.load(in);
            } catch (IOException | IllegalArgumentException e) {
                Slog.e(TAG, "Cannot read settings, using defaults", e);
                p.clear();
            }
        }
        return p;
    }

    public static boolean get(Option option) {
        return Boolean.parseBoolean(
                read().getProperty(option.name(), String.valueOf(option.defaultValue)));
    }

    public static synchronized boolean set(Option option, boolean value) {
        Properties p = read();
        p.setProperty(option.name(), String.valueOf(value));
        File target = file();
        File temp = new File(target.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(temp)) {
            p.store(out, null);
        } catch (IOException e) {
            Slog.e(TAG, "Cannot save settings", e);
            return false;
        }
        return temp.renameTo(target);
    }
}
