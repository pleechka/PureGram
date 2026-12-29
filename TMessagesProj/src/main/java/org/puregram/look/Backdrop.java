package org.puregram.look;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.net.Uri;
import android.view.View;

import org.puregram.core.Setting;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedFileDrawable;
import org.telegram.ui.Components.AnimatedFileNative;
import org.telegram.ui.Components.SnowflakesEffect;
import org.telegram.ui.Components.voip.AnimatedFileInfo;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

public final class Backdrop {

    private static int version = 1;

    private final View view;
    private final boolean profile;
    private ImageReceiver receiver;
    private int loaded;
    private boolean attached;

    public Backdrop(View view, boolean profile) {
        this.view = view;
        this.profile = profile;
    }

    static void reload() {
        version++;
    }

    static File file(boolean profile) {
        final String name = (profile ? LookSettings.profileBackgroundFile : LookSettings.chatBackgroundFile).get();
        final File file = name.isEmpty() ? null : new File(new File(ApplicationLoader.applicationContext.getFilesDir(), "puregram_media"), name);
        return file != null && file.exists() ? file : null;
    }

    static boolean save(Uri uri, boolean profile) {
        final File folder = new File(ApplicationLoader.applicationContext.getFilesDir(), "puregram_media");
        folder.mkdirs();
        final String type = ApplicationLoader.applicationContext.getContentResolver().getType(uri);
        final File file = new File(folder, (profile ? "profile_" : "chat_") + System.currentTimeMillis() + (type != null && type.contains("gif") ? ".gif" : ".mp4"));
        try (InputStream in = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(file)) {
            final byte[] buffer = new byte[65536];
            int count;
            long total = 0;
            while ((count = in.read(buffer)) > 0) {
                total += count;
                if (total > 100 * 1024 * 1024) {
                    throw new java.io.IOException("too large");
                }
                out.write(buffer, 0, count);
            }
        } catch (Exception e) {
            file.delete();
            return false;
        }
        final int[] info = new int[AnimatedFileInfo.PARAM_NUM_COUNT];
        AnimatedFileNative.getVideoInfo(file.getAbsolutePath(), info, 0);
        if (info[AnimatedFileInfo.PARAM_NUM_WIDTH] <= 0 || info[AnimatedFileInfo.PARAM_NUM_HEIGHT] <= 0) {
            file.delete();
            return false;
        }
        AndroidUtilities.runOnUIThread(() -> {
            final File old = file(profile);
            (profile ? LookSettings.profileBackgroundFile : LookSettings.chatBackgroundFile).set(file.getName());
            (profile ? LookSettings.profileBackground : LookSettings.chatBackground).set(true);
            if (old != null) {
                old.delete();
            }
        });
        return true;
    }

    static void remove(boolean profile) {
        final File old = file(profile);
        (profile ? LookSettings.profileBackground : LookSettings.chatBackground).set(false);
        (profile ? LookSettings.profileBackgroundFile : LookSettings.chatBackgroundFile).set("");
        if (old != null) {
            old.delete();
        }
    }

    public void draw(Canvas canvas, int width, int height) {
        if (loaded != version) {
            load();
        }
        if (receiver == null || width <= 0 || height <= 0) {
            return;
        }
        final Setting.Int opacity = profile ? LookSettings.profileBackgroundOpacity : LookSettings.chatBackgroundOpacity;
        receiver.setImageCoords(0, 0, width, height);
        receiver.setAlpha(Math.max(5, Math.min(100, opacity.get())) / 100f);
        receiver.draw(canvas);
    }

    private void load() {
        loaded = version;
        final File file = (profile ? LookSettings.profileBackground : LookSettings.chatBackground).get() ? file(profile) : null;
        if (receiver != null) {
            if (attached) {
                receiver.onDetachedFromWindow();
            }
            receiver.clearImage();
            receiver = null;
        }
        if (file == null) {
            return;
        }
        receiver = new ImageReceiver(view);
        receiver.setAllowStartAnimation(true);
        receiver.setAutoRepeat(1);
        if (attached) {
            receiver.onAttachedToWindow();
        }
        receiver.setImageBitmap(new AnimatedFileDrawable(file, true, 0, 0, null, null, null, 0, UserConfig.selectedAccount, false, null));
    }

    public void attach() {
        attached = true;
        if (receiver != null) {
            receiver.onAttachedToWindow();
        }
    }

    public void detach() {
        attached = false;
        if (receiver != null) {
            receiver.onDetachedFromWindow();
        }
    }

    private static boolean isSnow() {
        return LookSettings.snow.get() && !"lightning".equals(LookSettings.snowStyle.get());
    }

    public static boolean snowInChats() {
        return isSnow() && !LookSettings.snowNotInChats.get();
    }

