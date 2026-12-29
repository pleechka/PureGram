package org.puregram.media;

import static org.puregram.core.PureStrings.get;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.net.Uri;
import android.widget.FrameLayout;

import androidx.core.content.FileProvider;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;

import java.io.File;

public final class PhotoCopy {

    private PhotoCopy() {
    }

    public static boolean available(MessageObject message, boolean noForwards) {
        return MediaSettings.copyPhoto.get() && readable(message, noForwards);
    }

    static boolean readable(MessageObject message, boolean noForwards) {
        return !noForwards && message != null && message.isPhoto() && !message.isLivePhoto() && !message.needDrawBluredPreview() && !DialogObject.isEncryptedDialog(message.getDialogId());
    }

    public static void copy(MessageObject message, FrameLayout container, Theme.ResourcesProvider resourcesProvider) {
        if (message == null) {
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            final boolean copied = put(message);
            AndroidUtilities.runOnUIThread(() -> BulletinFactory.of(container, resourcesProvider).createSimpleBulletin(copied ? R.raw.copy : R.raw.error, get(copied ? "gallery.photoCopied" : "gallery.photoNotLoaded")).show());
        });
    }

    static File file(MessageObject message) {
        File file = message.messageOwner.attachPath == null || message.messageOwner.attachPath.isEmpty() ? null : new File(message.messageOwner.attachPath);
        if (file == null || !file.exists()) {
            file = FileLoader.getInstance(message.currentAccount).getPathToMessage(message.messageOwner);
        }
        return file == null || !file.exists() ? null : file;
    }

    private static boolean put(MessageObject message) {
        try {
            final File file = file(message);
            if (file == null) {
                return false;
            }
            final Context context = ApplicationLoader.applicationContext;
            final Uri uri = FileProvider.getUriForFile(context, ApplicationLoader.getApplicationId() + ".provider", file);
            final ClipData clip = new ClipData("photo", new String[]{"image/jpeg"}, new ClipData.Item(uri));
            ((ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(clip);
            return true;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }
}
