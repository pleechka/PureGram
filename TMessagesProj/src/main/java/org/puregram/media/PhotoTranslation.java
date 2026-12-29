package org.puregram.media;

import static org.puregram.core.PureStrings.get;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import org.puregram.messages.MessagesSettings;
import org.puregram.messages.Translation;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LanguageDetector;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;

import java.io.File;
import java.util.ArrayList;

public final class PhotoTranslation {

    private static final int SIDE = 2560;
    private static final int BLOCKS = 60;

    private final Activity activity;
    private final MessageObject message;
    private final FrameLayout container;
    private final Theme.ResourcesProvider resources;
    private final String language = LocaleController.getInstance().getCurrentLocale().getLanguage();
    private final AlertDialog progress;
    private boolean cancelled;

    private PhotoTranslation(Activity activity, MessageObject message, FrameLayout container, Theme.ResourcesProvider resources) {
        this.activity = activity;
        this.message = message;
        this.container = container;
        this.resources = resources;
        progress = new AlertDialog(activity, AlertDialog.ALERT_TYPE_SPINNER);
        progress.setCanCancel(true);
        progress.setOnCancelListener(d -> cancelled = true);
    }

    public static boolean available(MessageObject message, boolean noForwards) {
        return MessagesSettings.photoTranslation.get() && PhotoCopy.readable(message, noForwards);
    }

    public static void start(Activity activity, MessageObject message, FrameLayout container, Theme.ResourcesProvider resources) {
        if (activity == null || message == null) {
            return;
        }
        final PhotoTranslation translation = new PhotoTranslation(activity, message, container, resources);
        translation.progress.showDelayed(200);
        Utilities.globalQueue.postRunnable(() -> {
            final Bitmap bitmap = translation.load();
            AndroidUtilities.runOnUIThread(() -> translation.recognize(bitmap));
        });
    }

