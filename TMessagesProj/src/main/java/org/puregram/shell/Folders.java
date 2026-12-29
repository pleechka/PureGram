package org.puregram.shell;

import static org.puregram.core.PureStrings.get;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ImageSpan;

import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.core.Setting;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.Components.ColoredImageSpan;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Folders {

    public static final Map<String, Integer> SYMBOLS = new LinkedHashMap<>();

    static {
        SYMBOLS.put("chats", R.drawable.msg_discussion);
        SYMBOLS.put("person", R.drawable.msg_openprofile);
        SYMBOLS.put("group", R.drawable.msg_groups);
        SYMBOLS.put("channel", R.drawable.msg_channel);
        SYMBOLS.put("bot", R.drawable.msg_bot);
        SYMBOLS.put("unread", R.drawable.msg_markunread);
        SYMBOLS.put("star", R.drawable.msg_fave);
        SYMBOLS.put("home", R.drawable.msg_home);
        SYMBOLS.put("work", R.drawable.msg_work);
        SYMBOLS.put("saved", R.drawable.msg_saved);
        SYMBOLS.put("bell", R.drawable.msg_unmute);
        SYMBOLS.put("mute", R.drawable.msg_mute);
        SYMBOLS.put("lock", R.drawable.msg_secret);
        SYMBOLS.put("archive", R.drawable.msg_archive);
        SYMBOLS.put("photo", R.drawable.msg_photos);
        SYMBOLS.put("call", R.drawable.msg_calls);
        SYMBOLS.put("link", R.drawable.msg_link);
        SYMBOLS.put("money", R.drawable.msg_payment_card);
        SYMBOLS.put("calendar", R.drawable.msg_calendar2);
        SYMBOLS.put("folder", R.drawable.msg_folders);
    }

    public static final float TAB_PADDING = ShellSettings.compactFolders.get() ? 14 : 24;
    public static final boolean BELOW = ShellSettings.foldersAtBottom.get();
    public static final int HEIGHT = 36 + Math.max(0, Math.min(24, ShellSettings.folderBarHeight.get()));

    private Folders() {
    }

    static boolean onSetting(Setting<?> setting) {
        if (setting != null && setting != ShellSettings.hideAllChats && setting != ShellSettings.allChatsTitle && setting != ShellSettings.folderIcons && setting != ShellSettings.folderIconsOnly) {
            return false;
        }
        redraw();
        return true;
    }

    private static void redraw() {
        AndroidUtilities.runOnUIThread(() -> {
            for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
                if (UserConfig.getInstance(account).isClientActivated()) {
                    NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogFiltersUpdated);
                }
            }
        });
    }

    public static boolean hides(int account, MessagesController.DialogFilter filter, ArrayList<MessagesController.DialogFilter> filters) {
        if (!ShellSettings.hideAllChats.get() || !filter.isDefault()) {
            return false;
        }
        for (MessagesController.DialogFilter other : filters) {
            if (!other.isDefault() && !other.locked && !org.puregram.security.SecretFolder.hides(account, other)) {
                return true;
            }
        }
        return false;
    }

    public static boolean hides(int account, ArrayList<MessagesController.DialogFilter> filters, int index) {
        return index >= 0 && index < filters.size() && (org.puregram.security.SecretFolder.hides(account, filters.get(index)) || hides(account, filters.get(index), filters));
    }

    public static int position(int account, ArrayList<MessagesController.DialogFilter> filters, int index) {
        int result = index;
        for (int i = 0; i < index; i++) {
            if (hides(account, filters, i)) {
                result--;
            }
        }
        return result;
    }

    public static String allChatsTitle() {
        return "long".equals(ShellSettings.allChatsTitle.get()) ? get("interface.menu.allChatsTitleLong") : LocaleController.getString(R.string.FilterAllChats);
    }

    public static String icon(int account, MessagesController.DialogFilter filter) {
        return ShellSettings.folderIcons.object(account).optString(String.valueOf(filter.id), "");
    }

    public static void setIcon(int account, int folder, String icon) {
        try {
            final JSONObject icons = ShellSettings.folderIcons.object(account);
            final String old = icons.optString(String.valueOf(folder), "");
            if (old.startsWith("p:") && !old.equals(icon)) {
                file(old).delete();
            }
            icons.put(String.valueOf(folder), icon == null || icon.isEmpty() ? null : icon);
            ShellSettings.folderIcons.put(account, icons);
        } catch (JSONException ignore) {
        }
    }

    private static File file(String icon) {
        final File folder = new File(ApplicationLoader.applicationContext.getFilesDir(), "puregram/folders");
        folder.mkdirs();
        return new File(folder, new File(icon.substring(2)).getName());
    }

    public static boolean setPicture(int account, int folder, Uri uri) {
        try {
            final BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            try (InputStream stream = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(stream, null, options);
            }
            options.inJustDecodeBounds = false;
            options.inSampleSize = Math.max(1, Math.min(options.outWidth, options.outHeight) / 128);
            final Bitmap source;
            try (InputStream stream = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri)) {
                source = BitmapFactory.decodeStream(stream, null, options);
            }
            if (source == null) {
                return false;
            }
            final int side = Math.min(source.getWidth(), source.getHeight());
            final Bitmap square = Bitmap.createBitmap(source, (source.getWidth() - side) / 2, (source.getHeight() - side) / 2, side, side);
            final String icon = "p:" + UserConfig.getInstance(account).getClientUserId() + "_" + folder + "_" + System.currentTimeMillis() + ".png";
            try (FileOutputStream stream = new FileOutputStream(file(icon))) {
                Bitmap.createScaledBitmap(square, 96, 96, true).compress(Bitmap.CompressFormat.PNG, 100, stream);
            }
            setIcon(account, folder, icon);
            return true;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    public static CharSequence label(String icon, int size) {
        if (icon.isEmpty()) {
            return null;
        }
        final String value = icon.length() > 2 ? icon.substring(2) : "";
        if (icon.startsWith("e:")) {
            return value;
        }
        final SpannableStringBuilder text = new SpannableStringBuilder("x");
        if (icon.startsWith("s:")) {
            final Integer res = SYMBOLS.get(value);
            if (res == null) {
                return null;
            }
            final ColoredImageSpan span = new ColoredImageSpan(res);
            span.setSize(AndroidUtilities.dp(size));
            text.setSpan(span, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return text;
        }
        final Bitmap bitmap = BitmapFactory.decodeFile(file(icon).getPath());
        if (bitmap == null) {
            return null;
        }
        final Drawable drawable = new BitmapDrawable(ApplicationLoader.applicationContext.getResources(), bitmap);
        drawable.setBounds(0, 0, AndroidUtilities.dp(size), AndroidUtilities.dp(size));
        text.setSpan(new CenteredSpan(drawable), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    private static final class CenteredSpan extends ImageSpan {
        CenteredSpan(Drawable drawable) {
            super(drawable);
        }

        @Override
        public int getSize(android.graphics.Paint paint, CharSequence text, int start, int end, android.graphics.Paint.FontMetricsInt metrics) {
            return getDrawable().getBounds().width();
        }

        @Override
        public void draw(android.graphics.Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, android.graphics.Paint paint) {
            canvas.save();
            canvas.translate(x, (top + bottom - getDrawable().getBounds().height()) / 2f);
            getDrawable().draw(canvas);
            canvas.restore();
        }
    }

    public static CharSequence title(int account, MessagesController.DialogFilter filter, CharSequence title) {
        final String icon = icon(account, filter);
        if (icon.isEmpty()) {
            return title;
        }
        CharSequence label = label(icon, 18);
        if (label == null) {
            return title;
        }
        if (icon.startsWith("e:")) {
            label = org.telegram.messenger.Emoji.replaceEmoji(label, org.telegram.ui.ActionBar.Theme.dialogs_messagePaint[0].getFontMetricsInt(), false);
        }
        return ShellSettings.folderIconsOnly.get() ? label : new SpannableStringBuilder(label).append(" ").append(title);
    }

    public static boolean hasIcon(int account, MessagesController.DialogFilter filter) {
        return !icon(account, filter).isEmpty();
    }

    public static void remember(int account, ArrayList<MessagesController.DialogFilter> filters, int position) {
        if (ShellSettings.rememberLastFolder.get() && restored.contains(account) && position >= 0 && position < filters.size() && !org.puregram.security.SecretFolder.hides(account, filters.get(position))) {
            ShellSettings.lastFolder.set(account, filters.get(position).id);
        }
    }

    private static final java.util.HashSet<Integer> restored = new java.util.HashSet<>();

    public static int restore(int account, ArrayList<MessagesController.DialogFilter> filters) {
        if (!restored.add(account) || !ShellSettings.rememberLastFolder.get()) {
            return -1;
        }
        final int id = ShellSettings.lastFolder.get(account);
        for (int i = 0; i < filters.size(); i++) {
            final MessagesController.DialogFilter filter = filters.get(i);
            if (id != 0 && filter.id == id && !filter.locked && !org.puregram.security.SecretFolder.hides(account, filter)) {
                return i;
            }
        }
        return -1;
    }
}
