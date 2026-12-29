package org.puregram.shell;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.view.View;

import org.puregram.core.Setting;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.AvatarSpan;
import org.telegram.ui.Cells.DialogCell;

import java.util.ArrayList;

public final class ChatList {

    public static final boolean SEARCH_HIDDEN = ShellSettings.hideSearchField.get();
    private static float row = readRow();
    private static float avatar = readAvatar();

    private ChatList() {
    }

    private static float percent(Setting.Str setting, int min, int max) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(setting.get()))) / 100f;
        } catch (NumberFormatException e) {
            return 1f;
        }
    }

    private static float readRow() {
        return percent(ShellSettings.rowScale, 80, 130) * (ShellSettings.compactList.get() ? .85f : 1f);
    }

    private static float readAvatar() {
        return percent(ShellSettings.avatarScale, 70, 120) * (ShellSettings.compactList.get() ? .82f : 1f);
    }

    static boolean onSetting(Setting<?> setting) {
        if (setting == null || setting == ShellSettings.rowScale || setting == ShellSettings.avatarScale || setting == ShellSettings.compactList) {
            row = readRow();
            avatar = readAvatar();
        } else if (setting != ShellSettings.hideEmojiStatus && setting != ShellSettings.senderAvatars && setting != ShellSettings.hidePreview && setting != ShellSettings.hidePreviewScope && setting != ShellSettings.hidePreviewPeers && setting != ShellSettings.hideStories && setting != ShellSettings.hideStoryRings) {
            return false;
        }
        redraw();
        return true;
    }

    static void redraw() {
        AndroidUtilities.runOnUIThread(() -> {
            for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
                if (UserConfig.getInstance(account).isClientActivated()) {
                    NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogsNeedReload, true);
                    NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.storiesUpdated);
                }
            }
        });
    }

    public static int height(int base) {
        if (row == 1f) {
            return base;
        }
        final int lowest = base - AndroidUtilities.dp(18);
        return Math.max(lowest, Math.round(base * row));
    }

    public static float shift(int base) {
        return row == 1f ? 0 : (height(base) - base) / 2f;
    }

    public static void avatar(android.graphics.RectF rect) {
        if (avatar == 1f) {
            return;
        }
        final float inset = rect.width() * (1f - avatar) / 2f;
        rect.inset(inset, inset);
    }

    public static int avatarRadius(int radius) {
        return avatar > 1f ? (int) Math.ceil(radius * avatar) : radius;
    }

    public static boolean hidesStatus() {
        return ShellSettings.hideEmojiStatus.get();
    }

    public static CharSequence preview(int account, long dialogId) {
        if (!ShellSettings.hidePreview.get()) {
            return null;
        }
        return "all".equals(ShellSettings.hidePreviewScope.get()) || ShellSettings.hidePreviewPeers.contains(account, dialogId) ? " " : null;
    }

    public static CharSequence covered(int account, long dialogId) {
        final CharSequence locked = org.puregram.security.ChatLock.preview(account, dialogId);
        return locked != null ? locked : preview(account, dialogId);
    }

    public static CharSequence sender(DialogCell cell, int account, MessageObject message, CharSequence name) {
        if (!ShellSettings.senderAvatars.get() || message == null || name == null || name.length() == 0 || message.isOutOwner()) {
            return name;
        }
        final long id = message.getFromChatId();
        if (id == 0 || id == message.getDialogId()) {
            return name;
        }
        final MessagesController controller = MessagesController.getInstance(account);
        final AvatarSpan span = new AvatarSpan(cell, account, 16);
        span.needDrawShadow = false;
        span.usePaintAlpha = false;
        if (id > 0) {
            final TLRPC.User user = controller.getUser(id);
            if (user == null) {
                return name;
            }
            span.setUser(user);
        } else {
            final TLRPC.Chat chat = controller.getChat(-id);
            if (chat == null) {
                return name;
            }
            span.setChat(chat);
        }
        final SpannableStringBuilder text = new SpannableStringBuilder("a ");
        text.setSpan(span, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text.append(name);
    }

    public static boolean hidesStories() {
        return ShellSettings.hideStories.get();
    }

    public static boolean hidesConnection() {
        return ShellSettings.hideConnectionText.get();
    }

    public static boolean hidesProxySponsor(int type) {
        return type == MessagesController.PROMO_TYPE_PROXY && ShellSettings.hideProxySponsor.get();
    }

    public static void findById(int account, String query, ArrayList<Object> result, ArrayList<CharSequence> names) {
        for (Object object : findById(account, query)) {
            boolean known = false;
            for (Object other : result) {
                known |= object instanceof TLRPC.User && other instanceof TLRPC.User && ((TLRPC.User) object).id == ((TLRPC.User) other).id;
                known |= object instanceof TLRPC.Chat && other instanceof TLRPC.Chat && ((TLRPC.Chat) object).id == ((TLRPC.Chat) other).id;
            }
            if (!known) {
                result.add(object);
                names.add(object instanceof TLRPC.User ? org.telegram.messenger.UserObject.getUserName((TLRPC.User) object) : ((TLRPC.Chat) object).title);
            }
        }
    }

    private static ArrayList<Object> findById(int account, String query) {
        final ArrayList<Object> found = new ArrayList<>();
        if (!ShellSettings.searchById.get()) {
            return found;
        }
        long id;
        try {
            final String text = query.startsWith("id") ? query.substring(2).trim() : query;
            if (text.length() < 4 || text.length() > 19) {
                return found;
            }
            id = Long.parseLong(text);
        } catch (NumberFormatException e) {
            return found;
        }
        if (id < -1000000000000L) {
            id = -(-id - 1000000000000L);
        }
        final MessagesController controller = MessagesController.getInstance(account);
        final org.telegram.messenger.MessagesStorage storage = org.telegram.messenger.MessagesStorage.getInstance(account);
        final long plain = Math.abs(id);
        if (id > 0) {
            TLRPC.User user = controller.getUser(plain);
            if (user == null) {
                user = storage.getUser(plain);
            }
            if (user != null) {
                found.add(user);
            }
        }
        TLRPC.Chat chat = controller.getChat(plain);
        if (chat == null) {
            chat = storage.getChat(plain);
        }
        if (chat != null) {
            found.add(chat);
        }
        return found;
    }

    static void invalidate(View view) {
        if (view != null) {
            view.invalidate();
        }
    }
}
