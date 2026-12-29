package org.puregram.history;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;

import java.util.List;

public final class Walk {

    public enum State {RUNNING, PAUSED, FAILED, FINISHED}

    public interface Receiver {
        void received(History history, List<TLRPC.Message> messages);
    }

    private final int account;
    private final long dialogId;
    private final int since;
    private final boolean media;
    private final Receiver receiver;
    private final Utilities.Callback<State> onState;

    private volatile int run;
    private volatile State state = State.PAUSED;
    private History history;
    private long[] sources;
    private int source;
    private int cursor;

    public Walk(int account, long dialogId, int since, boolean media, Receiver receiver, Utilities.Callback<State> onState) {
        this.account = account;
        this.dialogId = dialogId;
        this.since = since;
        this.media = media;
        this.receiver = receiver;
        this.onState = onState;
    }

    public State state() {
        return state;
    }

    public void start() {
        if (state == State.RUNNING || state == State.FINISHED) {
            return;
        }
        final int number = ++run;
        set(State.RUNNING);
        new Thread(() -> {
            State result;
            try {
                synchronized (Walk.this) {
                    result = walk(number) ? State.FINISHED : null;
                }
            } catch (History.Failure e) {
                result = e.stopped ? null : State.FAILED;
            } catch (Exception e) {
                FileLog.e(e);
                result = State.FAILED;
            }
            final State finalResult = result;
            AndroidUtilities.runOnUIThread(() -> {
                if (finalResult != null && run == number) {
                    set(finalResult);
                }
            });
        }, "puregram-history").start();
    }

    public void pause() {
        if (state == State.RUNNING) {
            run++;
            set(State.PAUSED);
        }
    }

    private void set(State value) {
        state = value;
        onState.run(value);
    }

    private boolean walk(int number) throws History.Failure {
        final History.Stop stop = () -> run != number;
        if (sources == null) {
            final long migrated = media || new History(account, dialogId, stop).isLocal() ? 0 : History.migratedFrom(account, dialogId, stop);
            sources = migrated == 0 ? new long[]{dialogId} : new long[]{dialogId, migrated};
        }
        for (; source < sources.length; source++, cursor = 0) {
            final History previous = history;
            history = new History(account, sources[source], stop);
            if (previous != null) {
                history.users.putAll(previous.users);
                history.chats.putAll(previous.chats);
            }
            while (true) {
                final History.Page page = history.isLocal() ? history.local(cursor, false) : media ? history.olderMedia(cursor) : history.older(cursor);
                if (stop.stopped()) {
                    return false;
                }
                int count = 0;
                while (count < page.messages.size() && page.messages.get(count).date >= since) {
                    count++;
                }
                if (count > 0) {
                    receiver.received(history, page.messages.subList(0, count));
                }
                if (page.end || count < page.messages.size()) {
                    break;
                }
                cursor = history.isLocal() ? cursor + page.messages.size() : page.messages.get(page.messages.size() - 1).id;
            }
        }
        return true;
    }
}
