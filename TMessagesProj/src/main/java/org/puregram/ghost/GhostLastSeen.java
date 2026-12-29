package org.puregram.ghost;

import static org.puregram.core.PureStrings.get;

import org.puregram.ui.PureScreen;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.Vector;
import org.telegram.ui.ActionBar.AlertDialog;

final class GhostLastSeen {

    private GhostLastSeen() {
    }

    static void ask(PureScreen screen) {
        final int account = screen.getCurrentAccount();
        final long userId = UserConfig.getInstance(account).getClientUserId();
        final TLRPC.TL_users_getUsers request = new TLRPC.TL_users_getUsers();
        request.id.add(new TLRPC.TL_inputUserSelf());
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            TLRPC.User self = null;
            if (response instanceof Vector) {
                for (Object object : ((Vector<?>) response).objects) {
                    if (object instanceof TLRPC.User && ((TLRPC.User) object).id == userId) {
                        self = (TLRPC.User) object;
                    }
                }
            }
            if (screen.getParentActivity() == null) {
                return;
            }
            if (self == null || self.status == null) {
                screen.toast(get("ghostMode.action.failed"));
                return;
            }
            final StringBuilder text = new StringBuilder(get("ghostMode.lastSeen.server", "status", LocaleController.formatUserStatus(account, self)));
            if (self.status instanceof TLRPC.TL_userStatusOnline && self.status.expires > ConnectionsManager.getInstance(account).getCurrentTime()) {
                text.append("\n\n").append(get("ghostMode.lastSeen.otherDevice"));
            }
            text.append("\n\n").append(get("ghostMode.lastSeen.privacyNote"));
            screen.showDialog(new AlertDialog.Builder(screen.getParentActivity(), screen.getResourceProvider())
                .setTitle(get("android.ghostMode.lastSeen"))
                .setMessage(text)
                .setPositiveButton(LocaleController.getString(R.string.OK), null)
                .create());
        }));
    }
}
