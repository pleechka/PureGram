package org.puregram.camera;

import static org.puregram.core.PureStrings.get;

import org.telegram.messenger.UserConfig;

import java.util.HashMap;
import java.util.Map;

public final class Masks {

    private static final Map<String, Mask> builtIn = new HashMap<>();

    private Masks() {
    }

    public static boolean isAnonymous(int account) {
        return CameraSettings.anonymous.get(account);
    }

    public static boolean available(int account, boolean call) {
        return isAnonymous(account) || (call ? CameraSettings.masksInCalls : CameraSettings.masks).get();
    }

    public static String selection(int account) {
        return isAnonymous(account) ? CameraSettings.anonymousMask.get() : CameraSettings.selection.get();
    }

    public static void select(int account, String selection) {
        if (isAnonymous(account)) {
            CameraSettings.anonymous.set(account, false);
        }
        CameraSettings.selection.set(selection);
    }

    public static synchronized Mask find(String selection) {
        if (selection.startsWith("user:")) {
            return MaskStore.find(selection.substring(5));
        }
        if (!selection.startsWith("builtin:")) {
            return null;
        }
        final String id = selection.substring(8);
        Mask mask = builtIn.get(id);
        if (mask == null && (mask = Mask.builtIn(id)) != null) {
            builtIn.put(id, mask);
        }
        return mask;
    }

    public static Mask current(int account, boolean call) {
        if (!available(account, call)) {
            return null;
        }
        final Mask mask = find(selection(account));
        return mask == null && isAnonymous(account) ? find("builtin:pixelate") : mask;
    }

    public static String title(String selection) {
        if (selection.isEmpty()) {
            return get("cameraMasks.masks.none");
        }
        final Mask mask = find(selection);
        return mask == null ? get("cameraMasks.masks.deletedMask") : selection.startsWith("builtin:") ? get("cameraMasks.builtIn." + mask.id) : mask.title();
    }

    static int account() {
        return UserConfig.selectedAccount;
    }
}
