package org.puregram.camera;

import static org.puregram.core.PureStrings.get;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;

import org.puregram.core.Files;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.nio.charset.StandardCharsets;

/** Remembers the mask being drawn: if the app crashed with it, the next start takes it off. */
public final class MaskGuard {

    private static final String SAFE = "builtin:pixelate";
    private static String active = "";

    private MaskGuard() {
    }

    private static File file() {
        return new File(Files.directory("camera"), "active-mask");
    }

    static synchronized void enter(Mask mask) {
        final String id = mask == null ? "" : mask.id;
        if (id.equals(active)) {
            return;
        }
        active = id;
        if (id.isEmpty()) {
            file().delete();
        } else {
            Files.write(file(), id);
        }
    }

    public static void start() {
        Utilities.globalQueue.postRunnable(() -> {
            final byte[] data;
            synchronized (MaskGuard.class) {
                if (!active.isEmpty()) {
                    return;
                }
                data = Files.read(file());
                file().delete();
            }
            if (data != null && crashed()) {
                final String id = new String(data, StandardCharsets.UTF_8);
                AndroidUtilities.runOnUIThread(() -> takeOff(id));
            }
        });
    }

    private static boolean crashed() {
        if (Build.VERSION.SDK_INT < 30) {
            return true;
        }
        try {
            final Context context = ApplicationLoader.applicationContext;
            final ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            for (ApplicationExitInfo info : manager.getHistoricalProcessExitReasons(context.getPackageName(), 0, 10)) {
                if (context.getPackageName().equals(info.getProcessName())) {
                    final int reason = info.getReason();
                    return reason == ApplicationExitInfo.REASON_CRASH || reason == ApplicationExitInfo.REASON_CRASH_NATIVE || reason == ApplicationExitInfo.REASON_ANR;
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return true;
    }

    private static void takeOff(String id) {
        boolean changed = false;
        final String selected = CameraSettings.selection.get();
        if (selected.equals("builtin:" + id) || selected.equals("user:" + id)) {
            CameraSettings.selection.set("");
            changed = true;
        }
        final String anonymous = CameraSettings.anonymousMask.get();
        if (!anonymous.equals(SAFE) && (anonymous.equals("builtin:" + id) || anonymous.equals("user:" + id))) {
            CameraSettings.anonymousMask.set(SAFE);
            changed = true;
        }
        if (changed) {
            final String title = Masks.title(selected.endsWith(":" + id) ? selected : anonymous);
            AndroidUtilities.runOnUIThread(() -> {
                final BaseFragment fragment = LaunchActivity.getLastFragment();
                if (fragment != null && fragment.getParentActivity() != null) {
                    BulletinFactory.of(fragment).createSimpleBulletin(R.raw.error, get("android.cameraMasks.takenOff").replace("{name}", title)).show();
                }
            }, 2500);
        }
    }
}
