package org.puregram.look;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Spannable;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ReplacementSpan;

import org.puregram.core.Setting;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.time.FastDateFormat;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Cells.IMessageCell;
import org.telegram.ui.Components.ChatAvatarContainer;

import java.util.ArrayList;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Look {

    private static final Pattern HEX = Pattern.compile("(?<![\\w#/&=])#([0-9a-fA-F]{6})(?!\\w)");
    private static final Paint online = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static FastDateFormat plain;
    private static FastDateFormat withSeconds;

    private Look() {
    }

    public static void start() {
        Setting.observe(setting -> {
            if (setting != null && !setting.key.startsWith("appearance.") && !setting.key.startsWith("android.chatBackground") && !setting.key.startsWith("android.profileBackground")) {
                return;
            }
            AndroidUtilities.runOnUIThread(() -> changed(setting));
        });
    }

    private static void changed(Setting<?> setting) {
        if (setting == null || setting.key.startsWith("appearance.bubbles.")) {
            Bubbles.changed();
        }
        if (setting == null || setting.key.startsWith("appearance.theme.") || setting.key.startsWith("appearance.liquidGlass.") || setting.key.startsWith("appearance.checkmarks.")) {
            Theme.refreshThemeColors(false, setting != null && !setting.key.equals(LookSettings.amoled.key));
        }
        if (setting == null || setting.key.contains("ackground")) {
            Backdrop.reload();
        }
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated()) {
                NotificationCenter.getInstance(a).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_NAME | MessagesController.UPDATE_MASK_STATUS);
            }
        }
    }

    private static String seconds(Date date) {
        final FastDateFormat current = LocaleController.getInstance().getFormatterDay();
        if (withSeconds == null || plain != current) {
            plain = current;
            withSeconds = FastDateFormat.getInstance(current.getPattern().replace("mm", "mm:ss"), LocaleController.getInstance().getCurrentLocale());
        }
        return withSeconds.format(date);
    }

    public static String time(MessageObject current, MessageObject message, boolean edited, String original) {
        if (TextUtils.isEmpty(original) || !edited && !LookSettings.seconds.get() && !LookSettings.hideTime.get()) {
            return original;
        }
        String result = original;
        if (edited && LookSettings.hideEdited.get()) {
            result = ChatMessageCell.timeString(current, message, false, 0);
        } else if (edited && LookSettings.hideTime.get()) {
            return LocaleController.getString(R.string.EditedMessage);
        }
        if (!LookSettings.seconds.get() && !LookSettings.hideTime.get() || current.scheduled) {
            return result;
        }
        final Date date = new Date((current.realDate != 0 ? current.realDate : message.messageOwner.date) * 1000L);
        final String day = LocaleController.getInstance().getFormatterDay().format(date);
        if (LookSettings.hideTime.get()) {
            return result.replace(day, "").trim();
        }
        return result.replace(day, seconds(date));
    }

    public static boolean hidesTimePlate(MessageObject message, CharSequence text) {
        if (LookSettings.stickerHideTime.get() && message.isAnyKindOfSticker() && !message.isAnimatedEmoji()) {
            return true;
        }
        return LookSettings.hideTime.get() && TextUtils.isEmpty(text) && !message.isOutOwner() && !message.notime && (LookSettings.hideViews.get() || message.messageOwner == null || (message.messageOwner.flags & TLRPC.MESSAGE_FLAG_HAS_VIEWS) == 0);
    }

    private static boolean isPost(MessageObject message) {
        return message.messageOwner != null && message.messageOwner.post;
    }

    public static boolean hidesReactions(MessageObject message) {
        final String mode = LookSettings.hideReactions.get();
        return !"off".equals(mode) && ("all".equals(mode) || (isPost(message) ? "channels" : "chats").equals(mode));
    }

    public static boolean hidesComments(MessageObject message) {
        return LookSettings.hideComments.get() && isPost(message);
    }

    public static boolean isWide(MessageObject message) {
        return LookSettings.widePosts.get() && isPost(message);
    }

    public static ArrayList<TLRPC.MessageEntity> entities(ArrayList<TLRPC.MessageEntity> entities, boolean out) {
        final String mode = LookSettings.hideFormatting.get();
        if (entities == null || entities.isEmpty() || !"all".equals(mode) && !(out ? "outgoing" : "incoming").equals(mode)) {
            return entities;
        }
        final ArrayList<TLRPC.MessageEntity> result = new ArrayList<>();
        for (TLRPC.MessageEntity entity : entities) {
            if (!(entity instanceof TLRPC.TL_messageEntityBold || entity instanceof TLRPC.TL_messageEntityItalic || entity instanceof TLRPC.TL_messageEntityUnderline
                || entity instanceof TLRPC.TL_messageEntityStrike || entity instanceof TLRPC.TL_messageEntityCode || entity instanceof TLRPC.TL_messageEntityPre
                || entity instanceof TLRPC.TL_messageEntityBlockquote)) {
                result.add(entity);
            }
        }
        return result;
    }

    public static void swatches(CharSequence text) {
        if (!LookSettings.colorSwatches.get() || !(text instanceof Spannable) || TextUtils.indexOf(text, '#') < 0) {
            return;
        }
        final Spannable spannable = (Spannable) text;
        final Matcher matcher = HEX.matcher(text);
        while (matcher.find()) {
            if (spannable.getSpans(matcher.start(), matcher.end(), ReplacementSpan.class).length == 0) {
                spannable.setSpan(new Swatch(LookSettings.parse(matcher.group(1))), matcher.start(), matcher.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
    }

    private static final class Swatch extends ReplacementSpan {
        private static final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int color;

        Swatch(int color) {
            this.color = color;
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt metrics) {
            if (metrics != null) {
                paint.getFontMetricsInt(metrics);
            }
            return (int) Math.ceil(paint.measureText(text, start, end) + paint.getTextSize() * 1.05f);
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint textPaint) {
            canvas.drawText(text, start, end, x, y, textPaint);
            final float size = textPaint.getTextSize();
            paint.setColor(color);
            canvas.drawCircle(x + textPaint.measureText(text, start, end) + size * 0.6f, y - size * 0.35f, size * 0.38f, paint);
        }
    }

    public static String exactTime(String text, long date) {
        return LookSettings.exactLastSeen.get() && date > 0 ? text + " (" + seconds(new Date(date * 1000L)) + ")" : text;
    }

    public static float stickerScale() {
        return Math.max(50, Math.min(200, LookSettings.stickerSize.get())) / 100f;
    }

    public static void drawOnline(Canvas canvas, IMessageCell cell, Theme.ResourcesProvider resources) {
        if (!LookSettings.authorOnline.get() || cell.getAvatarImage() == null) {
            return;
        }
        final MessageObject message = cell.getMessageObject();
        final long id = message == null ? 0 : message.getFromChatId();
        if (id <= 0) {
            return;
        }
        final TLRPC.User user = MessagesController.getInstance(message.currentAccount).getUser(id);
        if (user == null || user.bot || user.self || user.status == null) {
            return;
        }
        if (user.status.expires <= ConnectionsManager.getInstance(message.currentAccount).getCurrentTime() && !MessagesController.getInstance(message.currentAccount).onlinePrivacy.containsKey(user.id)) {
            return;
        }
        final float x = cell.getAvatarImage().getImageX2() - AndroidUtilities.dp(5);
        final float y = cell.getAvatarImage().getImageY2() - AndroidUtilities.dp(5);
        online.setColor(Theme.getColor(Theme.key_windowBackgroundWhite, resources));
        canvas.drawCircle(x, y, AndroidUtilities.dp(6), online);
        online.setColor(Theme.getColor(Theme.key_chats_onlineCircle, resources));
        canvas.drawCircle(x, y, AndroidUtilities.dp(4.5f), online);
    }

    public static void header(ActionBar actionBar, ChatAvatarContainer container) {
        if (container != null) {
            container.pureHide(LookSettings.hideTitle.get(), LookSettings.hideAvatar.get());
        }
        if (actionBar != null) {
            actionBar.pureHide(LookSettings.hideBack.get(), container != null && LookSettings.hideTitle.get() && LookSettings.hideAvatar.get());
        }
    }

    public static boolean hidesPinned() {
        return LookSettings.hidePinned.get();
    }
}
