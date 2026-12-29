package org.puregram.camera;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.net.Uri;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;

import org.puregram.core.Files;
import org.puregram.ui.Prompt;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MaskStudio {

    private static final String[][] PALETTE = {
        {"white", "#FFFFFF"}, {"black", "#000000"}, {"grey", "#8A8A8A"}, {"red", "#FF3B30"}, {"orange", "#FF8800"}, {"yellow", "#FFD60A"}, {"green", "#34C759"}, {"teal", "#00C7BE"},
        {"blue", "#0A84FF"}, {"indigo", "#5E5CE6"}, {"purple", "#BF5AF2"}, {"pink", "#FF2D55"}, {"lipstick", "#C8304A"}, {"warmLight", "#FFDD88"}, {"deepBlue", "#001133"}, {"night", "#0A0033"}
    };

    private MaskStudio() {
    }

    static void alert(BaseFragment fragment, CharSequence title, CharSequence text) {
        if (fragment.getParentActivity() != null) {
            fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider()).setTitle(title).setMessage(text).setPositiveButton(LocaleController.getString(R.string.OK), null).create());
        }
    }

    static void menu(BaseFragment fragment, CharSequence title, List<String> names, List<Runnable> actions) {
        if (fragment.getParentActivity() != null) {
            fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider()).setTitle(title).setItems(names.toArray(new String[0]), (d, which) -> actions.get(which).run()).create());
        }
    }

    static void pick(BaseFragment fragment, String type, int code) {
        try {
            fragment.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type), code);
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private static String layerTitle(Effect effect) {
        final Filter filter = effect.filter();
        return filter == null ? get("cameraMasks.effect." + effect.type) : filter.title();
    }

    private static String layerInfo(Effect effect) {
        final List<String> parts = new ArrayList<>();
        final Filter filter = effect.filter();
        String anchor = effect.anchor;
        if (filter != null) {
            parts.add(get("cameraMasks.category." + filter.category));
            anchor = filter.param("anchor") == null ? null : effect.anchor(null);
        }
        if (anchor != null) {
            parts.add(get("cameraMasks.anchor." + anchor));
        }
        if (!effect.enabled) {
            parts.add(get("cameraMasks.studio.layerOff"));
        }
        return parts.isEmpty() ? null : String.join(" · ", parts);
    }

    private static String needs(int needs) {
        if ((needs & Filter.PERSON) != 0) {
            return " · " + get("cameraMasks.studio.needsSegmentation");
        } else if ((needs & Filter.LANDMARKS) != 0) {
            return " · " + get("cameraMasks.studio.needsLandmarks");
        } else if ((needs & Filter.FACE) != 0) {
            return " · " + get("cameraMasks.studio.needsFace");
        }
        return "";
    }

    static void askDelete(PureScreen screen, Mask mask, Runnable done) {
        screen.confirm(get("cameraMasks.studio.deleteTitle"), mask.title(), get("cameraMasks.studio.delete"), true, () -> {
            MaskStore.delete(mask.id);
            if (done != null) {
                done.run();
            }
        });
    }

    private static void share(PureScreen screen, String id) {
        Utilities.globalQueue.postRunnable(() -> {
            final java.io.File file = MaskStore.export(id);
            AndroidUtilities.runOnUIThread(() -> {
                if (file == null) {
                    alert(screen, get("cameraMasks.studio.error.title"), get("cameraMasks.studio.error.write"));
                } else if (screen.getParentActivity() != null) {
                    Files.share(screen, file, "application/octet-stream");
                }
            });
        });
    }

    private static void duplicate(PureScreen screen, String id) {
        final Mask copy = MaskStore.duplicate(id);
        if (copy == null) {
            alert(screen, get("cameraMasks.studio.error.title"), get("cameraMasks.studio.error.write"));
        } else {
            screen.presentFragment(new Editor(copy.id));
        }
    }

    static void askCreate(PureScreen screen) {
        Prompt.show(screen, get("cameraMasks.studio.create"), get("cameraMasks.studio.createText"), get("cameraMasks.studio.namePlaceholder"), get("cameraMasks.studio.defaultName"), MaskStore.NAME_LENGTH, false, value -> {
            final String name = value.trim();
            if (name.isEmpty()) {
                alert(screen, get("cameraMasks.studio.error.title"), get("cameraMasks.studio.error.emptyName"));
                return;
            }
            final Mask mask = MaskStore.create(name);
            if (mask == null) {
                alert(screen, get("cameraMasks.studio.error.title"), get("cameraMasks.studio.error.write"));
            } else {
                screen.presentFragment(new Editor(mask.id));
            }
        });
    }

    public static class Home extends PureScreen {
        private static final int IMPORT = 741;

        @Override
        public CharSequence getTitle() {
            return get("cameraMasks.studio.title");
        }

        @Override
        public void build(Rows rows) {
            rows.action(get("cameraMasks.studio.create"), null, () -> askCreate(this)).icon(R.drawable.msg_add);
            rows.action(get("cameraMasks.studio.importFile"), null, () -> pick(this, "*/*", IMPORT)).icon(R.drawable.msg_download);
            rows.gap();
            rows.header(get("cameraMasks.studio.myMasks"));
            final List<Mask> masks = MaskStore.list();
            final String selected = CameraSettings.selection.get();
            for (Mask mask : masks) {
                String info = plural("cameraMasks.studio.layers", mask.effects.size()) + " · " + get("cameraMasks.studio.fps", "fps", new Budget(mask.effects).fps());
                if (selected.equals("user:" + mask.id)) {
                    info += " · " + get("cameraMasks.studio.applied");
                }
                rows.action(mask.title(), info, () -> actions(mask)).longAction(() -> actions(mask));
            }
            final long size = MaskStore.size();
            rows.footer((masks.isEmpty() ? get("cameraMasks.studio.empty") : get("cameraMasks.studio.info")) + (size > 0 ? "\n" + get("cameraMasks.studio.storage", "size", AndroidUtilities.formatFileSize(size)) : ""));
        }

        private void actions(Mask mask) {
            final List<String> names = new ArrayList<>();
            final List<Runnable> actions = new ArrayList<>();
            names.add(get("cameraMasks.studio.open"));
            actions.add(() -> presentFragment(new Editor(mask.id)));
            names.add(get("cameraMasks.studio.apply"));
            actions.add(() -> apply(this, mask.id));
            names.add(get("cameraMasks.studio.rename"));
            actions.add(() -> Prompt.show(this, get("cameraMasks.studio.rename"), null, get("cameraMasks.studio.namePlaceholder"), mask.title(), MaskStore.NAME_LENGTH, false, value -> {
                if (!value.trim().isEmpty()) {
                    final Mask changed = mask.copy();
                    changed.rename(value.trim());
                    MaskStore.save(changed);
                    update();
                }
            }));
            names.add(get("cameraMasks.studio.duplicate"));
            actions.add(() -> duplicate(this, mask.id));
            names.add(get("cameraMasks.studio.share"));
            actions.add(() -> share(this, mask.id));
            names.add(get("cameraMasks.studio.delete"));
            actions.add(() -> askDelete(this, mask, this::update));
            menu(this, mask.title(), names, actions);
        }

        @Override
        public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
            final Uri uri = data == null ? null : data.getData();
            if (requestCode != IMPORT || resultCode != Activity.RESULT_OK || uri == null) {
                return;
            }
            Utilities.globalQueue.postRunnable(() -> {
                Mask mask = null;
                String error = null;
                try (InputStream input = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri)) {
                    final ByteArrayOutputStream output = new ByteArrayOutputStream();
                    final byte[] buffer = new byte[1 << 16];
                    for (int count; (count = input.read(buffer)) > 0 && output.size() <= MaskStore.PACKAGE_LIMIT; ) {
                        output.write(buffer, 0, count);
                    }
                    mask = MaskStore.importPackage(output.toByteArray());
                } catch (MaskStore.Failure e) {
                    error = e.getMessage();
                } catch (Exception e) {
                    FileLog.e(e);
                    error = get("cameraMasks.studio.error.read");
                }
                final Mask result = mask;
                final String text = error;
                AndroidUtilities.runOnUIThread(() -> {
                    if (result != null) {
                        presentFragment(new Editor(result.id));
                    } else {
                        alert(this, get("cameraMasks.studio.error.title"), text);
                    }
                });
            });
        }
    }

    private static void apply(PureScreen screen, String id) {
        Masks.select(screen.getCurrentAccount(), "user:" + id);
        if (!CameraSettings.masks.get()) {
            CameraSettings.masks.set(true);
        }
        alert(screen, get("cameraMasks.studio.appliedTitle"), get("cameraMasks.studio.appliedText"));
    }

    private static final class Session {
        private final String id;
        private final Runnable write = this::write;
        private Mask mask;
        private Effect trial;
        private boolean dirty;
        private boolean deleted;

        Session(String id) {
            this.id = id;
            final Mask saved = MaskStore.find(id);
            mask = saved == null ? new Mask(id) : saved.copy();
            deleted = saved == null;
        }

        Mask shown() {
            final Mask result = mask.copy();
            if (trial != null) {
                result.effects.add(trial.copy());
            }
            return result;
        }

        void changed(boolean now) {
            dirty = true;
            AndroidUtilities.cancelRunOnUIThread(write);
            if (now) {
                write();
            } else {
                AndroidUtilities.runOnUIThread(write, 700);
            }
        }

        void write() {
            AndroidUtilities.cancelRunOnUIThread(write);
            if (dirty && !deleted) {
                dirty = false;
                final Mask copy = mask.copy();
                MaskStore.save(copy);
                MaskStore.cleanAssets(copy);
            }
        }
    }

    private abstract static class PreviewScreen extends PureScreen implements MaskPreview.Listener {
        static final int PHOTO = 742;
        static final int FACE = 743;

        final Session session;
        private final int height;
        MaskPreview preview;
        int fps;
        boolean simplified;

        PreviewScreen(Session session, int height) {
            this.session = session;
            this.height = height;
        }

        void addPreview(Rows rows) {
            final Context context = getParentActivity();
            if (context == null) {
                return;
            }
            if (preview == null || preview.getContext() != context) {
                preview = new MaskPreview(context, height, this);
                if (!isPaused) {
                    preview.resume();
                }
            }
            preview.setMask(session.shown());
            rows.view(preview);
        }

        void edit(boolean persist, Runnable change) {
            change.run();
            session.changed(persist);
            if (preview != null) {
                preview.setMask(session.shown());
            }
            if (persist) {
                update();
            }
        }

        @Override
        public void onResume() {
            if (!(this instanceof Picker)) {
                session.trial = null;
            }
            super.onResume();
            if (preview != null) {
                preview.resume();
            }
        }

        @Override
        public void onPause() {
            super.onPause();
            if (preview != null) {
                preview.pause();
            }
            session.write();
        }

        @Override
        public void onStats(int fps, boolean simplified) {
            if (this.fps != fps || this.simplified != simplified) {
                this.fps = fps;
                this.simplified = simplified;
                statsChanged();
            }
        }

        void statsChanged() {
        }

        void imported(String name, boolean face) {
        }

        @Override
        public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
            final Uri uri = data == null ? null : data.getData();
            if (requestCode != PHOTO && requestCode != FACE || resultCode != Activity.RESULT_OK || uri == null) {
                return;
            }
            final boolean face = requestCode == FACE;
            Utilities.globalQueue.postRunnable(() -> {
                Bitmap image = null;
                try {
                    image = ImageLoader.loadBitmap(null, uri, 2048, 2048, true);
                } catch (Throwable e) {
                    FileLog.e(e);
                }
                final boolean read = image != null;
                if (face && read) {
                    image = face(image);
                }
                final String name = image == null ? null : MaskStore.importImage(session.id, image);
                AndroidUtilities.runOnUIThread(() -> {
                    if (name != null) {
                        imported(name, face);
                    } else if (face && read) {
                        alert(this, get("cameraMasks.studio.noFaceTitle"), get("cameraMasks.studio.noFaceText"));
                    } else {
                        alert(this, get("cameraMasks.studio.error.title"), get("cameraMasks.studio.error.read"));
                    }
                });
            });
        }

        private static Bitmap face(Bitmap source) {
            final Bitmap image = source.getConfig() == Bitmap.Config.ARGB_8888 ? source : source.copy(Bitmap.Config.ARGB_8888, false);
            final FaceDetector detector = FaceDetection.getClient();
            try {
                Rect best = null;
                for (Face face : Tasks.await(detector.process(InputImage.fromBitmap(image, 0)))) {
                    final Rect box = face.getBoundingBox();
                    if (best == null || box.width() * box.height() > best.width() * best.height()) {
                        best = box;
                    }
                }
                if (best == null) {
                    return null;
                }
                final int side = Math.max(1, (int) Math.min(Math.max(best.width(), best.height()) * 1.8f, Math.min(image.getWidth(), image.getHeight())));
                final int x = Math.max(0, Math.min(image.getWidth() - side, best.centerX() - side / 2));
                final int y = Math.max(0, Math.min(image.getHeight() - side, best.centerY() - side / 2));
                return Bitmap.createBitmap(image, x, y, side, side);
            } catch (Throwable e) {
                FileLog.e(e);
                return null;
            } finally {
                detector.close();
            }
        }
    }

    public static class Editor extends PreviewScreen {

        public Editor(String id) {
            super(new Session(id), 340);
        }

        @Override
        public CharSequence getTitle() {
            return session.mask.title();
        }

        @Override
        void statsChanged() {
            if (!MaskStore.preview(session.id).exists() && !session.mask.effects.isEmpty()) {
                snapshot();
            }
            update();
        }

        private boolean snapshot() {
            final Bitmap image = preview == null ? null : preview.snapshot();
            if (image == null || session.deleted) {
                return false;
            }
            Utilities.globalQueue.postRunnable(() -> MaskStore.setPreview(session.id, image));
            return true;
        }

        @Override
        public void build(Rows rows) {
            final List<Effect> effects = session.mask.effects;
            addPreview(rows);
            rows.footer(get("cameraMasks.studio.previewHint"));

            rows.header(get("cameraMasks.studio.loadSection"));
            final Budget budget = new Budget(effects);
            final String state = budget.violations.contains("overBudget") ? "budgetOver" : budget.isWarning() ? "budgetWarning" : "budgetOk";
            rows.action(get("cameraMasks.studio.estimate"), null, null).value(get("cameraMasks.studio." + state) + " · " + get("cameraMasks.studio.fps", "fps", budget.fps()));
            if (fps > 0) {
                rows.action(get("cameraMasks.studio.measured"), null, null).value(get("cameraMasks.studio.fps", "fps", fps) + (simplified ? " · " + get("cameraMasks.studio.simplified") : ""));
            }
            final StringBuilder violations = new StringBuilder();
            for (String violation : budget.violations) {
                violations.append(violations.length() == 0 ? "" : "\n").append(Budget.describe(violation));
            }
            if (violations.length() == 0) {
                rows.gap();
            } else {
                rows.footer(violations);
            }

            rows.header(get("cameraMasks.studio.layersSection"));
            for (int i = 0; i < effects.size(); i++) {
                final int index = i;
                rows.action(layerTitle(effects.get(i)), layerInfo(effects.get(i)), () -> layerMenu(index)).longAction(() -> layerMenu(index));
            }
            final boolean free = effects.size() < Budget.LAYERS;
            rows.action(get("cameraMasks.studio.addLayer"), null, () -> {
                if (free) {
                    presentFragment(new Picker(session));
                } else {
                    alert(this, get("cameraMasks.studio.limitTitle"), get("cameraMasks.studio.limitText", "count", Budget.LAYERS));
                }
            }).icon(R.drawable.msg_add);
            rows.action(get("cameraMasks.studio.faceSwap"), null, () -> {
                if (Budget.canAppend(Filter.find("face.swapImage").effect(), effects)) {
                    pick(this, "image/*", FACE);
                } else {
                    alert(this, get("cameraMasks.filter.face.swapImage"), get("cameraMasks.studio.tooHeavy"));
                }
            }).icon(R.drawable.msg_photos).enabled(free);
            rows.footer(effects.isEmpty() ? get("cameraMasks.studio.layersEmpty") : null);

            rows.header(get("cameraMasks.studio.maskSection"));
            rows.action(get("cameraMasks.studio.name"), null, () -> Prompt.show(this, get("cameraMasks.studio.rename"), null, get("cameraMasks.studio.namePlaceholder"), session.mask.title(), MaskStore.NAME_LENGTH, false, value -> {
                if (!value.trim().isEmpty()) {
                    edit(true, () -> session.mask.rename(value.trim()));
                    if (simpleActionBar != null) {
                        simpleActionBar.setTitle(getTitle());
                    }
                }
            })).value(session.mask.title());
            rows.action(get("cameraMasks.studio.snapshot"), null, () -> {
                if (snapshot()) {
                    toast(get("cameraMasks.studio.snapshot"));
                } else {
                    alert(this, get("cameraMasks.studio.snapshot"), get("cameraMasks.studio.snapshotNeedsCamera"));
                }
            });
            rows.action(get("cameraMasks.studio.apply"), null, () -> {
                session.write();
                apply(this, session.id);
            }).value(CameraSettings.selection.get().equals("user:" + session.id) ? get("cameraMasks.studio.applied") : null);
            rows.action(get("cameraMasks.studio.share"), null, () -> {
                session.write();
                share(this, session.id);
            });
            rows.action(get("cameraMasks.studio.duplicate"), null, () -> {
                session.write();
                duplicate(this, session.id);
            });
            rows.action(get("cameraMasks.studio.deleteMask"), null, () -> askDelete(this, session.mask, () -> {
                session.deleted = true;
                finishFragment();
            })).red();
            rows.footer(get("cameraMasks.studio.editorFooter"));
        }

        private void layerMenu(int index) {
            final List<Effect> effects = session.mask.effects;
            if (index >= effects.size()) {
                return;
            }
            final Effect effect = effects.get(index);
            final List<String> names = new ArrayList<>();
            final List<Runnable> actions = new ArrayList<>();
            if ("filter".equals(effect.type)) {
                names.add(get("cameraMasks.studio.configure"));
                actions.add(() -> presentFragment(new Layer(session, effect)));
            }
            names.add(get(effect.enabled ? "cameraMasks.studio.turnOff" : "cameraMasks.studio.turnOn"));
            actions.add(() -> edit(true, () -> effect.enabled = !effect.enabled));
            if (index > 0) {
                names.add(get("cameraMasks.studio.moveDown"));
                actions.add(() -> edit(true, () -> java.util.Collections.swap(effects, index, index - 1)));
            }
            if (index + 1 < effects.size()) {
                names.add(get("cameraMasks.studio.moveUp"));
                actions.add(() -> edit(true, () -> java.util.Collections.swap(effects, index, index + 1)));
            }
            names.add(get("cameraMasks.studio.removeLayer"));
            actions.add(() -> edit(true, () -> effects.remove(effect)));
            menu(this, layerTitle(effect), names, actions);
        }

        @Override
        void imported(String name, boolean face) {
            final Effect effect = Filter.find("face.swapImage").effect();
            effect.asset = name;
            edit(true, () -> session.mask.effects.add(effect));
            presentFragment(new Layer(session, effect));
        }
    }

    private static class Picker extends PreviewScreen {
        private ButtonWithCounterView button;

        Picker(Session session) {
            super(session, 260);
        }

        @Override
        public CharSequence getTitle() {
            return get("cameraMasks.studio.addLayer");
        }

        @Override
        public View createView(Context context) {
            final View view = super.createView(context);
            button = new ButtonWithCounterView(context, getResourceProvider()).setRound();
            button.setText(get("cameraMasks.studio.add"), false);
            button.setVisibility(View.GONE);
            button.setOnClickListener(v -> add());
            final int bottom = Math.round(AndroidUtilities.navigationBarHeight / AndroidUtilities.density) + 12;
            contentView.addView(button, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 48, Gravity.BOTTOM, 16, 0, 16, bottom));
            return view;
        }

        @Override
        public void build(Rows rows) {
            addPreview(rows);
            rows.footer(get("cameraMasks.studio.pickerHint"));
            final String chosen = session.trial == null ? null : session.trial.filterId;
            for (String category : Filter.CATEGORIES) {
                rows.header(get("cameraMasks.category." + category));
                for (Filter filter : Filter.in(category)) {
                    final Effect effect = filter.effect();
                    final String info = get("cameraMasks.studio.layerCost", "units", filter.cost) + (filter.heavy ? " · " + get("cameraMasks.studio.heavy") : "") + needs(filter.needs);
                    rows.check(filter.id.equals(chosen), filter.title(), info, () -> {
                        if (!Budget.canAppend(effect, session.mask.effects)) {
                            alert(this, filter.title(), get("cameraMasks.studio.tooHeavy"));
                            return;
                        }
                        session.trial = effect;
                        button.setVisibility(View.VISIBLE);
                        if (preview != null) {
                            preview.setMask(session.shown());
                        }
                    });
                }
                rows.gap();
            }
            for (int i = 0; i < 4; i++) {
                rows.gap();
            }
        }

        private void add() {
            final Effect effect = session.trial;
            if (effect == null) {
                return;
            }
            session.trial = null;
            session.mask.effects.add(effect);
            session.changed(true);
            presentFragment(new Layer(session, effect), true);
        }

        @Override
        public void onFragmentDestroy() {
            session.trial = null;
            super.onFragmentDestroy();
        }
    }

    private static class Layer extends PreviewScreen {
        private final Effect effect;

        Layer(Session session, Effect effect) {
            super(session, 300);
            this.effect = effect;
        }

        @Override
        public CharSequence getTitle() {
            return effect.filter() == null ? get("cameraMasks.studio.paramsTitle") : effect.filter().title();
        }

        private void set(String param, Object value, boolean persist) {
            edit(persist, () -> effect.params.put(param, value));
        }

        private static CharSequence number(double value, double step) {
            return step >= 1 ? String.valueOf(Math.round(value)) : String.format(Locale.US, "%.2f", value);
        }

        private void slider(Rows rows, CharSequence title, double value, double min, double max, double step, Utilities.Callback<Double> change) {
            rows.slider(Math.max(min, Math.min(max, value)), title, min, max, step, number -> number(number, step), change);
        }

        @Override
        public void build(Rows rows) {
            final Filter filter = effect.filter();
            if (!session.mask.effects.contains(effect)) {
                rows.footer(get("cameraMasks.studio.layerGone"));
                return;
            }
            addPreview(rows);
            if (filter == null) {
                rows.footer(get("cameraMasks.studio.unknownFilter"));
                remove(rows);
                return;
            }
            rows.gap();
            rows.header(get("cameraMasks.studio.paramsSection"));
            for (Filter.Param param : filter.params) {
                param(rows, filter, param);
            }
            if (filter.param("opacity") == null) {
                slider(rows, get("cameraMasks.studio.layerOpacity"), effect.opacity == null ? 1 : effect.opacity, 0, 1, 0.01, value -> edit(false, () -> effect.opacity = value >= 0.999 ? null : value));
            }
            rows.gap();

            rows.header(get("cameraMasks.studio.layerSection"));
            rows.toggle(effect.enabled, get("cameraMasks.studio.layerEnabled"), null, value -> edit(true, () -> effect.enabled = value));
            rows.action(get("cameraMasks.studio.resetLayer"), null, () -> edit(true, () -> {
                effect.params.clear();
                effect.params.putAll(filter.effect().params);
                effect.opacity = null;
            }));
            remove(rows);
            rows.footer(get("cameraMasks.studio.layerCost", "units", Budget.cost(effect)) + needs(effect.needs()));
        }

        private void remove(Rows rows) {
            rows.action(get("cameraMasks.studio.removeLayer"), null, () -> {
                edit(true, () -> session.mask.effects.remove(effect));
                finishFragment();
            }).red();
        }

        private void param(Rows rows, Filter filter, Filter.Param param) {
            final String title = param.title();
            final Object value = effect.params.containsKey(param.id) ? effect.params.get(param.id) : param.def;
            switch (param.kind) {
                case "toggle":
                    rows.toggle(Boolean.TRUE.equals(value), title, null, on -> set(param.id, on, true));
                    break;
                case "color": {
                    final String hex = value instanceof String ? (String) value : "#FFFFFF";
                    final SpannableString text = new SpannableString("⬤ " + hex.toUpperCase(Locale.US));
                    text.setSpan(new ForegroundColorSpan(Effect.color(hex, 0xFFFFFFFF)), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    rows.action(title, null, () -> askColor(title, hex, chosen -> set(param.id, chosen, true))).value(text);
                    break;
                }
                case "point": {
                    final double[] point = value instanceof double[] && ((double[]) value).length == 2 ? (double[]) value : new double[]{0.5, 0.5};
                    for (int i = 0; i < 2; i++) {
                        final int axis = i;
                        slider(rows, title + (i == 0 ? " · X" : " · Y"), point[i], 0, 1, 0.01, number -> change(param.id, point, axis, number));
                    }
                    break;
                }
                case "anchor":
                case "blendMode": {
                    final boolean anchor = "anchor".equals(param.kind);
                    final List<String> values = anchor ? Effect.ANCHORS : Effect.BLENDS;
                    final String[] names = new String[values.size()];
                    for (int i = 0; i < names.length; i++) {
                        names[i] = get((anchor ? "cameraMasks.anchor." : "cameraMasks.blend.") + values.get(i));
                    }
                    final String current = anchor ? effect.anchor(String.valueOf(value)) : String.valueOf(value);
                    rows.choice(title, null, names, values.indexOf(current), index -> {
                        if (anchor && effect.anchor != null) {
                            effect.anchor = null;
                        }
                        set(param.id, values.get(index), true);
                    });
                    break;
                }
                case "image":
                    rows.action(title, null, () -> pick(this, "image/*", "face.swapImage".equals(filter.id) ? FACE : PHOTO)).value(get(effect.asset == null ? "cameraMasks.studio.imageNone" : "cameraMasks.studio.imageChosen"));
                    if (effect.asset != null) {
                        rows.action(get("cameraMasks.studio.imageClear"), null, () -> edit(true, () -> effect.asset = null)).red();
                    } else {
                        rows.footer(get("cameraMasks.studio.imageNeeded"));
                    }
                    break;
                case "emoji": {
                    final String current = value instanceof String ? (String) value : "🙂";
                    rows.action(title, null, () -> Prompt.show(this, get("cameraMasks.studio.emojiPrompt"), null, null, current, 16, false, text -> set(param.id, first(text.trim()), true))).value(current);
                    break;
                }
                case "curve5":
                case "curveRGB": {
                    final boolean colors = "curveRGB".equals(param.kind);
                    final int count = colors ? 15 : 5;
                    double[] points = value instanceof double[] ? (double[]) value : new double[0];
                    if (points.length != count) {
                        points = new double[count];
                        for (int i = 0; i < count; i++) {
                            points[i] = i % 5 / 4d;
                        }
                    }
                    final double[] base = points;
                    final String[] channels = {get("cameraMasks.studio.curveRed"), get("cameraMasks.studio.curveGreen"), get("cameraMasks.studio.curveBlue")};
                    for (int i = 0; i < count; i++) {
                        final int index = i;
                        slider(rows, (colors ? channels[i / 5] : title) + " · " + get("cameraMasks.studio.curvePoint", "index", i % 5 + 1), base[i], 0, 1, 0.01, number -> change(param.id, base, index, number));
                    }
                    break;
                }
                default:
                    slider(rows, title, value instanceof Double ? (Double) value : param.min, param.min, param.max, param.step, number -> set(param.id, number, false));
                    break;
            }
        }

        private void change(String param, double[] base, int index, double number) {
            final Object current = effect.params.get(param);
            final double[] values = (current instanceof double[] && ((double[]) current).length == base.length ? (double[]) current : base).clone();
            values[index] = number;
            set(param, values, false);
        }

        private static String first(String text) {
            final java.text.BreakIterator iterator = java.text.BreakIterator.getCharacterInstance();
            iterator.setText(text);
            int end = 0;
            for (int i = 0; i < 2; i++) {
                final int next = iterator.next();
                if (next == java.text.BreakIterator.DONE) {
                    break;
                }
                end = next;
            }
            return end == 0 ? "🙂" : text.substring(0, end);
        }

        private void askColor(String title, String current, Utilities.Callback<String> done) {
            if (getParentActivity() == null) {
                return;
            }
            final CharSequence[] names = new CharSequence[PALETTE.length + 1];
            for (int i = 0; i < PALETTE.length; i++) {
                final SpannableString name = new SpannableString("⬤  " + get("cameraMasks.palette." + PALETTE[i][0]) + (PALETTE[i][1].equalsIgnoreCase(current) ? "  ✓" : ""));
                name.setSpan(new ForegroundColorSpan(Effect.color(PALETTE[i][1], 0)), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                names[i] = name;
            }
            names[PALETTE.length] = get("cameraMasks.studio.customColor");
            showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider()).setTitle(title).setItems(names, (d, which) -> {
                if (which < PALETTE.length) {
                    done.run(PALETTE[which][1]);
                    return;
                }
                Prompt.show(this, get("cameraMasks.studio.customColor"), get("cameraMasks.studio.customColorText"), "#RRGGBB", current, 9, false, value -> {
                    final String text = value.trim().startsWith("#") ? value.trim() : "#" + value.trim();
                    if (Effect.color(text, 1) == 1) {
                        alert(this, get("cameraMasks.studio.badColorTitle"), get("cameraMasks.studio.badColorText"));
                    } else {
                        done.run(text);
                    }
                });
            }).create());
        }

        @Override
        void imported(String name, boolean face) {
            edit(true, () -> effect.asset = name);
        }
    }
}
