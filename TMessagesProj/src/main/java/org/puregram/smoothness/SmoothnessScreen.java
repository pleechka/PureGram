package org.puregram.smoothness;

import static org.puregram.core.PureStrings.get;

import android.os.Bundle;

import org.puregram.core.Files;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.DialogsActivity;

import java.io.File;
import java.util.Locale;
import java.util.Map;

public class SmoothnessScreen extends PureScreen {

    private static final String MIME = "application/json";

    private final Runnable reload = this::load;
    private Recording.Summary summary;

    @Override
    public CharSequence getTitle() {
        return get("smoothness.menu.title");
    }

    @Override
    public void onResume() {
        super.onResume();
        Recorder.listen(reload);
        Recorder.write(reload);
    }

    @Override
    public void onPause() {
        super.onPause();
        Recorder.unlisten(reload);
    }

    private void load() {
        Utilities.globalQueue.postRunnable(() -> {
            final Recording.Summary result = Recording.summary();
            AndroidUtilities.runOnUIThread(() -> {
                summary = result;
                update();
            });
        });
    }

    @Override
    public void build(Rows rows) {
        final boolean on = Recorder.enabled.get();
        rows.toggle(on, get("smoothness.control.enable"), null, Recorder::setEnabled);
        if (on) {
            rows.toggle(Recorder.counter.get(), get("smoothness.control.counter"), null, Recorder::setCounter);
        }
        rows.footer(get(on ? "smoothness.control.footerOn" : "smoothness.control.footerOff"));
        if (summary == null) {
            return;
        }
        final Recording.Stats total = summary.total;
        if (total.time < 1000) {
            if (on || summary.recordings > 0) {
                rows.footer(get("smoothness.summary.empty"));
            }
            return;
        }
        rows.header(get("smoothness.summary.header"));
        value(rows, get("smoothness.summary.ratio"), milliseconds(total.ratio(), 1));
        value(rows, get("smoothness.summary.visible"), String.valueOf(total.visible));
        value(rows, get("smoothness.summary.lost"), percent(total.frames == 0 ? 0 : total.lost / (double) total.frames, 1));
        value(rows, get("smoothness.summary.worst"), milliseconds(total.worst, 0));
        final Double full = total.rates.get(String.valueOf(summary.rate));
        if (full != null) {
            value(rows, get("smoothness.summary.fullRate").replace("{rate}", String.valueOf(summary.rate)), percent(full / total.time, 0));
        }
        if (total.touches > 0) {
            value(rows, get("smoothness.summary.touch"), milliseconds(total.touchDelay / total.touches, 0));
        }
        if (summary.launch > 0) {
            value(rows, get("smoothness.summary.launch"), get("smoothness.unit.seconds").replace("{value}", number(summary.launch / 1000, 1)));
        }
        value(rows, get("smoothness.summary.waiting"), percent(summary.waiting, 0));
        value(rows, get("smoothness.summary.time"), duration(total.time / 1000));
        rows.footer(get("smoothness.summary.footer"));

        if (!summary.screens.isEmpty()) {
            rows.header(get("smoothness.screens.header"));
            for (int i = 0; i < Math.min(12, summary.screens.size()); i++) {
                final Recording.Stats screen = summary.screens.get(i);
                value(rows, get("smoothness.screen." + screen.screen), milliseconds(screen.ratio(), 1) + " · " + screen.visible);
            }
            rows.footer(get("smoothness.screens.footer"));
        }
        if (!summary.longest.isEmpty()) {
            rows.header(get("smoothness.longest.header"));
            for (Recording.Hitch hitch : summary.longest) {
                value(rows, get("smoothness.screen." + hitch.screen) + " · " + get("smoothness.motion." + hitch.motion), milliseconds(hitch.length, 0));
            }
        }
        if (!summary.packages.isEmpty()) {
            rows.header(get("smoothness.libraries.header"));
            for (int i = 0; i < Math.min(8, summary.packages.size()); i++) {
                final Map.Entry<String, Double> entry = summary.packages.get(i);
                final String name = entry.getKey();
                value(rows, "core".equals(name) || "interface".equals(name) ? get("smoothness.libraries." + name) : name, percent(entry.getValue(), 0));
            }
            rows.footer(get("smoothness.libraries.footer"));
        }
        rows.gap();
        rows.action(get("smoothness.report.share"), null, this::share).icon(R.drawable.msg_shareout);
        rows.action(get("smoothness.report.clear"), null, () -> confirm(get("smoothness.report.clear"), get("smoothness.report.clearText"), LocaleController.getString(R.string.Delete), true, () -> Recorder.removeAll(reload))).red().icon(R.drawable.msg_delete);
        rows.footer(get("smoothness.report.footer"));
    }

    private static void value(Rows rows, String title, String value) {
        rows.action(title, null, null).value(value);
    }

    private void share() {
        if (getParentActivity() == null) {
            return;
        }
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
            .setItems(new CharSequence[]{get("smoothness.report.toChat"), get("smoothness.report.toOtherApp")}, (dialog, which) -> report(file -> {
                if (which == 0) {
                    toChat(file);
                } else {
                    Files.share(this, file, MIME);
                }
            }))
            .create());
    }

    private void report(Utilities.Callback<File> done) {
        Recorder.write(() -> Utilities.globalQueue.postRunnable(() -> {
            final File directory = new File(ApplicationLoader.getFilesDirFixed(), "cache");
            directory.mkdirs();
            final File file = new File(directory, "PureGram-smoothness.json");
            final byte[] data = Recording.report();
            final boolean ready = data != null && Files.write(file, data);
            AndroidUtilities.runOnUIThread(() -> {
                if (getParentActivity() == null) {
                    return;
                }
                if (ready) {
                    done.run(file);
                } else {
                    toast(get("smoothness.report.failed"));
                }
            });
        }));
    }

    private void toChat(File file) {
        final Bundle args = new Bundle();
        args.putBoolean("onlySelect", true);
        args.putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_FORWARD);
        final DialogsActivity picker = new DialogsActivity(args);
        picker.setDelegate((dialogs, dids, message, param, notify, scheduleDate, scheduleRepeatPeriod, topics) -> {
            for (int i = 0; i < dids.size(); i++) {
                SendMessagesHelper.prepareSendingDocument(AccountInstance.getInstance(currentAccount), file.getPath(), file.getPath(), null, null, MIME, dids.get(i).dialogId, null, null, null, null, null, notify, scheduleDate, null, null, false);
            }
            dialogs.finishFragment();
            return true;
        });
        presentFragment(picker);
    }

    private static String number(double value, int digits) {
        return String.format(Locale.getDefault(), "%." + digits + "f", value);
    }

    private static String milliseconds(double value, int digits) {
        return get("smoothness.unit.milliseconds").replace("{value}", number(value, digits));
    }

    private static String percent(double share, int digits) {
        return get("smoothness.unit.percent").replace("{value}", number(share * 100, digits));
    }

    private static String duration(double value) {
        final long seconds = Math.round(value);
        if (seconds < 60) {
            return get("smoothness.unit.seconds").replace("{value}", String.valueOf(seconds));
        }
        return get("smoothness.unit.minutes").replace("{minutes}", String.valueOf(seconds / 60)).replace("{seconds}", String.valueOf(seconds % 60));
    }
}
