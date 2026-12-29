package org.puregram.camera;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.text.TextPaint;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

import org.puregram.core.Setting;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

public final class MaskChips extends HorizontalScrollView {

    private final int account;
    private final LinearLayout list;
    private final Setting.Observer observer = setting -> refresh();
    private int count = -1;

    public MaskChips(Context context, int account) {
        super(context);
        this.account = account;
        setHorizontalScrollBarEnabled(false);
        setBackground(Theme.createRoundRectDrawable(dp(18), 0x73000000));
        setClipToOutline(true);
        list = new LinearLayout(context);
        list.setPadding(dp(8), dp(8), dp(8), dp(8));
        addView(list);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Setting.observe(observer);
        fill();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        Setting.unobserve(observer);
    }

    private void refresh() {
        for (int i = 0; i < list.getChildCount(); i++) {
            list.getChildAt(i).invalidate();
        }
    }

    public void fill() {
        final java.util.List<Mask> own = MaskStore.list();
        if (count == own.size()) {
            refresh();
            return;
        }
        count = own.size();
        list.removeAllViews();
        add("", "✕", null);
        for (String id : Mask.BUILT_IN) {
            add("builtin:" + id, Mask.glyph(id), null);
        }
        for (Mask mask : own) {
            final String title = mask.title();
            add("user:" + mask.id, title.isEmpty() ? "?" : title.substring(0, title.offsetByCodePoints(0, 1)).toUpperCase(), MaskStore.decode(MaskStore.preview(mask.id), 144));
        }
    }

    private void add(String selection, String glyph, Bitmap image) {
        final Chip chip = new Chip(getContext(), selection, glyph, image);
        chip.setContentDescription(Masks.title(selection));
        chip.setOnClickListener(v -> Masks.select(account, selection));
        list.addView(chip, LayoutHelper.createLinear(48, 48, 0, 0, 8, 0));
    }

    private final class Chip extends View {
        private final String selection;
        private final String glyph;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);

        Chip(Context context, String selection, String glyph, Bitmap image) {
            super(context);
            this.selection = selection;
            this.glyph = image == null ? glyph : null;
            fill.setColor(0x26FFFFFF);
            if (image != null) {
                fill.setColor(0xFFFFFFFF);
                final BitmapShader shader = new BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                final float scale = dp(48) / (float) Math.min(image.getWidth(), image.getHeight());
                final Matrix matrix = new Matrix();
                matrix.setScale(scale, scale);
                matrix.postTranslate((dp(48) - image.getWidth() * scale) / 2, (dp(48) - image.getHeight() * scale) / 2);
                shader.setLocalMatrix(matrix);
                fill.setShader(shader);
            }
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(dp(2));
            ring.setColor(0xFF2F9BFF);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(dp(24));
            text.setColor(0xFFFFFFFF);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            final float center = getWidth() / 2f;
            canvas.drawCircle(center, center, center - dp(2), fill);
            if (glyph != null) {
                canvas.drawText(glyph, center, center - (text.ascent() + text.descent()) / 2, text);
            }
            if (Masks.selection(account).equals(selection)) {
                canvas.drawCircle(center, center, center - dp(1), ring);
            }
        }
    }
}
