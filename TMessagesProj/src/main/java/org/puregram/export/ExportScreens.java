package org.puregram.export;

import static org.puregram.core.PureStrings.get;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.WindowManager;

import org.puregram.core.Files;
import org.puregram.core.Peers;
import org.puregram.core.Setting;
import org.puregram.history.Kind;
import org.puregram.security.Auth;
import org.puregram.tools.ChatTools;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;

public final class ExportScreens {

    private static final int SAVE = 7431;

    private ExportScreens() {
    }

    public static class Main extends PureScreen {

        @Override
        public CharSequence getTitle() {
            return get("chatExport.setup.title");
        }

        @Override
        public void build(Rows rows) {
            rows.action(get("chatExport.menu.chat"), get("chatExport.menu.chatInfo"), () -> ChatTools.pick(this, id -> new Setup(id))).icon(R.drawable.msg_download).keywords(get("chatExport.menu.keywords"));
            rows.link(get("chatExport.menu.account"), get("chatExport.menu.accountInfo"), () -> new Setup(0)).icon(R.drawable.msg_archive).keywords(get("chatExport.menu.keywords"));
            rows.action(get("chatExport.menu.jobs"), get("chatExport.menu.jobsInfo"), this::openJobs).icon(R.drawable.msg_media);
            rows.footer(get("chatExport.menu.footer"));
            ChatTools.buildMenu(this, rows);
        }

        private void openJobs() {
            if (Exports.current() == null) {
                presentFragment(new Jobs());
                return;
            }
            Auth.ask(getParentActivity(), get("chatExport.jobs.authReason"), granted -> {
                if (granted) {
                    presentFragment(new Progress());
                }
            });
        }
    }

    public static void buildChat(Rows rows, long dialogId) {
        rows.link(get("chatExport.menu.profileItem"), null, () -> new Setup(dialogId)).icon(R.drawable.msg_download);
    }

    static String status(Job job) {
        final Journal journal = job.journal;
        if (journal.stage == Journal.FINISHED) {
            return get("chatExport.progress.finished");
        }
        if (journal.error != null) {
            return get("chatExport.progress.failed", "reason", Exports.error(journal.error));
        }
        if (!job.isRunning()) {
            return get("chatExport.jobs.paused", "index", journal.chat, "count", journal.chats.size());
        }
        switch (journal.stage) {
            case Journal.PLANNING:
                return get("chatExport.progress.planning");
            case Journal.SECTIONS:
                return get("chatExport.progress.sections");
            default:
                final int count = journal.chats.size();
                final int index = Math.min(journal.chat, count - 1);
                return get("chatExport.progress.chat", "index", index + 1, "count", count, "name", index < 0 ? "" : journal.chats.get(index).name);
        }
    }

    private static class Setup extends PureScreen {

        private static final String[] KEYS = {"photos", "videos", "voiceMessages", "videoMessages", "stickers", "gifs", "files"};

        private final long dialogId;

        Setup(long dialogId) {
            this.dialogId = dialogId;
        }

        @Override
        public CharSequence getTitle() {
            return get("chatExport.setup.title");
        }

        private String target() {
            return dialogId == 0 ? get("chatExport.setup.accountTitle") : Peers.name(currentAccount, dialogId);
        }

        @Override
        public void build(Rows rows) {
            rows.header(get("chatExport.setup.target"));
            rows.action(target(), null, null);
            rows.gap();

            rows.header(get("chatExport.setup.mediaHeader"));
            for (int i = 0; i < KEYS.length; i++) {
                final Setting.Bool setting = ExportSettings.of(ExportSettings.KINDS[i]);
                rows.toggle(setting, get("chatExport.setup." + KEYS[i]), null);
            }
            if (ExportSettings.anyMedia()) {
                final String[] labels = new String[ExportSettings.LIMITS.length];
                for (int i = 0; i < labels.length; i++) {
                    labels[i] = "0".equals(ExportSettings.LIMITS[i]) ? get("chatExport.setup.sizeUnlimited") : get("chatExport.setup.sizeMegabytes", "size", ExportSettings.LIMITS[i]);
                }
                rows.choice(ExportSettings.sizeLimit, get("chatExport.setup.sizeLimit"), null, ExportSettings.LIMITS, labels);
            }
            rows.footer(get("chatExport.setup.mediaFooter"));

            rows.header(get("chatExport.setup.formatHeader"));
            final String[] formats = {get("chatExport.setup.formatHtml"), get("chatExport.setup.formatJson"), get("chatExport.setup.formatBoth")};
            for (int i = 0; i < formats.length; i++) {
                final String value = ExportSettings.FORMATS[i];
                rows.check(value.equals(ExportSettings.format.get()), formats[i], null, () -> ExportSettings.format.set(value));
            }
            rows.gap();

            rows.action(get("chatExport.setup.start"), null, this::start);
            rows.footer(get(dialogId == 0 ? "chatExport.setup.accountFooter" : "chatExport.setup.startFooter") + "\n" + get("chatExport.setup.freeSpace", "size", AndroidUtilities.formatFileSize(Job.freeSpace())));
        }

