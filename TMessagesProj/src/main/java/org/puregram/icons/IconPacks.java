package org.puregram.icons;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Application;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.NinePatchDrawable;
import android.text.TextUtils;
import android.util.SparseArray;

import org.puregram.core.Setting;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.ui.LaunchActivity;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class IconPacks {

    static final Setting.Str enabled = new Setting.Str("interface.iconPacks", "", false);

    static {
        enabled.exported = false;
    }

    private static final Set<String> SKIPPED = new HashSet<>(Arrays.asList(("blockpanel camera_btn cancel_big chats_archive_arrow chats_archive_box chats_archive_muted chats_archive_pin chats_widget_preview circle circle_big "
        + "clone contacts_widget_preview dice dino_pic equals etg_splash ev_minus ev_plus fast_scroll_empty field_carret_empty filled_chatlink_large finalize greydivider greydivider_bottom greydivider_top groups_limit1 ic_ab_new "
        + "ic_ab_reply_2 ic_chatlist_add_2 ic_foreground ic_foreground_monet ic_launcher_dr ic_player ic_reply_icon icon_background_clip icon_background_clip_round icon_plane icplaceholder large_ads_info large_away large_greeting "
        + "large_log_actions large_monetize large_quickreplies list_selector_ex livepin load_big location_empty login_arrow1 login_phone1 logo_middle map_pin3 map_pin_photo msg_media_gallery music_empty newmsg_divider no_passport "
        + "no_password nophotos notify paint_elliptical_brush paint_neon_brush paint_radial_brush phone_activate photo_placeholder_in photo_tooltip2 photoview_placeholder places_btn screencast_big screencast_big_remix screencast_solar "
        + "scrollbar_vertical_thumb scrollbar_vertical_thumb_inset smiles_info smiles_popup sms_bubble sms_devices stats_tooltip sticker story_camera system theme_preview_image ton transparent vd_flip venue_tooltip videopreview wait widgets_light_badgebg").split(" ")));

    static final class Picture {
        final Bitmap bitmap;
        final boolean colored;

        Picture(Bitmap bitmap, boolean colored) {
            this.bitmap = bitmap;
            this.colored = colored;
        }
    }

    private static final Object NONE = new Object();
    private static final SparseArray<Object> cache = new SparseArray<>();
    private static volatile Map<String, File> files = Collections.emptyMap();
    private static IconResources application;
    private static IconResources activity;

    private IconPacks() {
    }

    public static void start() {
        enabled.get();
    }

    static List<String> order() {
        final ArrayList<String> result = new ArrayList<>();
        for (String id : enabled.get().split(",")) {
            if (!id.isEmpty() && !result.contains(id)) {
                result.add(id);
            }
        }
        return result;
    }

    static void setOrder(List<String> ids) {
        enabled.set(TextUtils.join(",", ids));
        apply();
    }

    public static void load() {
        final List<String> ids = order();
        final HashMap<String, File> result = new HashMap<>();
        for (int i = ids.size() - 1; i >= 0; i--) {
            final IconPack pack = IconPack.read(new File(IconPack.root(), ids.get(i)));
            if (pack == null) {
                continue;
            }
            for (String name : pack.icons.keySet()) {
                final File file = pack.file(name);
                if (file != null && !SKIPPED.contains(name)) {
                    result.put(name, file);
                }
            }
        }
        synchronized (cache) {
            cache.clear();
        }
        files = result;
        onConfiguration();
    }

    static void apply() {
        load();
        if (LaunchActivity.instance != null) {
            LaunchActivity.instance.rebuildAllFragments(false);
        }
    }

    public static void onConfiguration() {
        application = null;
        activity = null;
    }

    public static Resources wrap(Context context, Resources base) {
        if (files.isEmpty() || base == null) {
            return base;
        }
        final boolean global = context instanceof Application;
        IconResources own = global ? application : activity;
        if (own == null || own.base != base || own.getAssets() != base.getAssets()) {
            own = new IconResources(base);
            if (global) {
                application = own;
            } else {
                activity = own;
            }
        }
        return own;
    }

    static Resources stock(Resources resources) {
        return resources instanceof IconResources ? ((IconResources) resources).base : resources;
    }

    static Drawable replace(Resources resources, int id, Drawable original) {
        if (original == null || original instanceof NinePatchDrawable) {
            return null;
        }
        Object picture;
        synchronized (cache) {
            picture = cache.get(id);
        }
        if (picture == null) {
            picture = find(resources, id, original);
            synchronized (cache) {
                cache.put(id, picture == null ? NONE : picture);
            }
        }
        return picture instanceof Picture ? new IconDrawable(resources, (Picture) picture) : null;
    }

    private static Picture find(Resources resources, int id, Drawable original) {
        final File file;
        try {
            file = "drawable".equals(resources.getResourceTypeName(id)) ? files.get(resources.getResourceEntryName(id)) : null;
        } catch (Resources.NotFoundException e) {
            return null;
        }
        final int width = original.getIntrinsicWidth();
        final int height = original.getIntrinsicHeight();
        if (file == null || width <= 0 || height <= 0 || width > 1024 || height > 1024) {
            return null;
        }
        return picture(file, width, height, color(original, width, height));
    }

    public static Drawable icon(String name, int size) {
        final File file = files.get(name);
        final Picture picture = file == null ? null : picture(file, dp(size), dp(size), Color.WHITE);
        return picture == null ? null : new IconDrawable(ApplicationLoader.applicationContext.getResources(), picture);
    }

    static Drawable preview(IconPack pack, String name, int size) {
        final File file = pack.file(name);
        if (file != null) {
            final Picture picture = picture(file, dp(size), dp(size), Color.WHITE);
            if (picture != null) {
                return new IconDrawable(ApplicationLoader.applicationContext.getResources(), picture);
            }
        }
        final Resources resources = stock(ApplicationLoader.applicationContext.getResources());
        final int id = resources.getIdentifier(name, "drawable", ApplicationLoader.applicationContext.getPackageName());
        try {
            return id == 0 ? null : resources.getDrawable(id, null).mutate();
        } catch (Exception e) {
            return null;
        }
    }

    static boolean exists(String name) {
        return name.startsWith("tabs_") || stock(ApplicationLoader.applicationContext.getResources()).getIdentifier(name, "drawable", ApplicationLoader.applicationContext.getPackageName()) != 0;
    }

    static Bitmap decode(File file, int side) {
        final BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), options);
        if (options.outWidth <= 0 || options.outHeight <= 0) {
            return null;
        }
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= side) {
            options.inSampleSize *= 2;
        }
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(file.getPath(), options);
    }

    private static Picture picture(File file, int width, int height, int color) {
        try {
            final Bitmap source = decode(file, Math.max(width, height));
            if (source == null) {
                return null;
            }
            final float scale = Math.min(width / (float) source.getWidth(), height / (float) source.getHeight());
            final float w = source.getWidth() * scale;
            final float h = source.getHeight() * scale;
            final RectF place = new RectF((width - w) / 2f, (height - h) / 2f, (width + w) / 2f, (height + h) / 2f);
            final boolean colored = isColored(source);
            final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            if (!colored) {
                paint.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
            }
            final Bitmap result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            new Canvas(result).drawBitmap(source, null, place, paint);
            source.recycle();
            return new Picture(result, colored);
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    private static boolean isColored(Bitmap bitmap) {
        final int step = Math.max(1, Math.max(bitmap.getWidth(), bitmap.getHeight()) / 48);
        int darkest = 255;
        int lightest = 0;
        for (int y = 0; y < bitmap.getHeight(); y += step) {
            for (int x = 0; x < bitmap.getWidth(); x += step) {
                final int pixel = bitmap.getPixel(x, y);
                if (Color.alpha(pixel) < 128) {
                    continue;
                }
                final int max = Math.max(Color.red(pixel), Math.max(Color.green(pixel), Color.blue(pixel)));
                final int min = Math.min(Color.red(pixel), Math.min(Color.green(pixel), Color.blue(pixel)));
                darkest = Math.min(darkest, max);
                lightest = Math.max(lightest, max);
                if (max - min > 40 || lightest - darkest > 70) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int color(Drawable original, int width, int height) {
        final Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        final Drawable copy = original.getConstantState() != null ? original.getConstantState().newDrawable().mutate() : original;
        copy.setBounds(0, 0, width, height);
        copy.draw(new Canvas(bitmap));
        long red = 0;
        long green = 0;
        long blue = 0;
        int count = 0;
        final int step = Math.max(1, Math.max(width, height) / 48);
        for (int y = 0; y < height; y += step) {
            for (int x = 0; x < width; x += step) {
                final int pixel = bitmap.getPixel(x, y);
                if (Color.alpha(pixel) >= 160) {
                    red += Color.red(pixel);
                    green += Color.green(pixel);
                    blue += Color.blue(pixel);
                    count++;
                }
            }
        }
        bitmap.recycle();
        return count == 0 ? Color.WHITE : Color.rgb((int) (red / count), (int) (green / count), (int) (blue / count));
    }

    static void changed(String id) {
        AndroidUtilities.runOnUIThread(() -> {
            if (order().contains(id)) {
                apply();
            }
        });
    }
}
