package org.puregram.proxy;

import androidx.annotation.Keep;

import org.telegram.messenger.FileLog;

import java.nio.charset.StandardCharsets;

import dalvik.system.BaseDexClassLoader;

@Keep
final class XrayCore {

    static final int OK = 0;
    static final int CONFIG_INVALID = 3;
    static final int START_FAILED = 4;

    private static final String NAME = "pgxray";
    private static Boolean bundled;
    private static boolean loaded;

    private XrayCore() {
    }

    static synchronized boolean isBundled() {
        if (bundled == null) {
            final ClassLoader loader = XrayCore.class.getClassLoader();
            bundled = loader instanceof BaseDexClassLoader && ((BaseDexClassLoader) loader).findLibrary(NAME) != null;
        }
        return bundled;
    }

    static boolean load() {
        if (!loaded) {
            try {
                System.loadLibrary(NAME);
                loaded = true;
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
        return loaded;
    }

    static int launch(String config) {
        final byte[] data = config.getBytes(StandardCharsets.UTF_8);
        return test(data) == OK ? start(data) : CONFIG_INVALID;
    }

    static native byte[] version();

    static native byte[] lastError();

    static native int test(byte[] config);

    static native int start(byte[] config);

    static native int stop();

    static native boolean isRunning();

    static native long uplink();

    static native long downlink();
}
