package org.puregram.media;

import static org.puregram.core.PureStrings.get;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextPaint;

import org.puregram.core.Setting;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.DialogCell;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Set;
import java.util.WeakHashMap;

public final class DownloadStatus {

    public static final class Item {
        public int messageId;
        public String title;
        public int count;
        public long total;
        public long loaded;
        public int percent;
        public boolean paused = true;

        private double weight;
        private double weighted;

        public String percentText() {
            return paused ? get("downloads.status.paused") : percent + " %";
        }

        public String sizeText() {
            return total <= 0 ? null : get("downloads.status.size", "downloaded", AndroidUtilities.formatFileSize(loaded), "total", AndroidUtilities.formatFileSize(total));
        }

        public CharSequence rowText() {
            return "⬇\uFE0E " + title + (count > 1 ? " +" + (count - 1) : "");
        }

        boolean sameRow(Item other) {
            return other != null && count == other.count && title.equals(other.title);
        }

        @Override
        public boolean equals(Object object) {
            return object instanceof Item && sameRow((Item) object) && messageId == ((Item) object).messageId && percent == ((Item) object).percent && paused == ((Item) object).paused && total == ((Item) object).total;
        }

        @Override
        public int hashCode() {
            return messageId;
        }
    }

    private static final long TICK = 300;

    @SuppressWarnings("unchecked")
    private static final HashMap<String, Item>[] states = new HashMap[UserConfig.MAX_ACCOUNT_COUNT];
    private static final NotificationCenter.NotificationCenterDelegate[] observers = new NotificationCenter.NotificationCenterDelegate[UserConfig.MAX_ACCOUNT_COUNT];
    private static final Set<DialogCell> rows = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<DownloadPanel> panels = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Runnable tick = DownloadStatus::refresh;
    private static final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    private DownloadStatus() {
    }

    public static void start() {
        Setting.observe(setting -> {
            if (setting == null || setting == MediaSettings.statusInChat || setting == MediaSettings.statusInChatList) {
                schedule(0);
            }
        });
    }

    public static void onAccountStarted(int account) {
        AndroidUtilities.runOnUIThread(() -> {
            if (observers[account] != null) {
                return;
            }
            observers[account] = (id, current, args) -> schedule(0);
            NotificationCenter.getInstance(account).addObserver(observers[account], NotificationCenter.onDownloadingFilesChanged);
            schedule(0);
        });
    }

    private static void schedule(long delay) {
        AndroidUtilities.cancelRunOnUIThread(tick);
        AndroidUtilities.runOnUIThread(tick, delay);
    }

    private static void refresh() {
        final boolean on = MediaSettings.statusInChat.get() || MediaSettings.statusInChatList.get();
        boolean changed = false;
        boolean active = false;
        for (int account = 0; account < states.length; account++) {
            if (observers[account] == null) {
                continue;
            }
            final HashMap<String, Item> next = on ? collect(account) : null;
            final HashMap<String, Item> state = next == null || next.isEmpty() ? null : next;
            active |= state != null;
            if (state == null ? states[account] != null : !state.equals(states[account])) {
                states[account] = state;
                changed = true;
            }
        }
        if (changed) {
            for (DialogCell row : new ArrayList<>(rows)) {
                row.pureDownloadChanged();
            }
            for (DownloadPanel panel : new ArrayList<>(panels)) {
                panel.update(true);
            }
        }
        if (active) {
            schedule(TICK);
        }
    }

    private static HashMap<String, Item> collect(int account) {
        final HashMap<String, Item> result = new HashMap<>();
        for (MessageObject message : DownloadController.getInstance(account).downloadingFiles) {
            if (message == null || message.getDocument() == null) {
                continue;
            }
            final String name = FileLoader.getAttachFileName(message.getDocument());
            final boolean loading = FileLoader.getInstance(account).isLoadingFile(name);
            final long[] sizes = ImageLoader.getInstance().getFileProgressSizes(name);
            final long total = message.getDocument().size;
            final long loaded = sizes == null ? 0 : Math.min(total, sizes[0]);
            final long topicId = MessageObject.getTopicId(account, message.messageOwner, true);
            add(result, key(message.getDialogId(), 0), message, total, loaded, loading);
            if (topicId != 0) {
                add(result, key(message.getDialogId(), topicId), message, total, loaded, loading);
            }
        }
        for (Item item : result.values()) {
            item.percent = item.weight <= 0 ? 0 : (int) Math.round(item.weighted / item.weight * 100);
        }
        return result;
    }

    private static void add(HashMap<String, Item> result, String key, MessageObject message, long total, long loaded, boolean loading) {
        Item item = result.get(key);
        if (item == null) {
            item = new Item();
            item.messageId = message.getId();
            item.title = title(message);
            result.put(key, item);
        }
        item.count++;
        item.total += total;
        item.loaded += loaded;
        final double weight = total > 0 ? total : 1 << 30;
        item.weight += weight;
        item.weighted += total > 0 ? loaded : 0;
        item.paused &= !loading;
    }

    private static String title(MessageObject message) {
        final String name = FileLoader.getDocumentFileName(message.getDocument());
        if (name != null && !name.isEmpty()) {
            return name;
        }
        final String mime = message.getDocument().mime_type == null ? "" : message.getDocument().mime_type;
        return get(message.isVideo() || mime.startsWith("video/") ? "downloads.status.video" : mime.startsWith("audio/") ? "downloads.status.audio" : mime.startsWith("image/") ? "downloads.status.image" : "downloads.status.file");
    }

    private static String key(long dialogId, long topicId) {
        return topicId == 0 ? String.valueOf(dialogId) : dialogId + "_" + topicId;
    }

    static Item find(int account, long dialogId, long topicId) {
        final HashMap<String, Item> state = account < 0 || account >= states.length ? null : states[account];
        return state == null ? null : state.get(key(dialogId, topicId));
    }

    public static Item forRow(int account, long dialogId, long topicId) {
        return MediaSettings.statusInChatList.get() ? find(account, dialogId, topicId) : null;
    }

    public static void attach(DialogCell row) {
        rows.add(row);
    }

    public static void detach(DialogCell row) {
        rows.remove(row);
    }

    static void attach(DownloadPanel panel) {
        panels.add(panel);
    }

    static void detach(DownloadPanel panel) {
        panels.remove(panel);
    }

    public static void drawRow(Canvas canvas, Item item, float x, float y, float width, Theme.ResourcesProvider resourcesProvider) {
        text.setTextSize(dp(12));
        text.setColor(Theme.getColor(Theme.key_chats_message, resourcesProvider));
        final String percent = item.percentText();
        final float textWidth = text.measureText(percent);
        final float length = Math.max(dp(24), width - textWidth - dp(8));
        drawBar(canvas, x, y - dp(1.5f), length, dp(3), item.percent, resourcesProvider);
        canvas.drawText(percent, x + length + dp(8), y + dp(4), text);
    }

    static void drawBar(Canvas canvas, float x, float y, float width, float height, int percent, Theme.ResourcesProvider resourcesProvider) {
        final int color = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
        bar.setColor(Theme.multAlpha(color, .2f));
        canvas.drawRoundRect(x, y, x + width, y + height, height / 2, height / 2, bar);
        if (percent > 0) {
            bar.setColor(color);
            canvas.drawRoundRect(x, y, x + Math.max(height, width * percent / 100f), y + height, height / 2, height / 2, bar);
        }
    }
}
