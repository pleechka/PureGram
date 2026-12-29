package org.puregram.ui;

import org.puregram.core.Peers;
import org.puregram.core.PureStrings;
import org.puregram.core.Setting;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.UsersSelectActivity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public final class PeerPicker {

    public interface Callback {
        void onChosen(Set<Long> peers);
    }

    private PeerPicker() {
    }

    public static void open(BaseFragment fragment, String title, Set<Long> selected, Callback callback) {
        final UsersSelectActivity picker = new UsersSelectActivity(true, new ArrayList<>(selected), 0);
        picker.noChatTypes = true;
        picker.allowSelf = false;
        picker.pureTitle = title;
        picker.setDelegate((ids, flags) -> callback.onChosen(Collections.unmodifiableSet(new HashSet<>(ids))));
        fragment.presentFragment(picker);
    }

    public static void open(BaseFragment fragment, String title, Setting.LongSet setting) {
        final int account = fragment.getCurrentAccount();
        open(fragment, title, setting.get(account), peers -> setting.set(account, peers));
    }

    public static void addRows(PureScreen screen, Rows rows, Setting.LongSet setting, String title, CharSequence addTitle) {
        final int account = screen.getCurrentAccount();
        rows.action(addTitle, null, () -> open(screen, title, setting)).icon(R.drawable.msg_contact_add);
        for (Long peer : new ArrayList<>(setting.get(account))) {
            rows.peer(peer, null, () -> screen.confirm(Peers.name(account, peer), PureStrings.get("menu.peers.remove") + "?", PureStrings.get("menu.peers.remove"), true, () -> setting.put(account, peer, false)));
        }
    }
}
