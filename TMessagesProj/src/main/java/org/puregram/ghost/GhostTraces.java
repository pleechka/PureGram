package org.puregram.ghost;

import android.app.Activity;
import android.content.Context;

import org.puregram.core.PureStrings;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stories;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Stories.StoriesController;

import java.util.ArrayList;

public final class GhostTraces {

    private static boolean callConfirmed;
    private static boolean storiesConfirmed;

    private GhostTraces() {
    }

    public static boolean asksBeforeCall(Activity activity, TLRPC.User user, boolean video, Runnable proceed) {
        if (callConfirmed) {
            callConfirmed = false;
            return false;
        }
        if (!GhostSettings.confirmCalls.get() || activity == null || user == null) {
            return false;
        }
        final String name = UserObject.getFirstName(user);
        new AlertDialog.Builder(activity)
            .setTitle(PureStrings.get(video ? "ghostMode.call.confirmVideo" : "ghostMode.call.confirmAudio", "name", name))
            .setPositiveButton(PureStrings.get("ghostMode.call.call"), (dialog, which) -> {
                callConfirmed = true;
                proceed.run();
                callConfirmed = false;
            })
            .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
            .show();
        return true;
    }

    public static boolean asksBeforeStories(int account, Context context, TL_stories.StoryItem item, ArrayList<Long> peers, int position, StoriesController.StoriesList list, TL_stories.PeerStories stories, Runnable proceed) {
        if (storiesConfirmed) {
            storiesConfirmed = false;
            return false;
        }
        if (!GhostSettings.warnBeforeStories.get()) {
            return false;
        }
        long dialogId = 0;
        if (peers != null && position >= 0 && position < peers.size()) {
            dialogId = peers.get(position);
        } else if (stories != null && stories.peer != null) {
            dialogId = DialogObject.getPeerDialogId(stories.peer);
        } else if (list != null) {
            dialogId = list.dialogId;
        } else if (item != null) {
            dialogId = item.dialogId;
        }
        if (dialogId == UserConfig.getInstance(account).getClientUserId() || Ghost.hides(account, Ghost.STORIES, dialogId) || AndroidUtilities.findActivity(context) == null) {
            return false;
        }
        new AlertDialog.Builder(AndroidUtilities.findActivity(context))
            .setTitle(PureStrings.get("ghostMode.stories.warnTitle"))
            .setMessage(PureStrings.get("ghostMode.stories.warnText"))
            .setPositiveButton(PureStrings.get("ghostMode.stories.watch"), (dialog, which) -> {
                storiesConfirmed = true;
                proceed.run();
                storiesConfirmed = false;
            })
            .setNegativeButton(PureStrings.get("ghostMode.stories.close"), null)
            .show();
        return true;
    }

    public static boolean hidesPhone(TLRPC.User user) {
        return user != null && user.self && GhostSettings.hidePhone.get() && !org.puregram.profile.Spoof.replacesPhone(user);
    }
}
