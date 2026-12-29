package org.puregram.spy;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.MetricAffectingSpan;

import org.telegram.messenger.Emoji;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ColoredImageSpan;

import java.util.List;

public final class Marks {

    private static final int INLINE_VERSIONS = 5;

    private static final class VersionsSpan extends MetricAffectingSpan {
        private final float alpha = 1f - SpySettings.versionsTransparency.get() / 100f;

        @Override
        public void updateMeasureState(TextPaint paint) {
            paint.setTextSize(paint.getTextSize() * .9f);
        }

        @Override
        public void updateDrawState(TextPaint paint) {
            updateMeasureState(paint);
            paint.setAlpha((int) (paint.getAlpha() * alpha));
        }
    }

    private static final class DateSpan extends MetricAffectingSpan {
        @Override
        public void updateMeasureState(TextPaint paint) {
            paint.setTextSkewX(-.2f);
        }

        @Override
        public void updateDrawState(TextPaint paint) {
            paint.setTextSkewX(-.2f);
        }
    }

    private Marks() {
    }

    private static boolean usable(MessageObject message) {
        return message != null && message.messageOwner != null && !message.scheduled && !message.isSponsored() && message.getId() != 0;
    }

    public static float alpha(MessageObject message) {
        if (!usable(message) || !Kept.isKept(message)) {
            return 1f;
        }
        return Math.max(.1f, 1f - SpySettings.transparency.get() / 100f);
    }

    public static CharSequence time(MessageObject message, MessageObject.GroupedMessages group, CharSequence time) {
        if (!usable(message)) {
            return time;
        }
        boolean deleted = false;
        boolean bookmarked = false;
        boolean timed = false;
        final boolean local = org.puregram.messages.LocalCreator.isLocal(message);
        int versions = 0;
        final List<MessageObject> messages = group != null && !group.messages.isEmpty() ? group.messages : java.util.Collections.singletonList(message);
        for (MessageObject item : messages) {
            final long dialogId = item.getDialogId();
            deleted |= Kept.deletedAt(item.currentAccount, dialogId, item.getId()) != 0;
            versions = Math.max(versions, Edits.count(item.currentAccount, dialogId, item.getId()));
            timed |= org.puregram.messages.Restrictions.isTimed(item);
            bookmarked |= SpySettings.bookmarks.get() && Bookmarks.has(item.currentAccount, dialogId, item.getId());
        }
        if (!deleted && !bookmarked && !timed && !local && versions == 0) {
            return time;
        }
        final SpannableStringBuilder text = new SpannableStringBuilder();
        if (deleted) {
            icon(text, "\uD83D\uDDD1", R.drawable.msg_delete);
        }
        if (timed) {
            icon(text, "\uD83D\uDD25", R.drawable.msg_mini_fireon);
        }
        if (local) {
            icon(text, "\uD83D\uDCCD", R.drawable.msg_location);
        }
        if (bookmarked) {
            icon(text, "\uD83D\uDD16", R.drawable.msg_saved);
        }
        if (versions > 0) {
            icon(text, "\u270F", R.drawable.msg_edit);
            text.append(String.valueOf(versions)).append(' ');
        }
        return text.append(time);
    }

    private static void icon(SpannableStringBuilder text, String placeholder, int resource) {
        final int start = text.length();
        text.append(placeholder);
        final ColoredImageSpan span = new ColoredImageSpan(resource);
        span.setSize((int) (Theme.chat_timePaint.getTextSize() * 1.15f));
        text.setSpan(span, start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.append(' ');
    }

    public static CharSequence withVersions(MessageObject message, CharSequence text) {
        final CharSequence base = clean(text);
        if (!usable(message) || TextUtils.isEmpty(base) || !SpySettings.editHistoryInline.get()) {
            return base;
        }
        if (Edits.count(message.currentAccount, message.getDialogId(), message.getId()) == 0) {
            return base;
        }
        final List<Edits.Version> versions = Edits.versions(message.currentAccount, message.getDialogId(), message.getId());
        if (versions.isEmpty()) {
            return base;
        }
        final SpannableStringBuilder result = new SpannableStringBuilder(base);
        final int start = result.length();
        for (int i = Math.min(INLINE_VERSIONS, versions.size()) - 1; i >= 0; i--) {
            final Edits.Version version = versions.get(i);
            result.append('\n');
            final int dateStart = result.length();
            result.append(LocaleController.formatDateTime(version.date, true));
            result.setSpan(new DateSpan(), dateStart, result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            result.append(" — ");
            final String media = SpyMedia.title(version.media);
            if (media != null) {
                result.append(media).append(TextUtils.isEmpty(version.text) ? "" : ", ");
            }
            if (!TextUtils.isEmpty(version.text)) {
                result.append(Emoji.replaceEmoji(version.text, Theme.chat_msgTextPaint.getFontMetricsInt(), false));
            }
        }
        result.setSpan(new VersionsSpan(), start, result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return result;
    }

    public static CharSequence clean(CharSequence text) {
        if (!(text instanceof Spanned)) {
            return text;
        }
        final Spanned spanned = (Spanned) text;
        final VersionsSpan[] spans = spanned.getSpans(0, spanned.length(), VersionsSpan.class);
        return spans.length == 0 ? text : new SpannableStringBuilder(text, 0, spanned.getSpanStart(spans[0]));
    }
}
