package org.puregram.icons;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.provider.MediaStore;

import org.puregram.core.Files;
import org.puregram.shell.Reorder;
import org.puregram.ui.Prompt;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.LaunchActivity;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

public final class IconPackScreens {

    private IconPackScreens() {
    }

    private static void error(BaseFragment fragment, IconPack.Problem problem) {
        FileLog.e(problem);
        AndroidUtilities.runOnUIThread(() -> {
            if (fragment.getParentActivity() != null) {
                fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                    .setTitle(get("interface.iconPacks.title")).setMessage(get(problem.key))
                    .setPositiveButton(LocaleController.getString(R.string.OK), null).create());
            }
        });
    }

    private static CharSequence summary(IconPack pack) {
        final String count = plural("interface.iconPacks.iconCount", pack.icons.size());
        return pack.author.isEmpty() ? count : pack.author + " · " + count;
    }

    private static File copy(Uri uri, String extension) {
        final File file = new File(ApplicationLoader.applicationContext.getCacheDir(), "icon-import" + extension);
        try (InputStream input = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri); FileOutputStream output = new FileOutputStream(file)) {
            Files.copy(input, output);
            return file;
        } catch (Exception e) {
            FileLog.e(e);
            return null;
        }
    }

    public static boolean open(File file, String name) {
        final BaseFragment fragment = name != null && name.toLowerCase().endsWith(IconPack.EXTENSION) ? LaunchActivity.getLastFragment() : null;
        if (fragment == null) {
            return false;
        }
        Utilities.globalQueue.postRunnable(() -> install(fragment, file, true, null));
        return true;
    }

    private static void install(BaseFragment fragment, File archive, boolean ask, Runnable done) {
        try {
            final IconPack pack = IconPack.inspect(archive);
            if (!ask) {
                finish(fragment, pack, done);
                return;
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (fragment.getParentActivity() == null) {
                    pack.discard();
                    return;
                }
                final boolean[] accepted = new boolean[1];
                fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                    .setTitle(get("interface.iconPacks.installTitle", "name", pack.name)).setMessage(summary(pack))
                    .setPositiveButton(get("interface.iconPacks.install"), (dialog, which) -> {
                        accepted[0] = true;
                        Utilities.globalQueue.postRunnable(() -> finish(fragment, pack, done));
                    })
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), null).create(), dialog -> {
                        if (!accepted[0]) {
                            Utilities.globalQueue.postRunnable(pack::discard);
                        }
                    });
            });
        } catch (IconPack.Problem e) {
            error(fragment, e);
        }
    }

    private static void finish(BaseFragment fragment, IconPack inspected, Runnable done) {
        try {
            final IconPack pack = inspected.install();
            AndroidUtilities.runOnUIThread(() -> {
                final List<String> order = IconPacks.order();
                if (!order.contains(pack.id)) {
                    order.add(0, pack.id);
                }
                IconPacks.setOrder(order);
                PureScreen.toast(fragment, get("interface.iconPacks.installed", "name", pack.name));
                if (done != null) {
                    done.run();
                }
            });
        } catch (IconPack.Problem e) {
            error(fragment, e);
        }
    }

    public static class Packs extends PureScreen {

        private static final int PICK = 7311;
        private ArrayList<IconPack> packs;

        @Override
        public CharSequence getTitle() {
            return get("interface.iconPacks.title");
        }

        @Override
        public void onResume() {
            super.onResume();
            reload();
        }

        private void reload() {
            Utilities.globalQueue.postRunnable(() -> {
                final ArrayList<IconPack> result = IconPack.all();
                AndroidUtilities.runOnUIThread(() -> {
                    packs = result;
                    update();
                });
            });
        }

        @Override
        public void build(Rows rows) {
            if (packs != null) {
                final List<String> order = IconPacks.order();
                final ArrayList<IconPack> sorted = new ArrayList<>(packs);
                Collections.sort(sorted, (a, b) -> Integer.compare(place(order, a), place(order, b)));
                if (!sorted.isEmpty()) {
                    rows.header(get("interface.iconPacks.listHeader"));
                }
                for (IconPack pack : sorted) {
                    rows.check(order.contains(pack.id), pack.name, summary(pack), () -> choose(pack)).keywords(pack.id);
                }
                rows.footer(get(sorted.isEmpty() ? "interface.iconPacks.empty" : "interface.iconPacks.listFooter"));
            }
            rows.action(get("interface.iconPacks.importPack"), null, () -> {
                try {
                    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK);
                } catch (Exception e) {
                    FileLog.e(e);
                }
            });
            rows.action(get("interface.iconPacks.createPack"), null, () -> Prompt.show(this, get("interface.iconPacks.namePrompt"), null, get("interface.iconPacks.defaultName"), "", 64, false, text -> {
                try {
                    presentFragment(new Editor(IconPack.create(text.trim().isEmpty() ? get("interface.iconPacks.defaultName") : text.trim())));
                } catch (IconPack.Problem e) {
                    error(this, e);
                }
            }));
            rows.gap();
        }

        private static int place(List<String> order, IconPack pack) {
            final int index = order.indexOf(pack.id);
            return index < 0 ? Integer.MAX_VALUE : index;
        }

        private void choose(IconPack pack) {
            final List<String> order = IconPacks.order();
            final int index = order.indexOf(pack.id);
            Reorder.menu(this, pack.name, new CharSequence[]{
                get(index >= 0 ? "interface.iconPacks.disable" : "interface.iconPacks.enable"),
                index > 0 ? get("interface.iconPacks.raisePriority") : null,
                index >= 0 && index < order.size() - 1 ? get("interface.iconPacks.lowerPriority") : null,
                get("interface.iconPacks.edit"),
                get("interface.iconPacks.share"),
                LocaleController.getString(R.string.Delete)
            }, () -> {
                if (index >= 0) {
                    order.remove(index);
                } else {
                    order.add(pack.id);
                }
                IconPacks.setOrder(order);
            }, () -> {
                Collections.swap(order, index, index - 1);
                IconPacks.setOrder(order);
            }, () -> {
                Collections.swap(order, index, index + 1);
                IconPacks.setOrder(order);
            }, () -> presentFragment(new Editor(pack)), () -> Utilities.globalQueue.postRunnable(() -> {
                try {
                    final File file = pack.export();
                    AndroidUtilities.runOnUIThread(() -> Files.share(this, file, "application/octet-stream"));
                } catch (IconPack.Problem e) {
                    error(this, e);
                }
            }), () -> confirm(get("interface.iconPacks.deleteTitle"), get("interface.iconPacks.deleteText", "name", pack.name), LocaleController.getString(R.string.Delete), true, () -> {
                pack.delete();
                if (order.remove(pack.id)) {
                    IconPacks.setOrder(order);
                }
                reload();
            }));
        }

        @Override
        public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
            final Uri uri = data == null ? null : data.getData();
            if (requestCode != PICK || resultCode != Activity.RESULT_OK || uri == null) {
                return;
            }
            Utilities.globalQueue.postRunnable(() -> {
                final File file = copy(uri, IconPack.EXTENSION);
                if (file != null) {
                    install(this, file, false, this::reload);
                    file.delete();
                }
            });
        }
    }

    public static class Editor extends PureScreen {

        private static final int PICK = 7312;
        private static final int SIDE = 192;

        private final IconPack pack;
        private final HashMap<String, Drawable> previews = new HashMap<>();
        private final ArrayList<String> names = new ArrayList<>();
        private String picked;

        Editor(IconPack pack) {
            this.pack = pack;
        }

        @Override
        public CharSequence getTitle() {
            return pack.name;
        }

        @Override
        public boolean onFragmentCreate() {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(ApplicationLoader.applicationContext.getAssets().open("puregram/icons.txt")))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (IconPacks.exists(line)) {
                        names.add(line);
                    }
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
            for (String name : pack.icons.keySet()) {
                if (!names.contains(name) && IconPacks.exists(name)) {
                    names.add(name);
                }
            }
            return super.onFragmentCreate();
        }

        @Override
        public void build(Rows rows) {
            rows.action(get("interface.iconPacks.renamePack"), null, () -> Prompt.show(this, get("interface.iconPacks.namePrompt"), null, get("interface.iconPacks.defaultName"), pack.name, 64, false, text -> {
                if (!text.trim().isEmpty()) {
                    pack.name = text.trim();
                    pack.save();
                    simpleActionBar.setTitle(pack.name);
                }
            }));
            rows.gap();
            rows.header(get("interface.iconPacks.editorHeader"));
            for (String name : names) {
                Drawable preview = previews.get(name);
                if (preview == null) {
                    previews.put(name, preview = IconPacks.preview(pack, name, 24));
                }
                rows.action(title(name), null, () -> choose(name)).value(pack.icons.containsKey(name) ? get("interface.iconPacks.customLabel") : null).glyph(preview).keywords(name);
            }
            rows.footer(get("interface.iconPacks.editorFooter"));
        }

        private static String title(String name) {
            final String text = name.replaceFirst("^(msg|ic|menu|outline|filled|chats|list|input|settings|tabs)_", "").replaceAll("_(24|solar|remix)$", "").replace('_', ' ');
            return text.isEmpty() ? name : Character.toUpperCase(text.charAt(0)) + text.substring(1);
        }

        private Uri copied() {
            final ClipboardManager clipboard = (ClipboardManager) ApplicationLoader.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE);
            final ClipData clip = clipboard == null ? null : clipboard.getPrimaryClip();
            return clip != null && clip.getItemCount() > 0 && clip.getDescription().hasMimeType("image/*") ? clip.getItemAt(0).getUri() : null;
        }

        private void choose(String name) {
            final Uri copied = copied();
            Reorder.menu(this, name, new CharSequence[]{
                get("interface.iconPacks.fromPhotos"),
                get("interface.iconPacks.fromFiles"),
                copied != null ? get("interface.iconPacks.paste") : null,
                pack.icons.containsKey(name) ? get("interface.iconPacks.resetIcon") : null
            }, () -> pick(name, new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)),
                () -> pick(name, new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")),
                () -> set(name, copied), () -> {
                    pack.resetIcon(name);
                    changed(name);
                });
        }

        private void pick(String name, Intent intent) {
            picked = name;
            try {
                startActivityForResult(intent, PICK);
            } catch (Exception e) {
                FileLog.e(e);
            }
        }

        private void changed(String name) {
            previews.remove(name);
            update();
            IconPacks.changed(pack.id);
        }

        private void set(String name, Uri uri) {
            Utilities.globalQueue.postRunnable(() -> {
                final File file = copy(uri, ".picture");
                final Bitmap source = file == null ? null : IconPacks.decode(file, SIDE);
                if (file != null) {
                    file.delete();
                }
                if (source == null) {
                    return;
                }
                final float scale = Math.min(1f, SIDE / (float) Math.max(source.getWidth(), source.getHeight()));
                final Bitmap bitmap = Bitmap.createScaledBitmap(source, Math.max(1, Math.round(source.getWidth() * scale)), Math.max(1, Math.round(source.getHeight() * scale)), true);
                final ByteArrayOutputStream output = new ByteArrayOutputStream();
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
                AndroidUtilities.runOnUIThread(() -> {
                    try {
                        pack.setIcon(name, output.toByteArray());
                        changed(name);
                    } catch (IconPack.Problem e) {
                        error(this, e);
                    }
                });
            });
        }

        @Override
        public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
            final Uri uri = data == null ? null : data.getData();
            if (requestCode == PICK && resultCode == Activity.RESULT_OK && uri != null && picked != null) {
                set(picked, uri);
            }
        }
    }
}
