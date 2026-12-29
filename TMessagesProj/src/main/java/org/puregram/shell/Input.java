package org.puregram.shell;

import static org.puregram.core.PureStrings.get;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.UnderlineSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ChatActivityEnterView;
import org.telegram.ui.Components.EditTextCaption;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;

public final class Input {

    private static final int TOOLBAR = 40;
    public static final String[] STYLES = {"bold", "italic", "monospace", "strikethrough", "underline", "spoiler", "quote", "code"};

    private Input() {
    }

    public static int lift() {
        return dp(Math.max(0, Math.min(220, ShellSettings.inputLift.get())));
    }

    public static int left() {
        return dp(Math.max(0, Math.min(160, ShellSettings.inputLeft.get())));
    }

    public static int right() {
        return dp(Math.max(0, Math.min(160, ShellSettings.inputRight.get())));
    }

    public static float toolbarFactor(float inset) {
        return Math.max(0, Math.min(1, (inset - dp(60)) / dp(100)));
    }

    public static int toolbarHeight() {
        return dp(TOOLBAR + 4);
    }

    public static boolean hasToolbar() {
        return ShellSettings.formattingToolbar.get();
    }

    public static boolean counts() {
        return ShellSettings.characterCounter.get();
    }

    public static TextView counter(Context context, int color) {
        final TextView view = new TextView(context);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 9);
        view.setTypeface(AndroidUtilities.bold());
        view.setTextColor(color);
        view.setGravity(Gravity.RIGHT);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    public static View toolbar(Context context, ChatActivityEnterView enterView, Theme.ResourcesProvider resources) {
        final HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        final LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER);
        final String[] labels = {"B", "I", "M", "S", "U"};
        for (int i = 0; i < STYLES.length + 1; i++) {
            final int index = i;
            final View button;
            final int color = Theme.getColor(Theme.key_glass_defaultIcon, resources);
            if (i < labels.length) {
                final TextView text = new TextView(context);
                final SpannableString label = new SpannableString(labels[i]);
                final Object span = i == 0 ? new StyleSpan(Typeface.BOLD) : i == 1 ? new StyleSpan(Typeface.ITALIC) : i == 2 ? new TypefaceSpan("monospace") : i == 3 ? new StrikethroughSpan() : new UnderlineSpan();
                label.setSpan(span, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                text.setText(label);
                text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
                text.setTextColor(color);
                text.setGravity(Gravity.CENTER);
                button = text;
            } else {
                final android.widget.ImageView image = new android.widget.ImageView(context);
                image.setScaleType(android.widget.ImageView.ScaleType.CENTER);
                image.setImageResource(i == 5 ? R.drawable.msg_spoiler : i == 6 ? R.drawable.menu_quote_specific : i == 7 ? R.drawable.msg_replace : R.drawable.msg_link);
                image.setColorFilter(new android.graphics.PorterDuffColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN));
                button = image;
            }
            button.setBackground(Theme.createSelectorDrawable(Theme.multAlpha(color, .12f), Theme.RIPPLE_MASK_CIRCLE_20DP));
            button.setContentDescription(i < STYLES.length ? styleName(STYLES[i]) : org.telegram.messenger.LocaleController.getString(R.string.CreateLink));
            button.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                apply(enterView.getEditField(), index);
            });
            row.addView(button, LayoutHelper.createLinear(40, TOOLBAR));
        }
        scroll.addView(row, LayoutHelper.createScroll(LayoutHelper.MATCH_PARENT, TOOLBAR, Gravity.CENTER));
        return scroll;
    }

    private static void apply(EditTextCaption field, int index) {
        if (field == null) {
            return;
        }
        int start = field.getSelectionStart();
        int end = field.getSelectionEnd();
        if (start < 0 || field.length() == 0) {
            return;
        }
        if (start == end) {
            final CharSequence text = field.getText();
            while (start > 0 && !Character.isWhitespace(text.charAt(start - 1))) {
                start--;
            }
            while (end < text.length() && !Character.isWhitespace(text.charAt(end))) {
                end++;
            }
            if (start == end) {
                start = 0;
                end = text.length();
            }
        }
        field.setSelectionOverride(start, end);
        switch (index) {
            case 0:
                field.makeSelectedBold();
                break;
            case 1:
                field.makeSelectedItalic();
                break;
            case 2:
                field.makeSelectedMono();
                break;
            case 3:
                field.makeSelectedStrike();
                break;
            case 4:
                field.makeSelectedUnderline();
                break;
            case 5:
                field.makeSelectedSpoiler();
                break;
            case 6:
                field.makeSelectedQuote();
                break;
            case 7:
                final CharSequence part = field.getText().subSequence(start, end);
                field.setSelectionOverride(-1, -1);
                field.getText().replace(start, end, "```\n" + part + "\n```");
                break;
            default:
                field.makeSelectedUrl();
        }
    }

    public static String styleName(String style) {
        return get("interface.input.style" + Character.toUpperCase(style.charAt(0)) + style.substring(1));
    }

    public static ArrayList<TLRPC.MessageEntity> format(CharSequence text, ArrayList<TLRPC.MessageEntity> entities) {
        if (!ShellSettings.autoFormatting.get() || text == null || text.length() == 0 || text.charAt(0) == '/') {
            return entities;
        }
        boolean words = false;
        for (int i = 0; i < text.length() && !words; i++) {
            words = Character.isLetterOrDigit(text.charAt(i));
        }
        if (!words) {
            return entities;
        }
        final TLRPC.MessageEntity entity = create(ShellSettings.autoFormattingStyle.get());
        final ArrayList<TLRPC.MessageEntity> result = entities == null ? new ArrayList<>() : entities;
        for (TLRPC.MessageEntity other : result) {
            final boolean code = other instanceof TLRPC.TL_messageEntityCode || other instanceof TLRPC.TL_messageEntityPre;
            if (other.getClass() == entity.getClass() || code || other instanceof TLRPC.TL_messageEntityBlockquote || !result.isEmpty() && (entity instanceof TLRPC.TL_messageEntityCode || entity instanceof TLRPC.TL_messageEntityPre)) {
                return entities;
            }
        }
        entity.offset = 0;
        entity.length = text.length();
        result.add(0, entity);
        return result;
    }

    private static TLRPC.MessageEntity create(String style) {
        switch (style) {
            case "italic":
                return new TLRPC.TL_messageEntityItalic();
            case "monospace":
                return new TLRPC.TL_messageEntityCode();
            case "strikethrough":
                return new TLRPC.TL_messageEntityStrike();
            case "underline":
                return new TLRPC.TL_messageEntityUnderline();
            case "spoiler":
                return new TLRPC.TL_messageEntitySpoiler();
            case "quote":
                return new TLRPC.TL_messageEntityBlockquote();
            case "code":
                final TLRPC.TL_messageEntityPre code = new TLRPC.TL_messageEntityPre();
                code.language = "";
                return code;
            default:
                return new TLRPC.TL_messageEntityBold();
        }
    }

    public static int emojiPage(int saved) {
        return ShellSettings.emojiTabFirst.get() ? 0 : saved;
    }
}