    private Bitmap load() {
        try {
            final File file = PhotoCopy.file(message);
            if (file == null) {
                return null;
            }
            final BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            options.inSampleSize = 1;
            while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > SIDE) {
                options.inSampleSize *= 2;
            }
            options.inJustDecodeBounds = false;
            final Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            final int rotation = AndroidUtilities.getImageOrientation(file).first;
            if (bitmap == null || rotation == 0) {
                return bitmap;
            }
            final Matrix matrix = new Matrix();
            matrix.postRotate(rotation);
            return Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    private void fail(String key) {
        progress.dismiss();
        if (!cancelled) {
            BulletinFactory.of(container, resources).createSimpleBulletin(R.raw.error, get(key)).show();
        }
    }

    private void recognize(Bitmap bitmap) {
        if (cancelled) {
            return;
        }
        if (bitmap == null) {
            fail("translation.photo.failed");
            return;
        }
        try {
            final TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            recognizer.process(InputImage.fromBitmap(bitmap, 0)).addOnSuccessListener(text -> {
                recognizer.close();
                recognized(bitmap, text);
            }).addOnFailureListener(e -> {
                recognizer.close();
                FileLog.e(e);
                fail("translation.photo.failed");
            });
        } catch (Throwable e) {
            FileLog.e(e);
            fail("translation.photo.failed");
        }
    }

    private void recognized(Bitmap bitmap, Text text) {
        final ArrayList<String> texts = new ArrayList<>();
        final ArrayList<Block> blocks = new ArrayList<>();
        final StringBuilder all = new StringBuilder();
        for (Text.TextBlock block : text.getTextBlocks()) {
            final String value = block.getText().replace('\n', ' ').trim();
            final Rect box = block.getBoundingBox();
            if (value.isEmpty() || box == null || blocks.size() == BLOCKS) {
                continue;
            }
            texts.add(value);
            all.append(value).append('\n');
            blocks.add(new Block(box, value, Math.max(1, block.getLines().size())));
        }
        if (blocks.isEmpty()) {
            fail("translation.photo.noText");
            return;
        }
        LanguageDetector.detectLanguage(all.toString(), detected -> AndroidUtilities.runOnUIThread(() -> {
            if (detected != null && detected.equals(language)) {
                fail("translation.photo.sameLanguage");
            } else {
                translate(bitmap, blocks, texts);
            }
        }), error -> AndroidUtilities.runOnUIThread(() -> translate(bitmap, blocks, texts)));
    }

    private void translate(Bitmap bitmap, ArrayList<Block> blocks, ArrayList<String> texts) {
        if (cancelled) {
            return;
        }
        Translation.translateAll(message.currentAccount, texts, language, result -> {
            if (result == null) {
                fail("translation.photo.failed");
                return;
            }
            for (int i = 0; i < blocks.size(); i++) {
                if (result.get(i) != null) {
                    blocks.get(i).text = result.get(i);
                }
            }
            progress.dismiss();
            if (!cancelled && !activity.isFinishing()) {
                show(bitmap, blocks);
            }
        });
    }

    private void show(Bitmap bitmap, ArrayList<Block> blocks) {
        try {
            final Dialog dialog = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar);
            final Overlay view = new Overlay(activity, bitmap, blocks);
            view.setOnClickListener(v -> dialog.dismiss());
            dialog.setContentView(view, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            dialog.show();
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static final class Block {
        final Rect box;
        final int lines;
        String text;
        StaticLayout layout;
        final RectF frame = new RectF();

        Block(Rect box, String text, int lines) {
            this.box = box;
            this.text = text;
            this.lines = lines;
        }

        void measure(float scale, float x, float y) {
            frame.set(x + box.left * scale, y + box.top * scale, x + box.right * scale, y + box.bottom * scale);
            frame.inset(-dp(3), -dp(2));
            final int width = Math.max(1, (int) frame.width() - dp(4));
            float size = Math.max(dp(8), frame.height() / lines * .8f);
            while (true) {
                final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
                paint.setColor(Color.BLACK);
                paint.setTextSize(size);
                layout = new StaticLayout(text, paint, width, Layout.Alignment.ALIGN_NORMAL, 1f, 0, false);
                if (layout.getHeight() <= frame.height() || size <= dp(6)) {
                    break;
                }
                size = Math.max(dp(6), size * .92f);
            }
            if (layout.getHeight() > frame.height()) {
                frame.bottom = frame.top + layout.getHeight();
            }
        }
    }

    private static final class Overlay extends View {

        private final Bitmap bitmap;
        private final ArrayList<Block> blocks;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF target = new RectF();

        Overlay(Context context, Bitmap bitmap, ArrayList<Block> blocks) {
            super(context);
            this.bitmap = bitmap;
            this.blocks = blocks;
            background.setColor(0xE8FFFFFF);
            setBackgroundColor(Color.BLACK);
        }

        @Override
        protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            super.onSizeChanged(width, height, oldWidth, oldHeight);
            if (width == 0 || height == 0) {
                return;
            }
            final float scale = Math.min(width / (float) bitmap.getWidth(), height / (float) bitmap.getHeight());
            final float x = (width - bitmap.getWidth() * scale) / 2f;
            final float y = (height - bitmap.getHeight() * scale) / 2f;
            target.set(x, y, x + bitmap.getWidth() * scale, y + bitmap.getHeight() * scale);
            for (Block block : blocks) {
                block.measure(scale, x, y);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawBitmap(bitmap, null, target, paint);
            for (Block block : blocks) {
                if (block.layout == null) {
                    continue;
                }
                canvas.drawRoundRect(block.frame, dp(3), dp(3), background);
                canvas.save();
                canvas.translate(block.frame.left + dp(2), block.frame.top + Math.max(0, (block.frame.height() - block.layout.getHeight()) / 2f));
                block.layout.draw(canvas);
                canvas.restore();
            }
        }
    }
}