        private void start() {
            if (Exports.isBusy()) {
                toast(get("chatExport.setup.alreadyRunning"));
                return;
            }
            if (Job.freeSpace() < Job.MINIMUM_SPACE) {
                toast(get("chatExport.progress.errorNoSpace"));
                return;
            }
            Auth.ask(getParentActivity(), get("chatExport.setup.authReason"), granted -> {
                if (granted && !Exports.isBusy()) {
                    Exports.start(currentAccount, dialogId, target());
                    presentFragment(new Progress(), true);
                }
            });
        }
    }

    private static class Progress extends PureScreen {

        private final Runnable observer = this::changed;
        private int percent = -1;

        @Override
        public boolean onFragmentCreate() {
            Exports.observe(observer);
            return super.onFragmentCreate();
        }

        @Override
        public void onFragmentDestroy() {
            Exports.unobserve(observer);
            super.onFragmentDestroy();
        }

        @Override
        public void onResume() {
            super.onResume();
            keepScreen(Exports.isBusy());
        }

        @Override
        public void onPause() {
            super.onPause();
            keepScreen(false);
        }

        private void changed() {
            if (!isPaused) {
                keepScreen(Exports.isBusy());
            }
            update();
        }

        private void keepScreen(boolean on) {
            final Activity activity = getParentActivity();
            if (activity == null) {
                return;
            }
            if (on) {
                activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } else {
                activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }
        }

        @Override
        public CharSequence getTitle() {
            return get("chatExport.progress.title");
        }

        @Override
        public void build(Rows rows) {
            final Job job = Exports.current();
            if (job == null) {
                rows.footer(get("chatExport.progress.none"));
                return;
            }
            final Journal journal = job.journal;
            rows.header(journal.title);
            rows.action(status(job), get("chatExport.progress.stats", "messages", journal.messages, "files", journal.files, "size", AndroidUtilities.formatFileSize(journal.bytes)), null).keywords("status");
            rows.gap();
            if (journal.stage == Journal.FINISHED) {
                final boolean idle = percent < 0;
                rows.action(get("chatExport.progress.saveToFiles"), null, this::pickPlace).enabled(idle);
                rows.action(get("chatExport.progress.shareZip"), null, this::share).enabled(idle);
                if (!idle) {
                    rows.action(get("chatExport.progress.archiving", "percent", percent), null, null).keywords("percent");
                }
                rows.action(get("chatExport.progress.done"), null, this::discard).red().enabled(idle);
                rows.footer(get("chatExport.progress.doneFooter"));
            } else if (job.isRunning()) {
                rows.action(get("chatExport.progress.cancel"), null, () -> confirm(get("chatExport.progress.cancelTitle"), get("chatExport.progress.cancelText"), get("chatExport.progress.cancel"), true, this::discard)).red();
                rows.footer(get("chatExport.progress.runningFooter"));
            } else {
                rows.action(get("chatExport.progress.retry"), null, this::retry);
                rows.action(get("chatExport.progress.delete"), null, this::discard).red();
            }
        }

        private void retry() {
            if (Job.freeSpace() < Job.MINIMUM_SPACE) {
                toast(get("chatExport.progress.errorNoSpace"));
            } else {
                Exports.resume();
            }
        }

