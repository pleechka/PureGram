package org.puregram.media;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.ChatActivityTopPanelLayout;
import org.telegram.ui.Components.LayoutHelper;

public final class DownloadPanel extends FrameLayout {

    private final ChatActivity chat;
    private final ChatActivityTopPanelLayout parent;
    private final TextView title;
    private final TextView status;
    private DownloadStatus.Item item;

    private DownloadPanel(Context context, ChatActivity chat, ChatActivityTopPanelLayout parent) {
        super(context);
        this.chat = chat;
        this.parent = parent;
        setWillNotDraw(false);

        title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_chat_topPanelTitle, chat.getResourceProvider()));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        addView(title, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT, 14, 6, 150, 0));

        status = new TextView(context);
        status.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        status.setTextColor(Theme.getColor(Theme.key_chat_topPanelMessage, chat.getResourceProvider()));
        status.setSingleLine(true);
        status.setGravity(Gravity.RIGHT);
        addView(status, LayoutHelper.createFrame(136, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.RIGHT, 0, 7, 14, 0));

        setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, chat.getResourceProvider()), 2));
        setOnClickListener(v -> {
            if (item != null) {
                chat.scrollToMessageId(item.messageId, 0, true, 0, true, 0);
            }
        });
    }

    public static void attach(ChatActivity chat, ChatActivityTopPanelLayout parent) {
        if (!MediaSettings.statusInChat.get() || chat.getDialogId() == 0 || chat.isInPreviewMode()) {
            return;
        }
        final DownloadPanel panel = new DownloadPanel(parent.getContext(), chat, parent);
        parent.addView(panel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 38));
        parent.setPriority(panel, 13);
        parent.setDebugName(panel, "pure downloads");
        parent.setViewVisible(panel, false, false);
        parent.addOnAttachStateChangeListener(new OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View view) {
                DownloadStatus.attach(panel);
                panel.update(false);
            }

            @Override
            public void onViewDetachedFromWindow(View view) {
                DownloadStatus.detach(panel);
            }
        });
    }

    void update(boolean animated) {
        item = MediaSettings.statusInChat.get() ? DownloadStatus.find(chat.getCurrentAccount(), chat.getDialogId(), chat.isTopic ? chat.getTopicId() : 0) : null;
        if (item != null) {
            final String size = item.sizeText();
            title.setText(item.rowText());
            status.setText(item.paused || size == null ? item.percentText() : size);
            invalidate();
        }
        parent.setViewVisible(this, item != null, animated);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (item != null) {
            DownloadStatus.drawBar(canvas, dp(14), dp(30), getWidth() - dp(28), dp(3), item.percent, chat.getResourceProvider());
        }
    }
}
