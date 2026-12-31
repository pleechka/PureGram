package org.puregram.ghost;

import android.util.Log;

import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.tgnet.tl.TL_phone;
import org.telegram.tgnet.tl.TL_stories;

import java.util.ArrayList;

/** Tries the online guard on an invented server, for the self check. */
public final class GhostCheck {

    private static final class Fake implements GhostOnline.Server {
        boolean connected;
        boolean inFront = true;
        boolean hides = true;
        boolean stubborn;
        boolean online;
        int asked;

        @Override
        public boolean connected() {
            return connected;
        }

        @Override
        public boolean inFront() {
            return inFront;
        }

        @Override
        public boolean hides() {
            return hides;
        }

        @Override
        public void ask(Utilities.Callback<Boolean> answer) {
            asked++;
            Utilities.stageQueue.postRunnable(() -> answer.run(online), 50);
        }

        @Override
        public void offline(Runnable done) {
            Utilities.stageQueue.postRunnable(() -> {
                online &= stubborn;
                done.run();
            }, 50);
        }
    }

    private final String tag;
    private final Fake server = new Fake();
    private final GhostOnline guard = new GhostOnline(server);
    private long time;

    private GhostCheck(String tag) {
        this.tag = tag;
    }

    public static void start(String tag, Runnable done) {
        new GhostCheck(tag).run(done);
    }

    private void at(long after, Runnable action) {
        Utilities.stageQueue.postRunnable(action, time += after);
    }

    private void expect(String what, boolean right) {
        if (right) {
            Log.i(tag, "GHOST " + what);
        } else {
            Log.e(tag, "FAIL ghost " + what);
        }
    }

    private void run(Runnable done) {
        activity(true, new TLRPC.TL_messages_sendMessage(), new TLRPC.TL_messages_sendReaction(), new TLRPC.TL_channels_joinChannel(), new TLRPC.TL_contacts_addContact(), new TL_phone.requestCall(), new TL_stories.TL_stories_sendStory());
        activity(false, new TLRPC.TL_messages_getHistory(), new TLRPC.TL_messages_search(), new TL_account.updateStatus(), new TLRPC.TL_users_getUsers(), new TLRPC.TL_updates_getDifference(), new TL_phone.getCallConfig(), new TL_stories.TL_stories_getAllStories());
        plan();
        reactions();
        at(0, () -> {
            server.online = true;
            guard.update();
            guard.soon();
        });
        at(1500, () -> {
            expect("asks nothing without a network", server.asked == 0);
            server.connected = true;
            guard.update();
        });
        at(1000, () -> {
            expect("is offline right after connecting", !server.online);
            server.online = true;
        });
        at(2500, () -> {
            expect("notices an online that comes later", !server.online);
            server.online = true;
            guard.soon();
        });
        at(1700, () -> {
            expect("is offline after an activity", !server.online);
            server.online = true;
            server.inFront = false;
            guard.update();
        });
        at(600, () -> {
            expect("is offline after leaving the screen", !server.online);
            server.online = true;
            guard.soon();
        });
        at(1700, () -> {
            expect("is offline after an activity in the background", !server.online);
            server.hides = false;
            server.inFront = true;
            server.online = true;
            guard.update();
            guard.soon();
        });
        at(1700, () -> {
            expect("leaves online alone without ghost mode", server.online);
            server.connected = false;
            guard.update();
            done.run();
        });
    }

    private void activity(boolean right, TLObject... requests) {
        for (TLObject request : requests) {
            expect((right ? "counts " : "does not count ") + request.getClass().getSimpleName(), GhostOnline.isActivity(request) == right);
        }
    }

    private void reactions() {
        final long friend = 5000000002L;
        GhostReads.pretendStale(0, friend, 5);
        expect("takes off the reactions seen before", patched(friend) == 0);
        expect("keeps the new reactions", patched(friend) == 3);
    }

    private static int patched(long dialogId) {
        final TLRPC.TL_dialog dialog = new TLRPC.TL_dialog();
        dialog.peer = new TLRPC.TL_peerUser();
        dialog.peer.user_id = dialogId;
        dialog.top_message = 5;
        dialog.unread_reactions_count = 3;
        final ArrayList<TLRPC.Dialog> dialogs = new ArrayList<>();
        dialogs.add(dialog);
        GhostReads.patchDialogs(0, dialogs);
        return dialog.unread_reactions_count;
    }

    private void plan() {
        final GhostOnline quiet = new GhostOnline(server);
        final long[] expected = {2000, 4000, 8000, 15000, 30000, 30000};
        boolean right = true;
        for (long delay : expected) {
            right &= quiet.next(false, false) == delay;
        }
        right &= quiet.next(true, false) == 2000 && quiet.next(false, false) == 4000;
        final GhostOnline patient = new GhostOnline(server);
        for (int i = 1; i <= 12; i++) {
            right &= (patient.next(true, true) == 120000) == (i >= 10);
        }
        right &= patient.next(true, false) == 2000;
        expect("looks often at first and rarely later", right);
    }
}
