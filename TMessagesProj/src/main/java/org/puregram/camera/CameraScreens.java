package org.puregram.camera;

import static org.puregram.core.PureStrings.get;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.net.Uri;
import android.widget.ImageView;

import org.puregram.core.Setting;
import org.puregram.ui.Prompt;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.puregram.voice.VoicePresets;
import org.telegram.messenger.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class CameraScreens {

    private CameraScreens() {
    }

    private static String number(double value) {
        final String text = String.format(Locale.US, "%.1f", value);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }

    private static CharSequence percent(double value) {
        return get("cameraMasks.watermark.percent", "value", Math.round(value));
    }

    private static String[] titles(String prefix, String... values) {
        final String[] result = new String[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = get(prefix + Character.toUpperCase(values[i].charAt(0)) + values[i].substring(1));
        }
        return result;
    }

    private static CharSequence bitrate(double value) {
        if (value < 500) {
            return get("cameraMasks.round.asTelegram");
        }
        final double limit = RoundConfig.limit();
        return value > limit ? get("cameraMasks.round.bitrateLimited", "value", number(limit / 1000)) : get("cameraMasks.round.bitrateValue", "value", number(value / 1000));
    }

    private static void text(PureScreen screen, Rows rows, Setting.Str setting, int length) {
        final String value = setting.get();
        rows.action(get("cameraMasks.watermark.text"), null, () -> Prompt.show(screen, get("cameraMasks.watermark.textPrompt"), null, get("cameraMasks.watermark.placeholder"), value, length, false, text -> setting.set(text.trim())))
            .value(value.isEmpty() ? get("cameraMasks.watermark.noText") : value);
    }

    private static void style(Rows rows, Setting.Str font, Setting.Num size, Setting.Num opacity, Setting.Str color) {
        rows.choice(font, get("cameraMasks.watermark.font"), null, WatermarkImage.FONTS, titles("cameraMasks.watermark.font", WatermarkImage.FONTS));
        rows.choice(color, get("cameraMasks.watermark.color"), null, WatermarkImage.COLORS, titles("cameraMasks.watermark.color", WatermarkImage.COLORS));
        rows.slider(size, get("cameraMasks.watermark.size"), 2, 12, 1, CameraScreens::percent);
        rows.slider(opacity, get("cameraMasks.watermark.opacity"), 10, 100, 5, CameraScreens::percent);
    }

    public static class Main extends PureScreen {
        private ImageView photo;
        private String photoKey;

        @Override
        public CharSequence getTitle() {
            return get("menu.tab.media.cameraVideoMessages");
        }

        @Override
        public void build(Rows rows) {
            rows.toggle(CameraSettings.masks, get("cameraMasks.masks.enabled"), get("cameraMasks.masks.enabledInfo")).keywords(get("cameraMasks.masks.keywords"));
            rows.link(get("cameraMasks.masks.title"), get("android.cameraMasks.chooseInfo"), Library::new).value(Masks.title(CameraSettings.selection.get())).keywords(get("cameraMasks.masks.keywords"));
            final int own = MaskStore.list().size();
            rows.link(get("cameraMasks.studio.title"), get("cameraMasks.studio.info"), MaskStudio.Home::new).value(own == 0 ? get("cameraMasks.studio.sandbox") : String.valueOf(own)).keywords(get("cameraMasks.studio.keywords"));
            rows.gap();

            rows.header(get("cameraMasks.round.section.quality"));
            rows.choice(CameraSettings.resolution, get("cameraMasks.round.resolution"), null, new String[]{"standard", "400", "512", "640"}, new String[]{get("cameraMasks.round.asTelegram"), side(400), side(512), side(640)}).keywords(get("android.cameraMasks.qualityKeywords"));
            rows.slider(CameraSettings.bitrate, get("cameraMasks.round.bitrate"), 0, 4000, 500, CameraScreens::bitrate);
            rows.choice(CameraSettings.codec, get("cameraMasks.round.codec"), get("android.cameraMasks.codecInfo"), new String[]{"h264", "hevc"}, new String[]{get("cameraMasks.round.codecH264"), get("cameraMasks.round.codecHevc")});
            rows.choice(CameraSettings.frameRate, get("cameraMasks.round.frameRate"), get("cameraMasks.round.frameRateInfo"), new String[]{"30", "60"}, new String[]{get("cameraMasks.round.fps", "fps", 30), get("cameraMasks.round.fps", "fps", 60)});
            final String[] modes = {"standard", "off", "cinematic"};
            rows.choice(CameraSettings.stabilization, get("cameraMasks.round.stabilization"), null, modes, titles("cameraMasks.round.stabilization", modes));
            rows.footer(get("android.cameraMasks.qualityFooter"));

            rows.header(get("cameraMasks.round.section.camera"));
            rows.toggle(CameraSettings.rearCamera, get("cameraMasks.round.rearCamera"), get("cameraMasks.round.rearCameraInfo"));
            final String[] zooms = {"one", "two", "last"};
            rows.choice(CameraSettings.startZoom, get("cameraMasks.round.startZoom"), null, zooms, titles("cameraMasks.round.zoom", zooms));
            rows.toggle(CameraSettings.rememberZoom, get("cameraMasks.round.rememberZoom"), get("cameraMasks.round.rememberZoomInfo"));
            rows.toggle(CameraSettings.zoomSlider, get("cameraMasks.round.zoomSlider"), get("cameraMasks.round.zoomSliderInfo"));
            rows.toggle(CameraSettings.rearHalfZoom, get("cameraMasks.round.rearHalfZoom"), get("cameraMasks.round.rearHalfZoomInfo"));
            rows.footer(get("android.cameraMasks.cameraFooter"));

            rows.header(get("cameraMasks.round.section.recording"));
            rows.toggle(CameraSettings.countdown, get("cameraMasks.round.countdown"), get("cameraMasks.round.countdownInfo"));
            rows.toggle(CameraSettings.viewOnce, get("cameraMasks.round.viewOnce"), get("cameraMasks.round.viewOnceInfo"));
            rows.toggle(CameraSettings.sendAsVideo, get("cameraMasks.round.sendAsVideo"), get("cameraMasks.round.sendAsVideoInfo"));
            rows.toggle(CameraSettings.saveToGallery, get("cameraMasks.round.saveToGallery"), get("android.cameraMasks.saveToGalleryInfo"));
            rows.gap();

            rows.header(get("cameraMasks.round.section.sound"));
            rows.choice(CameraSettings.microphone, get("cameraMasks.round.microphone"), null, new String[]{"default", "videoRecording", "voiceChat"}, new String[]{get("cameraMasks.round.asTelegram"), get("cameraMasks.round.microphoneVideo"), get("cameraMasks.round.microphoneVoice")});
            rows.toggle(CameraSettings.normalize, get("cameraMasks.round.normalize"), get("cameraMasks.round.normalizeInfo"));
            rows.toggle(CameraSettings.mute, get("cameraMasks.round.mute"), get("cameraMasks.round.muteInfo"));
            rows.footer(get("cameraMasks.round.soundFooter"));

            rows.header(get("cameraMasks.round.section.watermark"));
            rows.toggle(CameraSettings.watermark, get("cameraMasks.round.watermark"), null).keywords(get("cameraMasks.watermark.keywords"));
            if (CameraSettings.watermark.get()) {
                text(this, rows, CameraSettings.watermarkText, WatermarkImage.ROUND_LENGTH);
                rows.choice(CameraSettings.watermarkPosition, get("cameraMasks.watermark.position"), null, WatermarkImage.ROUND_PLACES, titles("cameraMasks.watermark.position", WatermarkImage.ROUND_PLACES));
                style(rows, CameraSettings.watermarkFont, CameraSettings.watermarkSize, CameraSettings.watermarkOpacity, CameraSettings.watermarkColor);
            }
            rows.footer(get("cameraMasks.round.watermarkFooter"));

            rows.header(get("cameraMasks.photo.section"));
            rows.toggle(CameraSettings.photoMark, get("cameraMasks.photo.enabled"), get("cameraMasks.photo.enabledInfo")).keywords(get("cameraMasks.watermark.keywords"));
            if (CameraSettings.photoMark.get()) {
                addPhoto(rows);
                text(this, rows, CameraSettings.photoText, WatermarkImage.PHOTO_LENGTH);
                rows.toggle(CameraSettings.photoTiled, get("cameraMasks.photo.tiled"), null);
                if (!CameraSettings.photoTiled.get()) {
                    final String[] names = new String[WatermarkImage.PHOTO_PLACES.length];
                    for (int i = 0; i < names.length; i++) {
                        final String place = WatermarkImage.PHOTO_PLACES[i];
                        names[i] = get(place.equals("center") ? "cameraMasks.watermark.positionCenter" : "cameraMasks.photo." + place);
                    }
                    rows.choice(CameraSettings.photoPosition, get("cameraMasks.watermark.position"), null, WatermarkImage.PHOTO_PLACES, names);
                }
                style(rows, CameraSettings.photoFont, CameraSettings.photoSize, CameraSettings.photoOpacity, CameraSettings.photoColor);
            }
            rows.footer(get("cameraMasks.photo.footer"));

            rows.header(get("cameraMasks.round.section.gallery"));
            rows.toggle(CameraSettings.galleryAsRound, get("cameraMasks.round.galleryAsRound"), get("cameraMasks.round.galleryAsRoundInfo"));
            rows.toggle(CameraSettings.galleryMenuItem, get("cameraMasks.round.galleryMenuItem"), get("cameraMasks.round.galleryMenuItemInfo"));
            rows.toggle(CameraSettings.hideCamera, get("cameraMasks.gallery.hideCamera"), get("cameraMasks.gallery.hideCameraInfo"));
            rows.toggle(CameraSettings.noLivePreview, get("cameraMasks.gallery.noLivePreview"), get("cameraMasks.gallery.noLivePreviewInfo")).enabled(!CameraSettings.hideCamera.get());
            rows.footer(get("cameraMasks.round.galleryFooter"));

            rows.action(get("cameraMasks.round.reset"), null, () -> confirm(get("cameraMasks.round.resetTitle"), get("cameraMasks.round.resetText"), get("cameraMasks.round.resetConfirm"), true, () -> {
                for (Setting<?> setting : CameraSettings.ROUND) {
                    setting.reset(currentAccount);
                }
            })).red();
        }

        private static String side(int side) {
            return get("cameraMasks.round.side", "side", side);
        }

        private void addPhoto(Rows rows) {
            final Context context = getParentActivity();
            if (context == null || WatermarkImage.photo() == null) {
                return;
            }
            if (photo == null) {
                photo = new ImageView(context) {
                    @Override
                    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec) * 9 / 16, MeasureSpec.EXACTLY));
                    }
                };
                photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
                photo.setPadding(dp(16), dp(12), dp(16), dp(12));
            }
            final String key = WatermarkImage.photoKey();
            if (!key.equals(photoKey)) {
                photoKey = key;
                final Bitmap sample = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888);
                final Paint paint = new Paint();
                paint.setShader(new LinearGradient(0, 0, 1280, 720, new int[]{0xFF2C5E8C, 0xFF7FA7B8, 0xFFE8B878}, null, Shader.TileMode.CLAMP));
                new Canvas(sample).drawPaint(paint);
                photo.setImageBitmap(WatermarkImage.onPhoto(sample));
            }
            rows.view(photo);
        }
    }

    public static class Library extends PureScreen {
        final boolean anonymous;

        public Library() {
            this(false);
        }

        Library(boolean anonymous) {
            this.anonymous = anonymous;
        }

        @Override
        public CharSequence getTitle() {
            return get(anonymous ? "cameraMasks.anonymous.mask" : "cameraMasks.masks.title");
        }

        private void row(Rows rows, String selection, String title, Runnable hold) {
            final Setting.Str setting = anonymous ? CameraSettings.anonymousMask : CameraSettings.selection;
            rows.check(setting.get().equals(selection), title, null, () -> {
                setting.set(selection);
                if (!anonymous && !selection.isEmpty() && !CameraSettings.masks.get()) {
                    CameraSettings.masks.set(true);
                }
            }).longAction(hold);
        }

        @Override
        public void build(Rows rows) {
            rows.header(get("cameraMasks.masks.builtInSection"));
            if (!anonymous) {
                row(rows, "", get("cameraMasks.masks.none"), null);
            }
            for (String id : Mask.BUILT_IN) {
                row(rows, "builtin:" + id, Mask.glyph(id) + "  " + get("cameraMasks.builtIn." + id), null);
            }
            rows.gap();
            rows.header(get("cameraMasks.masks.ownSection"));
            for (Mask mask : MaskStore.list()) {
                row(rows, "user:" + mask.id, mask.title(), () -> presentFragment(new MaskStudio.Editor(mask.id)));
            }
            rows.action(get("cameraMasks.studio.create"), null, () -> MaskStudio.askCreate(this)).icon(R.drawable.msg_add);
            rows.footer(get("android.cameraMasks.libraryFooter"));
        }
    }

    public static class Anonymous extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("menu.tab.privacy.anonymousMode");
        }

        @Override
        public void build(Rows rows) {
            rows.toggle(CameraSettings.anonymous, get("cameraMasks.anonymous.toggle"), get("cameraMasks.anonymous.toggleInfo")).keywords(get("cameraMasks.anonymous.keywords"));
            rows.gap();
            rows.link(get("cameraMasks.anonymous.mask"), null, () -> new Library(true)).value(Masks.title(CameraSettings.anonymousMask.get()));
            final String[] names = new String[VoicePresets.ALL.length];
            for (int i = 0; i < names.length; i++) {
                names[i] = VoicePresets.title(VoicePresets.ALL[i]);
            }
            rows.choice(CameraSettings.anonymousVoice, get("cameraMasks.anonymous.voice"), null, VoicePresets.ALL, names);
            rows.gap();
        }
    }

    public static void buildCalls(PureScreen screen, Rows rows) {
        rows.header(get("cameraMasks.calls.section"));
        rows.toggle(CameraSettings.masksInCalls, get("cameraMasks.calls.masks"), get("cameraMasks.calls.masksInfo")).keywords(get("cameraMasks.masks.keywords"));
        rows.toggle(CameraSettings.virtualCamera, get("cameraMasks.virtualCamera.enabled"), get("cameraMasks.virtualCamera.enabledInfo")).keywords(get("cameraMasks.virtualCamera.keywords"));
        rows.toggle(CameraSettings.virtualLoop, get("cameraMasks.virtualCamera.loop"), null);
        final String selected = CameraSettings.virtualItem.get();
        String title = get("cameraMasks.virtualCamera.realCamera");
        for (VirtualCamera.Item item : VirtualCamera.items()) {
            title = item.id.equals(selected) ? item.title : title;
        }
        rows.link(get("cameraMasks.virtualCamera.library"), get("cameraMasks.virtualCamera.libraryInfo"), VirtualLibrary::new).value(title);
        rows.footer(get("cameraMasks.calls.footer"));
    }

    public static class VirtualLibrary extends PureScreen {
        private static final int PICK = 751;

        @Override
        public CharSequence getTitle() {
            return get("cameraMasks.virtualCamera.library");
        }

        @Override
        public void build(Rows rows) {
            rows.header(get("cameraMasks.virtualCamera.itemsSection"));
            final String selected = CameraSettings.virtualItem.get();
            boolean found = false;
            final List<VirtualCamera.Item> items = VirtualCamera.items();
            for (VirtualCamera.Item item : items) {
                found |= item.id.equals(selected);
            }
            rows.check(!found, get("cameraMasks.virtualCamera.realCamera"), null, () -> CameraSettings.virtualItem.set(""));
            for (VirtualCamera.Item item : items) {
                rows.check(item.id.equals(selected), item.title, item.kindTitle(), () -> CameraSettings.virtualItem.set(item.id)).longAction(() -> actions(item));
            }
            rows.footer(CameraSettings.virtualCamera.get() ? null : get("cameraMasks.virtualCamera.disabledHint"));
            rows.action(get("android.cameraMasks.addMedia"), null, () -> {
                try {
                    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"}), PICK);
                } catch (Exception e) {
                    org.telegram.messenger.FileLog.e(e);
                }
            }).icon(R.drawable.msg_add);
            rows.footer(get("cameraMasks.virtualCamera.footer") + " " + get("android.cameraMasks.holdInfo"));
        }

        private void actions(VirtualCamera.Item item) {
            final List<String> names = new ArrayList<>();
            final List<Runnable> actions = new ArrayList<>();
            names.add(get("cameraMasks.virtualCamera.rename"));
            actions.add(() -> Prompt.show(this, get("cameraMasks.virtualCamera.rename"), null, null, item.title, MaskStore.NAME_LENGTH, false, value -> {
                if (!value.trim().isEmpty()) {
                    VirtualCamera.rename(item.id, value.trim());
                    update();
                }
            }));
            names.add(get("cameraMasks.virtualCamera.delete"));
            actions.add(() -> {
                VirtualCamera.remove(item);
                update();
            });
            MaskStudio.menu(this, item.title, names, actions);
        }

        @Override
        public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
            final Uri uri = data == null ? null : data.getData();
            if (requestCode != PICK || resultCode != Activity.RESULT_OK || uri == null) {
                return;
            }
            VirtualCamera.add(uri, added -> {
                if (!added) {
                    MaskStudio.alert(this, get("cameraMasks.virtualCamera.addFailedTitle"), get("cameraMasks.virtualCamera.addFailedText"));
                }
                update();
            });
        }
    }
}