    public static float density() {
        return LookSettings.snow.get() ? Math.max(10, Math.min(100, LookSettings.snowIntensity.get())) / 100f : 1f;
    }

    public static boolean lightningInChats() {
        return LookSettings.snow.get() && !isSnow() && !LookSettings.snowNotInChats.get();
    }

    public static final class Lightning {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private long started;
        private long next;

        public Lightning() {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        public void draw(View parent, Canvas canvas) {
            if (!LiteMode.isEnabled(LiteMode.FLAG_CHAT_BACKGROUND)) {
                return;
            }
            final long now = System.currentTimeMillis();
            if (now >= next) {
                started = now;
                next = now + 700 + (long) (Utilities.random.nextInt(2500) / density());
                path.rewind();
                float x = parent.getWidth() * (0.1f + 0.8f * Utilities.random.nextFloat());
                float y = 0;
                final float bottom = parent.getHeight() * (0.5f + 0.5f * Utilities.random.nextFloat());
                path.moveTo(x, y);
                while (y < bottom) {
                    x += AndroidUtilities.dp(Utilities.random.nextInt(37) - 18);
                    y += AndroidUtilities.dp(8 + Utilities.random.nextInt(18));
                    path.lineTo(x, y);
                }
            }
            final float age = (now - started) / 450f;
            if (age < 1f) {
                final float alpha = age < 0.15f ? 1f : age < 0.3f ? 0.3f : 1f - age;
                paint.setColor(Color.argb((int) (70 * alpha), 150, 180, 255));
                paint.setStrokeWidth(AndroidUtilities.dp(7));
                canvas.drawPath(path, paint);
                paint.setColor(Color.argb((int) (230 * alpha), 235, 242, 255));
                paint.setStrokeWidth(AndroidUtilities.dp(1.6f));
                canvas.drawPath(path, paint);
                parent.postInvalidateOnAnimation();
            } else {
                parent.postInvalidateDelayed(Math.max(16, next - now));
            }
        }
    }

    public static final class SnowView extends View {
        private SnowflakesEffect snow;
        private Lightning lightning;

        public SnowView(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }

        public void update() {
            setVisibility(LookSettings.snow.get() ? VISIBLE : GONE);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), AndroidUtilities.statusBarHeight + ActionBar.getCurrentActionBarHeight() + AndroidUtilities.dp(48));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (!LookSettings.snow.get() || !LiteMode.isEnabled(LiteMode.FLAG_CHAT_BACKGROUND)) {
                return;
            }
            if (isSnow()) {
                if (snow == null) {
                    snow = new SnowflakesEffect(0);
                    snow.setColorKey(Theme.key_actionBarDefaultTitle);
                }
                snow.pureDensity = density();
                snow.onDraw(this, canvas);
            } else {
                if (lightning == null) {
                    lightning = new Lightning();
                }
                lightning.draw(this, canvas);
            }
        }
    }

    public static final class EdgesView extends View {
        private final boolean chat;
        private final Theme.ResourcesProvider resources;
        private final Paint top = new Paint();
        private final Paint bottom = new Paint();
        private int color;
        private int size;
        private int height;

        public EdgesView(Context context, boolean chat, Theme.ResourcesProvider resources) {
            super(context);
            this.chat = chat;
            this.resources = resources;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }

        public void update() {
            setVisibility("gradient".equals(LookSettings.edges.get()) && (chat || !LookSettings.edgesNotInList.get()) ? VISIBLE : GONE);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final int chosen = LookSettings.color(LookSettings.edgesColor);
            final int base = chosen != 0 ? chosen : Theme.getColor(chat ? Theme.key_actionBarDefault : Theme.key_windowBackgroundWhite, resources);
            final int now = Color.argb(255 * Math.max(0, Math.min(100, LookSettings.edgesIntensity.get())) / 100, Color.red(base), Color.green(base), Color.blue(base));
            final int length = AndroidUtilities.dp(Math.max(8, Math.min(160, LookSettings.edgesSize.get()))) + ActionBar.getCurrentActionBarHeight();
            if (now != color || length != size || height != getHeight()) {
                color = now;
                size = length;
                height = getHeight();
                final int clear = now & 0xffffff;
                top.setShader(new LinearGradient(0, 0, 0, size + AndroidUtilities.statusBarHeight, now, clear, Shader.TileMode.CLAMP));
                bottom.setShader(new LinearGradient(0, height, 0, height - size, now, clear, Shader.TileMode.CLAMP));
            }
            canvas.drawRect(0, 0, getWidth(), size + AndroidUtilities.statusBarHeight, top);
            canvas.drawRect(0, height - size, getWidth(), height, bottom);
        }
    }
}
