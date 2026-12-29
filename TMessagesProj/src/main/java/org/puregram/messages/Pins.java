package org.puregram.messages;

import org.json.JSONArray;
import org.puregram.core.Setting;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;

public final class Pins {

    public static final int LIMIT = 1000;

    private static final Setting.Json main = local(new Setting.Json("android.pins.main", true));
    private static final Setting.Json archive = local(new Setting.Json("android.pins.archive", true));

    private Pins() {
    }

    private static Setting.Json local(Setting.Json setting) {
        setting.exported = false;
        return setting;
    }

    private static Setting.Json setting(int folderId) {
        return folderId == 0 ? main : archive;
    }

    private static LinkedHashSet<Long> tail(int account, int folderId) {
        final LinkedHashSet<Long> result = new LinkedHashSet<>();
        if (folderId > 1 || setting(folderId).get(account).isEmpty()) {
            return result;
        }
        final JSONArray array = setting(folderId).array(account);
        for (int i = 0; i < array.length(); i++) {
            result.add(array.optLong(i));
        }
        return result;
    }

    private static void save(int account, int folderId, Set<Long> tail) {
        setting(folderId).put(account, new JSONArray(tail));
    }

    private static int serverLimit(int account, int folderId) {
        final MessagesController controller = MessagesController.getInstance(account);
        final boolean premium = UserConfig.getInstance(account).isPremium();
        if (folderId != 0) {
            return premium ? controller.maxFolderPinnedDialogsCountPremium : controller.maxFolderPinnedDialogsCountDefault;
        }
        return premium ? controller.config.maxPinnedDialogsCountPremium.get() : controller.config.maxPinnedDialogsCountDefault.get();
    }

    public static boolean onlyHere(int account, TLRPC.Dialog dialog, boolean pin) {
        final int folderId = dialog.folder_id;
        if (folderId > 1 || DialogObject.isEncryptedDialog(dialog.id)) {
            return false;
        }
        final LinkedHashSet<Long> tail = tail(account, folderId);
        if (!pin) {
            if (tail.remove(dialog.id)) {
                save(account, folderId, tail);
                return true;
            }
            return false;
        }
        int known = 0;
        for (TLRPC.Dialog item : MessagesController.getInstance(account).getDialogs(folderId)) {
            if (item.pinned && item.id != dialog.id && !(item instanceof TLRPC.TL_dialogFolder) && !DialogObject.isEncryptedDialog(item.id) && !tail.contains(item.id)) {
                known++;
            }
        }
        if (known < serverLimit(account, folderId)) {
            return false;
        }
        tail.add(dialog.id);
        save(account, folderId, tail);
        return true;
    }

    public static void cutOrder(int account, int folderId, ArrayList<TLRPC.InputDialogPeer> order, ArrayList<Long> dialogIds) {
        if (folderId > 1) {
            return;
        }
        final int limit = serverLimit(account, folderId);
        final LinkedHashSet<Long> tail = new LinkedHashSet<>();
        int position = 0;
        for (Long dialogId : dialogIds) {
            if (!DialogObject.isEncryptedDialog(dialogId) && ++position > limit) {
                tail.add(dialogId);
            }
        }
        while (order.size() > limit) {
            order.remove(order.size() - 1);
        }
        if (!tail.isEmpty() || !tail(account, folderId).isEmpty()) {
            save(account, folderId, tail);
        }
    }

    public static void restore(int account, int folderId, ArrayList<TLRPC.Dialog> fromServer, ArrayList<Long> keep) {
        final LinkedHashSet<Long> tail = tail(account, folderId);
        if (tail.isEmpty()) {
            return;
        }
        for (TLRPC.Dialog dialog : fromServer) {
            tail.remove(dialog.id);
        }
        final MessagesController controller = MessagesController.getInstance(account);
        for (Long dialogId : tail) {
            final TLRPC.Dialog dialog = controller.dialogs_dict.get(dialogId);
            if (dialog != null && dialog.folder_id == folderId) {
                fromServer.add(dialog);
            } else if (dialog == null) {
                keep.add(dialogId);
            }
        }
        save(account, folderId, tail);
    }

    public static boolean isLocal(int account, TLRPC.Dialog dialog) {
        return !dialog.pinned && !(dialog instanceof TLRPC.TL_dialogFolder) && dialog.folder_id <= 1 && tail(account, dialog.folder_id).contains(dialog.id);
    }

    public static void patch(int account, TLRPC.Dialog current, TLRPC.Dialog received) {
        if (current.pinned && isLocal(account, received)) {
            received.pinned = true;
            received.pinnedNum = current.pinnedNum;
        }
    }
}