        private void discard() {
            final Job job = Exports.current();
            if (job != null) {
                Exports.discard(job.journal.id);
            }
            finishFragment();
        }

        private void pickPlace() {
            final Job job = Exports.current();
            if (job == null) {
                return;
            }
            final Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(Intent.EXTRA_TITLE, job.journal.output + ".zip");
            try {
                startActivityForResult(intent, SAVE);
            } catch (Exception e) {
                FileLog.e(e);
            }
        }

        @Override
        public void onActivityResultFragment(int request, int result, Intent data) {
            if (request != SAVE || result != Activity.RESULT_OK || data == null || data.getData() == null) {
                return;
            }
            try {
                final OutputStream output = ApplicationLoader.applicationContext.getContentResolver().openOutputStream(data.getData(), "w");
                archive(output, this::discard);
            } catch (Exception e) {
                FileLog.e(e);
                toast(get("chatExport.progress.zipFailed"));
            }
        }

        private void share() {
            final Job job = Exports.current();
            if (job == null) {
                return;
            }
            final File file = new File(job.directory, job.journal.output + ".zip");
            try {
                archive(new FileOutputStream(file), () -> Files.share(this, file, "application/zip"));
            } catch (Exception e) {
                FileLog.e(e);
                toast(get("chatExport.progress.zipFailed"));
            }
        }

        private void archive(OutputStream output, Runnable done) {
            final Job job = Exports.current();
            if (job == null || percent >= 0) {
                return;
            }
            percent = 0;
            update();
            Exports.zip(job.output(), output, value -> {
                percent = value;
                update();
            }, success -> {
                percent = -1;
                update();
                if (success) {
                    done.run();
                } else {
                    toast(get("chatExport.progress.zipFailed"));
                }
            });
        }
    }

    private static class Jobs extends PureScreen {

        private ArrayList<Journal> journals = new ArrayList<>();
        private final Runnable observer = this::load;

        @Override
        public boolean onFragmentCreate() {
            Exports.observe(observer);
            load();
            return super.onFragmentCreate();
        }

        @Override
        public void onFragmentDestroy() {
            Exports.unobserve(observer);
            super.onFragmentDestroy();
        }

        private void load() {
            Utilities.globalQueue.postRunnable(() -> {
                final ArrayList<Journal> result = Exports.stored(currentAccount);
                AndroidUtilities.runOnUIThread(() -> {
                    journals = result;
                    update();
                });
            }, 150);
        }

        @Override
        public CharSequence getTitle() {
            return get("chatExport.jobs.title");
        }

        @Override
        public void build(Rows rows) {
            rows.header(get("chatExport.jobs.header"));
            if (journals.isEmpty()) {
                rows.action(get("chatExport.jobs.empty"), null, null);
            }
            final DateFormat format = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
            for (Journal journal : journals) {
                final boolean finished = journal.stage == Journal.FINISHED;
                final String state = finished ? get("chatExport.jobs.finished") : journal.error != null ? Exports.error(journal.error) : get("chatExport.jobs.paused", "index", journal.chat, "count", journal.chats.size());
                rows.action(journal.title, format.format(new Date(journal.created)) + " · " + state, () -> actions(journal, finished)).keywords(journal.id);
            }
            rows.footer(get("chatExport.jobs.footer"));
        }

        private void actions(Journal journal, boolean finished) {
            final Context context = getParentActivity();
            if (context == null) {
                return;
            }
            final CharSequence[] items = {get(finished ? "chatExport.jobs.open" : "chatExport.jobs.resume"), get("chatExport.jobs.delete")};
            showDialog(new AlertDialog.Builder(context).setTitle(journal.title).setItems(items, (dialog, which) -> {
                if (which == 1) {
                    Exports.discard(journal.id);
                    return;
                }
                Auth.ask(getParentActivity(), get(finished ? "chatExport.jobs.authReason" : "chatExport.setup.authReason"), granted -> {
                    if (!granted) {
                        return;
                    }
                    if (Exports.isBusy()) {
                        toast(get("chatExport.setup.alreadyRunning"));
                        return;
                    }
                    Exports.open(currentAccount, journal);
                    presentFragment(new Progress());
                });
            }).create());
        }
    }
}
