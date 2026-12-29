package org.puregram.tiktok;

import static org.puregram.core.PureStrings.get;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.ChatActivityTopPanelLayout;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.MediaActionDrawable;
import org.telegram.ui.Components.RadialProgress2;

import java.util.List;

@SuppressLint("ViewConstructor")
public final class TikTokPanel extends FrameLayout {

    private final ChatActivity chat;
    private final ChatActivityTopPanelLayout parent;
    private final Ring ring;
    private final TextView title;
    private final TextView status;
    private final TextView action;
    private TikTokJobs.Job job;

    private static final class Ring extends View {

        final RadialProgress2 progress;

        Ring(Context context, Theme.ResourcesProvider provider) {
            super(context);
            progress = new RadialProgress2(this, provider);
            progress.setCircleRadius(dp(17));
            progress.setMaxIconSize(dp(17));
            progress.setColorKeys(Theme.key_chat_inLoader, Theme.key_chat_inLoaderSelected, Theme.key_chat_inMediaIcon, Theme.key_chat_inMediaIconSelected);
            progress.setProgressRect(dp(3), dp(3), dp(37), dp(37));
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            progress.onAttachedToWindow();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            progress.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            progress.setProgressColor(Theme.getColor(Theme.key_chat_inMediaIcon));
            progress.draw(canvas);
        }
    }

    private TikTokPanel(Context context, ChatActivity chat, ChatActivityTopPanelLayout parent) {
        super(context);
        this.chat = chat;
        this.parent = parent;
        final Theme.ResourcesProvider provider = chat.getResourceProvider();

        ring = new Ring(context, provider);
        ring.setOnClickListener(v -> {
            if (job == null) {
                return;
            }
            if (job.isActive()) {
                TikTokJobs.dismiss(job);
            } else if (job.state == TikTokJobs.State.FAILED) {
                TikTokJobs.retry(job);
            }
        });
        addView(ring, LayoutHelper.createFrame(40, 40, Gravity.LEFT | Gravity.CENTER_VERTICAL, 8, 0, 0, 0));

        title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_chat_topPanelTitle, provider));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        addView(title, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT, 56, 6, 140, 0));

        status = new TextView(context);
        status.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        status.setSingleLine(true);
        status.setEllipsize(TextUtils.TruncateAt.END);
        addView(status, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT, 56, 25, 140, 0));

        action = new TextView(context);
        action.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        action.setTypeface(AndroidUtilities.bold());
        action.setTextColor(Theme.getColor(Theme.key_chat_topPanelTitle, provider));
        action.setGravity(Gravity.CENTER);
        action.setPadding(dp(8), 0, dp(8), 0);
        action.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, provider), Theme.RIPPLE_MASK_ALL));
        action.setOnClickListener(v -> {
            if (job == null) {
                return;
            }
            if (job.state == TikTokJobs.State.FAILED) {
                TikTokJobs.retry(job);
            } else {
                TikTokJobs.send(job);
            }
        });
        addView(action, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, Gravity.RIGHT, 0, 0, 40, 0));

        final ImageView close = new ImageView(context);
        close.setScaleType(ImageView.ScaleType.CENTER);
        close.setImageResource(R.drawable.miniplayer_close);
        close.setColorFilter(Theme.getColor(Theme.key_chat_topPanelClose, provider));
        close.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, provider), 1, dp(14)));
        close.setContentDescription(org.telegram.messenger.LocaleController.getString(R.string.Close));
        close.setOnClickListener(v -> {
            if (job != null) {
                TikTokJobs.dismiss(job);
            }
        });
        addView(close, LayoutHelper.createFrame(36, LayoutHelper.MATCH_PARENT, Gravity.RIGHT, 0, 0, 4, 0));
    }

    public static void attach(ChatActivity chat, ChatActivityTopPanelLayout parent) {
        if (!TikTok.enabled.get() || chat.getDialogId() == 0 || chat.isInPreviewMode()) {
            return;
        }
        final TikTokPanel panel = new TikTokPanel(parent.getContext(), chat, parent);
        parent.addView(panel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 50));
        parent.setPriority(panel, 14);
        parent.setDebugName(panel, "pure tiktok");
        parent.setViewVisible(panel, false, false);
        parent.addOnAttachStateChangeListener(new OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View view) {
                TikTokJobs.attach(panel);
                panel.update(false);
            }

            @Override
            public void onViewDetachedFromWindow(View view) {
                TikTokJobs.detach(panel);
            }
        });
    }

    void update(boolean animated) {
        final List<TikTokJobs.Job> jobs = TikTokJobs.of(chat.getCurrentAccount(), chat.getDialogId());
        final boolean fresh = job == null;
        job = jobs.isEmpty() ? null : jobs.get(jobs.size() - 1);
        if (job != null) {
            final StringBuilder name = new StringBuilder(get("tikTok.strip.title"));
            if (job.item != null && !TextUtils.isEmpty(job.item.author)) {
                name.append(" · @").append(job.item.author);
            }
            if (jobs.size() > 1) {
                name.append(" · +").append(jobs.size() - 1);
            }
            title.setText(name);
            status.setText(statusText(job));
            final boolean failed = job.state == TikTokJobs.State.FAILED;
            status.setTextColor(Theme.getColor(failed ? Theme.key_text_RedRegular : Theme.key_chat_topPanelMessage, chat.getResourceProvider()));
            action.setText(failed ? get("tikTok.strip.retry") : get("tikTok.strip.sendHere"));
            action.setVisibility(failed || job.state == TikTokJobs.State.DONE && !job.sent ? VISIBLE : GONE);
            ring.progress.setIcon(failed ? MediaActionDrawable.ICON_DOWNLOAD : job.state == TikTokJobs.State.DONE ? MediaActionDrawable.ICON_CHECK : MediaActionDrawable.ICON_CANCEL, true, animated && !fresh);
            if (job.isActive()) {
                ring.progress.setProgress(job.progress(), animated && !fresh);
            }
        }
        parent.setViewVisible(this, job != null, animated);
    }

    private static String statusText(TikTokJobs.Job job) {
        switch (job.state) {
            case RESOLVING:
                return get("tikTok.strip.resolving");
            case DOWNLOADING:
                if (job.item != null && job.item.photos.size() > 1) {
                    return get("tikTok.strip.downloadingPhotos", "current", String.valueOf(Math.max(1, job.photo)), "total", String.valueOf(job.item.photos.size()));
                }
                if (job.total > 0) {
                    return get("tikTok.strip.downloadingBytes", "done", AndroidUtilities.formatFileSize(job.done), "total", AndroidUtilities.formatFileSize(job.total));
                }
                return get("tikTok.strip.downloadingSize", "done", AndroidUtilities.formatFileSize(job.done));
            case SAVING:
                return get("tikTok.strip.saving");
            case FAILED:
                final String error = get("tikTok.error." + job.failure.code, "code", String.valueOf(job.failure.http));
                return job.sentLinkInstead ? get("tikTok.strip.sentLinkInstead", "error", error) : error;
            default:
                if (job.sent) {
                    return get(job.saved ? "tikTok.strip.sentAndSaved" : "tikTok.strip.sent");
                }
                return get(job.saved ? "tikTok.strip.saved" : job.save ? "tikTok.strip.photosUnavailable" : "tikTok.strip.downloaded");
        }
    }
}
