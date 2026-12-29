package org.puregram.spy;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Emoji;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.ChatSearchTabs;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;

public class BookmarkRow extends ChatSearchTabs {

    private final ChatActivity chat;
    private final LinearLayout list;

    public BookmarkRow(Context context, ChatActivity chat) {
        super(context);
        this.chat = chat;
        final HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(dp(11), 0, dp(11), 0);
        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.HORIZONTAL);
        list.setGravity(Gravity.CENTER_VERTICAL);
        scroll.addView(list, new HorizontalScrollView.LayoutParams(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT));
        addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        setVisibility(GONE);
    }

    public void open(boolean open) {
        final ArrayList<Bookmarks.Item> items = new ArrayList<>();
        if (open && SpySettings.bookmarks.get()) {
            for (Bookmarks.Item item : Bookmarks.list(chat.getCurrentAccount(), chat.getDialogId())) {
                if (!chat.isTopic || item.topicId == chat.getTopicId()) {
                    items.add(item);
                }
            }
        }
        if (items.isEmpty()) {
            if (isShown()) {
                show(false);
            }
            return;
        }
        list.removeAllViews();
        final int color = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, chat.getResourceProvider());
        for (Bookmarks.Item item : items) {
            final TextView view = new TextView(getContext());
            view.setTextSize(14);
            view.setTypeface(AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM), Typeface.NORMAL);
            view.setTextColor(color);
            view.setSingleLine(true);
            view.setEllipsize(TextUtils.TruncateAt.END);
            view.setMaxWidth(dp(220));
            view.setGravity(Gravity.CENTER);
            view.setPadding(dp(10), 0, dp(10), 0);
            view.setText(Emoji.replaceEmoji("\uD83D\uDD16 " + item.title, view.getPaint().getFontMetricsInt(), false));
            view.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(13), Theme.multAlpha(color, .1f), Theme.multAlpha(color, .2f)));
            view.setOnClickListener(v -> chat.scrollToMessageId(item.mid, 0, true, 0, true, 0));
            list.addView(view, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 26, 0, 0, 6, 0));
        }
        show(true);
    }
}
