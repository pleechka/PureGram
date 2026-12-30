package org.puregram.tools;

import static org.puregram.core.PureStrings.get;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;

import org.puregram.core.Files;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.LaunchActivity;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class CrashReport {

    private static final int MOST = 5;
    private static final int MOST_FRAMES = 48;

    private CrashReport() {
    }

    private static File file(String name) {
        return new File(Files.directory("crash"), name);
    }

    public static File last() {
        final File result = file("PureGram-crash.txt");
        return result.length() == 0 ? null : result;
    }

    public static void start() {
        final Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                Files.write(file("java.txt"), describe(thread, error));
            } catch (Throwable ignore) {
            }
            if (before != null) {
                before.uncaughtException(thread, error);
            }
        });
        Utilities.globalQueue.postRunnable(() -> {
            final String crashes = Build.VERSION.SDK_INT >= 30 ? exits() : java();
            if (crashes.isEmpty()) {
                return;
            }
            final String head = "PureGram " + BuildVars.BUILD_VERSION_STRING + " (" + SharedConfig.buildVersion() / 10 + "), " + Build.MANUFACTURER + " " + Build.MODEL + " (" + Build.DEVICE + ", " + Build.BOARD + "), Android " + Build.VERSION.RELEASE + " (" + Build.VERSION.SDK_INT + ")\n";
            if (Files.write(file("PureGram-crash.txt"), head + crashes)) {
                AndroidUtilities.runOnUIThread(CrashReport::offer, 4000);
            }
        });
    }

    private static void offer() {
        final BaseFragment fragment = LaunchActivity.getLastFragment();
        if (fragment == null || fragment.getParentActivity() == null || last() == null) {
            return;
        }
        fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                .setTitle(get("android.crash.title"))
                .setMessage(get("android.crash.text"))
                .setPositiveButton(get("android.crash.send"), (dialog, which) -> Files.share(fragment, last(), "text/plain"))
                .setNegativeButton(get("android.crash.later"), null)
                .create());
    }

    private static String describe(Thread thread, Throwable error) {
        final StringBuilder text = new StringBuilder("thread: ").append(thread.getName()).append('\n');
        for (int depth = 0; error != null && depth < 4; depth++, error = error.getCause()) {
            text.append(depth == 0 ? "" : "caused by ").append(error.getClass().getName());
            if (error instanceof Error) {
                text.append(": ").append(error.getMessage());
            }
            text.append('\n');
            final StackTraceElement[] frames = error.getStackTrace();
            for (int i = 0; i < Math.min(frames.length, MOST_FRAMES); i++) {
                text.append("    at ").append(frames[i]).append('\n');
            }
        }
        return text.toString();
    }

    private static String java() {
        final byte[] data = Files.read(file("java.txt"));
        file("java.txt").delete();
        return data == null ? "" : new String(data, StandardCharsets.UTF_8);
    }

    private static String exits() {
        final StringBuilder text = new StringBuilder();
        final String java = java();
        try {
            final Context context = ApplicationLoader.applicationContext;
            final byte[] saved = Files.read(file("seen"));
            final long seen = saved == null ? 0 : Long.parseLong(new String(saved, StandardCharsets.UTF_8));
            long latest = seen;
            int count = 0;
            final List<ApplicationExitInfo> exits = ((ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE)).getHistoricalProcessExitReasons(context.getPackageName(), 0, 0);
            for (ApplicationExitInfo exit : exits) {
                final int reason = exit.getReason();
                if (exit.getTimestamp() <= seen || reason != ApplicationExitInfo.REASON_CRASH && reason != ApplicationExitInfo.REASON_CRASH_NATIVE && reason != ApplicationExitInfo.REASON_ANR) {
                    continue;
                }
                latest = Math.max(latest, exit.getTimestamp());
                if (++count > MOST) {
                    continue;
                }
                text.append('\n').append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(exit.getTimestamp()))).append(' ')
                        .append(reason == ApplicationExitInfo.REASON_ANR ? "not responding" : reason == ApplicationExitInfo.REASON_CRASH ? "exception" : "native crash")
                        .append(", ").append(exit.getProcessName()).append(exit.getDescription() == null ? "" : ", " + exit.getDescription()).append('\n');
                if (reason == ApplicationExitInfo.REASON_CRASH) {
                    text.append(count == 1 ? java : "");
                    continue;
                }
                try (InputStream input = exit.getTraceInputStream()) {
                    if (input == null) {
                        continue;
                    }
                    final ByteArrayOutputStream data = new ByteArrayOutputStream();
                    Files.copy(input, data);
                    text.append(reason == ApplicationExitInfo.REASON_ANR ? mainThread(new String(data.toByteArray(), StandardCharsets.UTF_8)) : Tombstone.describe(data.toByteArray(), MOST_FRAMES));
                } catch (Exception e) {
                    FileLog.e(e);
                    text.append("no trace: ").append(e.getClass().getSimpleName()).append('\n');
                }
            }
            if (latest > seen) {
                Files.write(file("seen"), String.valueOf(latest));
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return text.length() == 0 && !java.isEmpty() ? java : text.toString();
    }

    private static String mainThread(String trace) {
        final int from = trace.indexOf("\"main\"");
        if (from < 0) {
            return "";
        }
        final int to = trace.indexOf("\n\n", from);
        return trace.substring(from, Math.min(to < 0 ? trace.length() : to, from + 8000)) + "\n";
    }
}
