package org.puregram.ui;

import org.puregram.core.Peers;
import org.puregram.ghost.GhostScreens;
import org.puregram.people.PeopleScreens;
import org.puregram.security.SecurityScreens;
import org.puregram.spy.SpyScreens;

public class ChatScreen extends PureScreen {

    private final long dialogId;

    public ChatScreen(long dialogId) {
        this.dialogId = dialogId;
    }

    @Override
    public CharSequence getTitle() {
        return Peers.name(currentAccount, dialogId);
    }

    @Override
    public void build(Rows rows) {
        PeopleScreens.buildChat(this, rows, dialogId);
        GhostScreens.buildChat(this, rows, dialogId);
        SpyScreens.buildChat(this, rows, dialogId);
        SecurityScreens.buildChat(this, rows, dialogId);
    }
}
