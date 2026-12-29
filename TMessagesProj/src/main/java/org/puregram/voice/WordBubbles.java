package org.puregram.voice;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;

public final class WordBubbles {

    private static final class Bubble {
        final RectF rect;
        final int word;

        Bubble(RectF rect, int word) {
            this.rect = rect;
            this.word = word;
        }
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArrayList<Bubble> bubbles = new ArrayList<>();
    private MessageObject.TextLayoutBlocks layout;
    private int[] words;
    private int pressed = -1;

    public static boolean enabled() {
        return VoiceSettings.wordBubbles.get();
    }

    private void build(MessageObject.TextLayoutBlocks layout, int[] words) {
        this.layout = layout;
        this.words = words;
        bubbles.clear();
        for (MessageObject.TextLayoutBlock block : layout.textLayoutBlocks) {
            if (block.textLayout == null) {
                continue;
            }
            final int length = block.textLayout.getText().length();
            final float x = block.isRtl() ? -(layout.textXOffset - (block.quote ? AndroidUtilities.dp(10) : 0)) : 0;
            final float y = block.textYOffset(layout.textLayoutBlocks) + block.padTop;
            for (int i = 0; i + 3 < words.length; i += 4) {
                final int start = Math.max(words[i], block.charactersOffset) - block.charactersOffset;
                final int end = Math.min(words[i + 1], block.charactersEnd) - block.charactersOffset;
                if (start >= end || end > length) {
                    continue;
                }
                final int word = i;
                block.textLayout.getSelectionPath(start, end, new Path() {
                    @Override
                    public void addRect(float left, float top, float right, float bottom, Direction direction) {
                        final RectF rect = new RectF(Math.min(left, right) + x, top + y, Math.max(left, right) + x, bottom + y);
                        rect.inset(-AndroidUtilities.dpf2(1.5f), AndroidUtilities.dpf2(0.5f));
                        bubbles.add(new Bubble(rect, word));
                    }
                });
            }
        }
    }

    public void draw(Canvas canvas, MessageObject.TextLayoutBlocks layout, int[] words, int color) {
        if (layout == null || layout.textLayoutBlocks == null) {
            bubbles.clear();
            return;
        }
        if (this.layout != layout || this.words != words) {
            build(layout, words);
        }
        paint.setColor(Theme.multAlpha(color, 0.13f));
        for (Bubble bubble : bubbles) {
            final float radius = Math.min(AndroidUtilities.dp(6), bubble.rect.height() * 0.35f);
            canvas.drawRoundRect(bubble.rect, radius, radius, paint);
        }
    }

    private int wordAt(float x, float y) {
        final float slop = AndroidUtilities.dp(2);
        for (Bubble bubble : bubbles) {
            if (x >= bubble.rect.left - slop && x <= bubble.rect.right + slop && y >= bubble.rect.top - slop && y <= bubble.rect.bottom + slop) {
                return bubble.word;
            }
        }
        return -1;
    }

    public boolean touch(MotionEvent event, float x, float y, MessageObject message, Runnable play) {
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            pressed = wordAt(x, y);
            return pressed >= 0;
        }
        if (pressed < 0) {
            return false;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            pressed = -1;
            return false;
        }
        if (action == MotionEvent.ACTION_UP) {
            final int word = pressed;
            pressed = -1;
            if (word == wordAt(x, y) && word + 2 < words.length) {
                seek(message, words[word + 2], play);
            }
        }
        return true;
    }

    private static void seek(MessageObject message, int start, Runnable play) {
        final MediaController controller = MediaController.getInstance();
        final double duration = message.audioDurationMs > 0 ? message.audioDurationMs : message.getDuration() * 1000;
        if (duration <= 0) {
            return;
        }
        final float progress = (float) Math.max(0, Math.min(0.99, start / duration));
        if (controller.isPlayingMessage(message)) {
            final MessageObject playing = controller.getPlayingMessageObject();
            controller.seekToProgress(playing, progress);
            if (controller.isMessagePaused()) {
                controller.playMessage(playing);
            }
        } else {
            message.forceSeekTo = progress;
            play.run();
        }
    }
}
