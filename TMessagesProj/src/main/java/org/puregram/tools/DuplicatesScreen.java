package org.puregram.tools;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;

import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;

import org.puregram.history.Walk;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;

class DuplicatesScreen extends PureScreen {

    private static final int BATCH = 100;

    private final long dialogId;
    private final Duplicates finder = new Duplicates();
    private final HashSet<Integer> skipped = new HashSet<>();
    private final HashMap<Integer, Drawable> pictures = new HashMap<>();
    private ArrayList<Duplicates.Group> groups = new ArrayList<>();
    private int scanned;
    private Walk walk;
    private Walk.State state = Walk.State.RUNNING;

    DuplicatesScreen(long dialogId) {
        this.dialogId = dialogId;
    }

    @Override
    public boolean onFragmentCreate() {
        final TLRPC.Chat chat = dialogId < 0 ? MessagesController.getInstance(currentAccount).getChat(-dialogId) : null;
        final long[] published = {0};
        walk = new Walk(currentAccount, dialogId, 0, true, (history, messages) -> {
            synchronized (finder) {
                for (int i = 0; i < messages.size(); i++) {
                    finder.add(Duplicates.item(currentAccount, messages.get(i), chat));
                }
            }
            if (System.currentTimeMillis() - published[0] > 500) {
                published[0] = System.currentTimeMillis();
                publish();
            }
        }, value -> {
            state = value;
            publish();
        });
        walk.start();
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        walk.pause();
        super.onFragmentDestroy();
    }

    @Override
    public CharSequence getTitle() {
        return get("chatTools.duplicates.title");
    }

    private void publish() {
        final ArrayList<Duplicates.Group> found;
        final int count;
        synchronized (finder) {
            found = finder.find();
            count = finder.scanned;
        }
        AndroidUtilities.runOnUIThread(() -> {
            groups = found;
            scanned = count;
            update();
        });
    }

    @Override
    public void build(Rows rows) {
        if (state == Walk.State.RUNNING) {
            rows.action(get("chatTools.progress.pause"), null, walk::pause);
            rows.footer(plural("chatTools.duplicates.scanning", scanned));
        } else if (state == Walk.State.FINISHED) {
            rows.footer(groups.isEmpty() ? get("chatTools.duplicates.empty") : plural("chatTools.duplicates.scanned", scanned));
        } else {
            rows.action(get("chatTools.progress.resume"), null, walk::start);
            rows.footer(get(state == Walk.State.FAILED ? "chatTools.progress.failed" : "chatTools.progress.paused"));
        }
        if (groups.isEmpty()) {
            return;
        }
        final ArrayList<Duplicates.Item> selected = new ArrayList<>();
        long bytes = 0;
        for (Duplicates.Group group : groups) {
            if (!skipped.contains(group.original().mid)) {
                for (Duplicates.Item item : group.removable()) {
                    selected.add(item);
                    bytes += item.bytes;
                }
            }
        }
        rows.action(plural("chatTools.duplicates.delete", selected.size()), null, selected.isEmpty() ? null : () -> ask(selected)).red().enabled(!selected.isEmpty());
        rows.footer(get("chatTools.duplicates.deleteFooter", "size", AndroidUtilities.formatFileSize(bytes)));

        final DateFormat format = DateFormat.getDateInstance(DateFormat.SHORT);
        rows.header(plural("chatTools.duplicates.groups", groups.size()));
        for (Duplicates.Group group : groups) {
            final Duplicates.Item original = group.original();
            final boolean marked = !skipped.contains(original.mid) && !group.removable().isEmpty();
            rows.action(get(original.video ? "chatTools.duplicates.video" : "chatTools.duplicates.photo") + ", " + format.format(new Date(original.date * 1000L)), null, () -> actions(group, marked))
                .value(plural("chatTools.duplicates.copies", group.items.size() - 1) + (marked ? " ✓" : ""))
                .keywords(String.valueOf(original.mid))
                .picture = picture(original);
        }
        rows.footer(get("chatTools.duplicates.groupsFooter"));
    }

    private Drawable picture(Duplicates.Item item) {
        if (!pictures.containsKey(item.mid)) {
            final Bitmap bitmap = item.preview == null ? null : ImageLoader.getStrippedPhotoBitmap(item.preview, "b");
            RoundedBitmapDrawable drawable = null;
            if (bitmap != null) {
                final int side = Math.min(bitmap.getWidth(), bitmap.getHeight());
                drawable = RoundedBitmapDrawableFactory.create(getContext().getResources(), Bitmap.createBitmap(bitmap, (bitmap.getWidth() - side) / 2, (bitmap.getHeight() - side) / 2, side, side));
                drawable.setCornerRadius(side / 6f);
            }
            pictures.put(item.mid, drawable);
        }
        return pictures.get(item.mid);
    }

    private void actions(Duplicates.Group group, boolean marked) {
        if (getParentActivity() == null) {
            return;
        }
        final boolean removable = !group.removable().isEmpty();
        final ArrayList<CharSequence> items = new ArrayList<>();
        items.add(get("chatTools.duplicates.openOriginal"));
        items.add(get("chatTools.duplicates.openCopy"));
        if (removable) {
            items.add(get(marked ? "chatTools.duplicates.keepAll" : "chatTools.duplicates.select"));
        }
        final AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        if (!removable) {
            builder.setTitle(get("chatTools.duplicates.noRights"));
        }
        builder.setItems(items.toArray(new CharSequence[0]), (dialog, which) -> {
            if (which < 2) {
                ChatTools.open(this, dialogId, group.items.get(which == 0 ? 0 : group.items.size() - 1).mid);
            } else {
                if (!skipped.remove(group.original().mid)) {
                    skipped.add(group.original().mid);
                }
                update();
            }
        });
        showDialog(builder.create());
    }

    private void ask(ArrayList<Duplicates.Item> items) {
        if (getParentActivity() == null) {
            return;
        }
        final TLRPC.Chat chat = dialogId < 0 ? MessagesController.getInstance(currentAccount).getChat(-dialogId) : null;
        final boolean channel = ChatObject.isChannel(chat);
        boolean everyone = true;
        if (chat != null && !channel && !ChatObject.hasAdminRights(chat)) {
            for (Duplicates.Item item : items) {
                everyone &= item.out;
            }
        }
        final ArrayList<CharSequence> titles = new ArrayList<>();
        final ArrayList<Boolean> forAll = new ArrayList<>();
        if (everyone) {
            titles.add(get("chatTools.duplicates.deleteForEveryone"));
            forAll.add(true);
        }
        if (!channel) {
            titles.add(get("chatTools.duplicates.deleteForMe"));
            forAll.add(false);
        }
        showDialog(new AlertDialog.Builder(getParentActivity())
            .setTitle(plural("chatTools.duplicates.confirm", items.size()))
            .setItems(titles.toArray(new CharSequence[0]), (dialog, which) -> delete(items, forAll.get(which)))
            .create());
    }

    private void delete(ArrayList<Duplicates.Item> items, boolean forAll) {
        final HashSet<Integer> removed = new HashSet<>();
        for (int from = 0; from < items.size(); from += BATCH) {
            final ArrayList<Integer> mids = new ArrayList<>();
            for (Duplicates.Item item : items.subList(from, Math.min(items.size(), from + BATCH))) {
                mids.add(item.mid);
            }
            removed.addAll(mids);
            MessagesController.getInstance(currentAccount).deleteMessages(mids, null, null, dialogId, 0, forAll, 0);
        }
        synchronized (finder) {
            finder.remove(removed);
        }
        publish();
        toast(this, plural("chatTools.duplicates.deleted", items.size()));
    }
}
