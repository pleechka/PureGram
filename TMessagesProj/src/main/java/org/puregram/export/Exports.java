package org.puregram.export;

import org.puregram.core.Files;
import org.puregram.core.PureStrings;
import org.puregram.history.Kind;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Locale;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class Exports {

    private static final long DAY = 86400_000L;
    private static final HashSet<Runnable> observers = new HashSet<>();
    private static Job current;

    private Exports() {
    }

    static File root() {
        return Files.directory("export");
    }

    static Job current() {
        return current;
    }

    static boolean isBusy() {
        return current != null && current.isRunning();
    }

    static void observe(Runnable observer) {
        observers.add(observer);
    }

    static void unobserve(Runnable observer) {
        observers.remove(observer);
    }

    private static void changed() {
        for (Runnable observer : new ArrayList<>(observers)) {
            observer.run();
        }
        ExportService.update();
    }

    static void start(int account, long dialogId, String title) {
        final Journal journal = new Journal();
        journal.id = UUID.randomUUID().toString();
        journal.user = UserConfig.getInstance(account).getClientUserId();
        journal.dialogId = dialogId;
        journal.title = title;
        journal.output = (dialogId == 0 ? "DataExport_" : "ChatExport_") + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        journal.created = System.currentTimeMillis();
        for (Kind kind : ExportSettings.KINDS) {
            if (ExportSettings.of(kind).get()) {
                journal.kinds.add(kind.name());
            }
        }
        journal.limit = Utilities.parseInt(ExportSettings.sizeLimit.get());
        final String format = ExportSettings.format.get();
        journal.html = !"json".equals(format);
        journal.json = !"html".equals(format);
        final File directory = new File(root(), journal.id);
        directory.mkdirs();
        journal.save(directory);
        open(account, journal);
    }

    static void open(int account, Journal journal) {
        current = new Job(account, journal, new File(root(), journal.id), Exports::changed);
        resume();
    }

    static void resume() {
        if (current == null || current.journal.stage == Journal.FINISHED) {
            return;
        }
        current.start();
        ExportService.start();
    }

    static void pause() {
        if (current != null) {
            current.pause();
        }
    }

    static void discard(String id) {
        if (current != null && current.journal.id.equals(id)) {
            current.cancel();
            current = null;
        } else {
            final File directory = new File(root(), id);
            new Thread(() -> Job.delete(directory), "puregram-export-delete").start();
        }
        changed();
    }

    static ArrayList<Journal> stored(int account) {
        final long user = UserConfig.getInstance(account).getClientUserId();
        final ArrayList<Journal> result = new ArrayList<>();
        final File[] files = root().listFiles();
        if (files != null) {
            for (File file : files) {
                final Journal journal = Journal.load(file);
                if (journal != null && journal.user == user) {
                    result.add(journal);
                }
            }
        }
        Collections.sort(result, (a, b) -> Long.compare(b.created, a.created));
        return result;
    }

    public static void clean() {
        new Thread(() -> {
            final File[] files = root().listFiles();
            if (files == null) {
                return;
            }
            for (File file : files) {
                final Job job = current;
                if (job != null && job.directory.equals(file)) {
                    continue;
                }
                final Journal journal = Journal.load(file);
                final long age = System.currentTimeMillis() - new File(file, "job.json").lastModified();
                if (journal == null || age > (journal.stage == Journal.FINISHED ? DAY : 7 * DAY)) {
                    Job.delete(file);
                }
            }
        }, "puregram-export-clean").start();
    }

    static void zip(File folder, OutputStream target, Utilities.Callback<Integer> progress, Utilities.Callback<Boolean> done) {
        new Thread(() -> {
            boolean result = false;
            try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(target, 1 << 16))) {
                final long total = Math.max(1, size(folder));
                final long[] position = {0, -1};
                add(zip, folder, folder.getName(), size -> {
                    position[0] += size;
                    final long percent = Math.min(100, position[0] * 100 / total);
                    if (percent != position[1]) {
                        position[1] = percent;
                        AndroidUtilities.runOnUIThread(() -> progress.run((int) percent));
                    }
                });
                result = true;
            } catch (Exception e) {
                FileLog.e(e);
            }
            final boolean finished = result;
            AndroidUtilities.runOnUIThread(() -> done.run(finished));
        }, "puregram-export-zip").start();
    }

    private static long size(File file) {
        final File[] files = file.listFiles();
        if (files == null) {
            return file.length();
        }
        long result = 0;
        for (File child : files) {
            result += size(child);
        }
        return result;
    }

    private static void add(ZipOutputStream zip, File file, String name, Utilities.Callback<Integer> written) throws java.io.IOException {
        final File[] files = file.listFiles();
        if (files != null) {
            for (File child : files) {
                add(zip, child, name + "/" + child.getName(), written);
            }
            return;
        }
        final String lower = name.toLowerCase(Locale.US);
        zip.setLevel(lower.endsWith(".html") || lower.endsWith(".json") || lower.endsWith(".css") ? 6 : 1);
        zip.putNextEntry(new ZipEntry(name));
        try (InputStream input = new FileInputStream(file)) {
            final byte[] buffer = new byte[1 << 16];
            int count;
            while ((count = input.read(buffer)) > 0) {
                zip.write(buffer, 0, count);
                written.run(count);
            }
        }
        zip.closeEntry();
    }

    static String error(String code) {
        switch (String.valueOf(code)) {
            case "noSpace":
                return PureStrings.get("chatExport.progress.errorNoSpace");
            case "chatNotFound":
                return PureStrings.get("chatExport.progress.errorChatNotFound");
            case "network":
                return PureStrings.get("chatExport.progress.errorNetwork");
            default:
                return PureStrings.get("chatExport.progress.errorWrite");
        }
    }
}
