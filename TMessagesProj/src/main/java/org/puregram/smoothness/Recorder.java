package org.puregram.smoothness;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.Display;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONException;
import org.puregram.core.Setting;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ArticleViewer;
import org.telegram.ui.CallLogActivity;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.ChatAttachAlert;
import org.telegram.ui.Components.ForegroundDetector;
import org.telegram.ui.ContactsActivity;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.PhotoViewer;
import org.telegram.ui.ProfileActivity;
import org.telegram.ui.SettingsActivity;
import org.telegram.ui.Stories.StoryViewer;
import org.telegram.ui.ViewPagerActivity;
import org.telegram.ui.bots.BotWebViewSheet;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.LockSupport;

public final class Recorder {

    public static final Setting.Bool enabled = new Setting.Bool("smoothness.isEnabled", false);
    public static final Setting.Num enabledAt = new Setting.Num("smoothness.enabledAt", 0.0);
    public static final Setting.Bool counter = new Setting.Bool("smoothness.showsCounter", false);

    static {
        enabled.exported = false;
        enabledAt.exported = false;
        counter.exported = false;
    }

    private static final long MILLISECOND = 1_000_000L;
    private static final long AFTER_TOUCH = 1500 * MILLISECOND;
    private static final long AFTER_SCROLL = 400 * MILLISECOND;
    private static final long AFTER_SCREEN = 1000 * MILLISECOND;
    private static final long AFTER_RETURN = 5000 * MILLISECOND;
    private static final long OPENING = 700 * MILLISECOND;
    private static final long LAUNCH = 3000 * MILLISECOND;
    private static final long WRITE = 20000 * MILLISECOND;
    private static final long PAUSE = 50 * MILLISECOND;
    private static final long SAMPLE = 4 * MILLISECOND;
    private static final long PING = 100;
    private static final double MAXIMUM = 2 * 24 * 60 * 60 * 1000.0;

    private static Recorder current;
    private static boolean listening;
    private static final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Choreographer.FrameCallback callback = this::onFrame;
    private final Runnable ping = this::onPing;
    private final Recording recording = new Recording();
    private final DispatchQueue writer = new DispatchQueue("puregramSmoothness");
    private final Sampler sampler = new Sampler();
    private final HashMap<String, Recording.Stats> stats = new HashMap<>();
    private final long startedAt = System.nanoTime();

    private WeakReference<LaunchActivity> activity = new WeakReference<>(null);
    private WeakReference<RecyclerView> list = new WeakReference<>(null);
    private CounterView counterView;

    private boolean visible;
    private boolean posted;
    private boolean finger;
    private long activeUntil;
    private long writtenAt = startedAt;
    private long lastFrame;
    private long lastNow = startedAt;
    private long lastCpu;
    private long interval = 16_666_667L;
    private long lastInterval = interval;
    private long intervalAt;
    private long visibleSince;
    private double foreground;
    private long pingAt;

    private boolean launching;
    private long launchUntil;
    private String screen = "launch";
    private String previousScreen;
    private long screenChangedAt;
    private int ticksToScreen;

    public static void attach(LaunchActivity activity) {
        if (!listening) {
            listening = true;
            if (ForegroundDetector.getInstance() != null) {
                ForegroundDetector.getInstance().addListener(new ForegroundDetector.Listener() {
                    @Override
                    public void onBecameForeground() {
                        if (current != null) {
                            current.setVisible(true);
                        }
                    }

                    @Override
                    public void onBecameBackground() {
                        if (current != null) {
                            current.setVisible(false);
                        }
                    }
                });
            }
        }
        if (!enabled.get()) {
            return;
        }
        if (isOverdue()) {
            enabled.set(false);
            return;
        }
        if (current == null) {
            current = new Recorder(true);
        }
        current.setActivity(activity);
        if (ForegroundDetector.getInstance() != null && ForegroundDetector.getInstance().isForeground()) {
            current.setVisible(true);
        }
    }

    static void setEnabled(boolean value) {
        if (enabled.get() == value) {
            return;
        }
        enabled.set(value);
        if (value) {
            enabledAt.set((double) System.currentTimeMillis());
            begin();
        } else if (current != null) {
            current.stop();
            current = null;
        }
    }

    static void setCounter(boolean value) {
        counter.set(value);
        if (current != null) {
            current.updateCounter();
        }
    }

    private static void begin() {
        current = new Recorder(false);
        current.setActivity(LaunchActivity.instance);
        current.setVisible(true);
    }

    static void removeAll(Runnable done) {
        final boolean running = current != null;
        final DispatchQueue queue = running ? current.writer : null;
        if (running) {
            current.stop();
            current = null;
        }
        final Runnable remove = () -> {
            Recording.removeAll();
            AndroidUtilities.runOnUIThread(() -> {
                if (running && current == null && enabled.get()) {
                    begin();
                }
                done.run();
            });
        };
        if (queue != null) {
            queue.postRunnable(remove);
        } else {
            org.telegram.messenger.Utilities.globalQueue.postRunnable(remove);
        }
    }

    static void write(Runnable done) {
        if (current == null) {
            done.run();
        } else {
            current.save(done);
        }
    }

    static void listen(Runnable listener) {
        listeners.addIfAbsent(listener);
    }

    static void unlisten(Runnable listener) {
        listeners.remove(listener);
    }

    public static void onTouch(LaunchActivity activity, MotionEvent event) {
        if (current != null) {
            current.touched(activity, event);
        }
    }

    private static boolean isOverdue() {
        return System.currentTimeMillis() - enabledAt.get() > MAXIMUM;
    }

    private Recorder(boolean atLaunch) {
        if (atLaunch && Build.VERSION.SDK_INT >= 24) {
            launching = SystemClock.uptimeMillis() - Process.getStartUptimeMillis() < 10_000;
        }
        launchUntil = startedAt + 30_000 * MILLISECOND;
        sampler.start();
        writer.postRunnable(Recording::removeOldest);
    }

    private void setActivity(LaunchActivity value) {
        if (value == null) {
            return;
        }
        activity = new WeakReference<>(value);
        try {
            final Display display = value.getWindowManager().getDefaultDisplay();
            float rate = display.getRefreshRate();
            for (Display.Mode mode : display.getSupportedModes()) {
                rate = Math.max(rate, mode.getRefreshRate());
            }
            final ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
            ((ActivityManager) value.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(memory);
            recording.about.put("app", BuildVars.BUILD_VERSION_STRING).put("build", org.telegram.messenger.SharedConfig.buildVersion() / 10).put("system", Build.VERSION.RELEASE)
                .put("device", Build.MANUFACTURER + " " + Build.MODEL).put("rate", Math.round(rate / 5) * 5).put("cores", Runtime.getRuntime().availableProcessors()).put("memory", memory.totalMem >> 20);
        } catch (JSONException e) {
            FileLog.e(e);
        }
        handler.post(this::updateCounter);
    }

    private void setVisible(boolean value) {
        if (visible == value) {
            return;
        }
        visible = value;
        final long now = System.nanoTime();
        if (value) {
            visibleSince = now;
            extend(now, launching ? 10_000 * MILLISECOND : AFTER_RETURN);
        } else {
            foreground += (now - visibleSince) / (double) MILLISECOND;
            finger = false;
            rest();
            sampler.expect(0);
            handler.removeCallbacks(ping);
            save(null);
        }
    }

    private void stop() {
        if (visible) {
            setVisible(false);
        } else {
            save(null);
        }
        sampler.finish();
        updateCounter();
        writer.postRunnable(() -> Looper.myLooper().quitSafely());
    }

    private void save(Runnable done) {
        final long now = System.nanoTime();
        writtenAt = now;
        final ArrayList<Recording.Stats> copy = new ArrayList<>();
        for (Recording.Stats value : stats.values()) {
            copy.add(new Recording.Stats(value.screen, value.motion).merge(value));
        }
        final double seen = foreground + (visible ? (now - visibleSince) / (double) MILLISECOND : 0);
        writer.postRunnable(() -> {
            recording.stats = copy;
            recording.foreground = seen;
            if (!copy.isEmpty()) {
                recording.save();
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (done != null) {
                    done.run();
                }
                for (Runnable listener : listeners) {
                    listener.run();
                }
            });
        });
    }

    private void extend(long now, long duration) {
        activeUntil = Math.max(activeUntil, now + duration);
        if (visible && !posted) {
            handler.removeCallbacks(ping);
            lastFrame = 0;
            lastNow = now;
            post(now);
        }
    }

    private void post(long now) {
        posted = true;
        sampler.expect(now + interval * 3 / 2);
        Choreographer.getInstance().postFrameCallback(callback);
    }

    private void rest() {
        if (posted) {
            posted = false;
            Choreographer.getInstance().removeFrameCallback(callback);
        }
        lastFrame = 0;
        if (counterView != null) {
            counterView.rest();
        }
    }

    private void schedulePing() {
        pingAt = System.nanoTime() + PING * MILLISECOND;
        sampler.expect(pingAt + 20 * MILLISECOND);
        handler.postDelayed(ping, PING);
    }

    private void onPing() {
        if (!visible || posted || current != this) {
            return;
        }
        final long now = System.nanoTime();
        if (now - pingAt >= PAUSE) {
            updateScreen(now, true);
            final double length = (now - pingAt) / (double) MILLISECOND;
            stats("idle").jerk(length);
            hitch("idle", length, 0, 0, 0, pingAt, now);
        }
        if (!posted) {
            schedulePing();
        }
    }

    private void onFrame(long time) {
        posted = false;
        if (!visible || current != this) {
            return;
        }
        final long now = System.nanoTime();
        final long cpu = Debug.threadCpuTimeNanos();
        updateScreen(now, false);
        final boolean scrolling = isScrolling();
        final String motion = motion(now, scrolling);
        if (now - intervalAt > 500 * MILLISECOND) {
            intervalAt = now;
            final Activity owner = activity.get();
            final float rate = owner == null ? 0 : owner.getWindowManager().getDefaultDisplay().getRefreshRate();
            if (rate >= 20) {
                interval = (long) (1_000_000_000.0 / rate);
            }
        }
        if (launching && recording.launch == 0 && !"launch".equals(screen) && Build.VERSION.SDK_INT >= 24) {
            recording.launch = SystemClock.uptimeMillis() - Process.getStartUptimeMillis();
            launchUntil = now + LAUNCH;
            hitch("launch", (now - startedAt) / (double) MILLISECOND, 0, 0, 0, startedAt, now);
        }
        final long expected = Math.max(interval, lastInterval);
        lastInterval = interval;
        if (lastFrame != 0 && time > lastFrame) {
            final long duration = time - lastFrame;
            final int count = Math.max(1, Math.round(duration / (float) expected));
            stats(motion).add(duration / (double) MILLISECOND, expected / (double) MILLISECOND, count);
            if (count > 1) {
                hitch(motion, duration / (double) MILLISECOND, expected / (double) MILLISECOND, count - 1, (cpu - lastCpu) / (double) MILLISECOND, lastNow, now);
            }
            if (counterView != null) {
                counterView.add(duration / (double) MILLISECOND, count);
            }
        }
        lastFrame = time;
        lastNow = now;
        lastCpu = cpu;
        if (scrolling) {
            activeUntil = Math.max(activeUntil, now + AFTER_SCROLL);
        }
        if (now > activeUntil && !finger) {
            rest();
            schedulePing();
        } else {
            post(now);
        }
        if (now - writtenAt > WRITE && !scrolling && !finger) {
            save(null);
            if (isOverdue()) {
                setEnabled(false);
            }
        }
    }

    private Recording.Stats stats(String motion) {
        final String key = screen + "|" + motion;
        Recording.Stats result = stats.get(key);
        if (result == null) {
            result = new Recording.Stats(screen, motion);
            stats.put(key, result);
        }
        return result;
    }

    private void hitch(String motion, double length, double frame, int lost, double cpu, long from, long to) {
        final Recording.Hitch hitch = new Recording.Hitch();
        hitch.at = (to - startedAt) / (double) MILLISECOND / 1000;
        hitch.screen = screen;
        hitch.from = screenChangedAt != 0 && to - screenChangedAt < OPENING ? previousScreen : null;
        hitch.motion = motion;
        hitch.length = length;
        hitch.interval = frame;
        hitch.lost = lost;
        hitch.cpu = cpu;
        final List<Recording.Sample> samples = sampler.take(from, to);
        writer.postRunnable(() -> recording.add(hitch, samples));
    }

    private boolean isScrolling() {
        final RecyclerView view = list.get();
        return view != null && view.getScrollState() != RecyclerView.SCROLL_STATE_IDLE;
    }

    private String motion(long now, boolean scrolling) {
        if (launching && now < launchUntil) {
            return "launch";
        }
        if (screenChangedAt != 0 && now - screenChangedAt < OPENING) {
            return "opening";
        }
        return scrolling ? "scroll" : finger ? "finger" : "settling";
    }

    private void touched(LaunchActivity owner, MotionEvent event) {
        final long now = System.nanoTime();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                finger = true;
                list = new WeakReference<>(find(owner.getWindow().getDecorView(), (int) event.getRawX(), (int) event.getRawY()));
                final long delay = SystemClock.uptimeMillis() - event.getEventTime();
                if (delay >= 0 && delay < 10_000) {
                    updateScreen(now, true);
                    stats("finger").touch(delay);
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                finger = false;
                break;
        }
        extend(now, AFTER_TOUCH);
    }

    private static RecyclerView find(View view, int x, int y) {
        final Rect rect = new Rect();
        if (view.getVisibility() != View.VISIBLE || !view.getGlobalVisibleRect(rect) || !rect.contains(x, y)) {
            return null;
        }
        if (view instanceof ViewGroup) {
            final ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                final RecyclerView found = find(group.getChildAt(i), x, y);
                if (found != null) {
                    return found;
                }
            }
        }
        return view instanceof RecyclerView && view.canScrollVertically(1) | view.canScrollVertically(-1) ? (RecyclerView) view : null;
    }

    private void updateScreen(long now, boolean force) {
        if (!force && --ticksToScreen > 0) {
            return;
        }
        ticksToScreen = 4;
        final String name = name(LaunchActivity.getLastFragment());
        if (name != null && !name.equals(screen)) {
            previousScreen = screen;
            screen = name;
            screenChangedAt = now;
            activeUntil = Math.max(activeUntil, now + AFTER_SCREEN);
        }
    }

    private static String name(BaseFragment fragment) {
        if (fragment == null) {
            return null;
        }
        if (PhotoViewer.hasInstance() && PhotoViewer.getInstance().isVisible()) {
            return "media";
        }
        if (ArticleViewer.hasInstance() && ArticleViewer.getInstance().isVisible()) {
            return "browser";
        }
        if (fragment.sheetsStack != null && !fragment.sheetsStack.isEmpty()) {
            final Object sheet = fragment.sheetsStack.get(fragment.sheetsStack.size() - 1);
            if (sheet instanceof StoryViewer) {
                return "stories";
            }
            return sheet instanceof BotWebViewSheet ? "miniApp" : "browser";
        }
        final Dialog dialog = fragment.getVisibleDialog();
        if (dialog != null && dialog.isShowing()) {
            return dialog instanceof ChatAttachAlert ? "attachments" : "menu";
        }
        if (fragment instanceof ViewPagerActivity) {
            final BaseFragment tab = ((ViewPagerActivity) fragment).getCurrentVisibleFragment();
            if (tab != null && tab != fragment) {
                return name(tab);
            }
        }
        if (fragment instanceof ChatActivity) {
            return "chat";
        }
        if (fragment instanceof DialogsActivity) {
            return "chatList";
        }
        if (fragment instanceof ProfileActivity) {
            return "profile";
        }
        if (fragment instanceof ContactsActivity) {
            return "contacts";
        }
        if (fragment instanceof CallLogActivity) {
            return "calls";
        }
        if (fragment instanceof org.puregram.spy.FeedScreen) {
            return "news";
        }
        if (fragment instanceof SettingsActivity || fragment instanceof org.puregram.ui.PureScreen) {
            return "settings";
        }
        return "list";
    }

    private void updateCounter() {
        if (counterView != null) {
            if (counterView.getParent() instanceof ViewGroup) {
                ((ViewGroup) counterView.getParent()).removeView(counterView);
            }
            counterView = null;
        }
        final LaunchActivity owner = activity.get();
        if (owner == null || current != this || !counter.get()) {
            return;
        }
        final View decor = owner.getWindow().getDecorView();
        if (decor instanceof ViewGroup) {
            counterView = new CounterView(owner);
            ((ViewGroup) decor).addView(counterView, counterView.place());
        }
    }

    private static final class Sampler extends Thread {

        private static final int LIMIT = 3000;

        private final Thread main = Looper.getMainLooper().getThread();
        private final ArrayDeque<Recording.Sample> samples = new ArrayDeque<>();
        private volatile long deadline;
        private volatile boolean finished;

        Sampler() {
            super("puregramSampler");
            setDaemon(true);
        }

        void expect(long time) {
            final boolean resting = deadline == 0;
            deadline = time;
            if (resting && time != 0) {
                LockSupport.unpark(this);
            }
        }

        void finish() {
            finished = true;
            LockSupport.unpark(this);
        }

        List<Recording.Sample> take(long from, long to) {
            final ArrayList<Recording.Sample> result = new ArrayList<>();
            synchronized (samples) {
                while (!samples.isEmpty() && samples.peekFirst().time <= to) {
                    final Recording.Sample sample = samples.pollFirst();
                    if (sample.time >= from) {
                        result.add(sample);
                    }
                }
            }
            return result;
        }

        @Override
        public void run() {
            while (!finished) {
                final long expected = deadline;
                final long now = System.nanoTime();
                if (expected == 0) {
                    LockSupport.park(this);
                } else if (now < expected) {
                    LockSupport.parkNanos(this, expected - now);
                } else {
                    final StackTraceElement[] trace = main.getStackTrace();
                    final boolean waiting = main.getState() != State.RUNNABLE || trace.length > 0 && "nativePollOnce".equals(trace[0].getMethodName());
                    synchronized (samples) {
                        samples.addLast(new Recording.Sample(now, trace, waiting));
                        if (samples.size() > LIMIT) {
                            samples.removeFirst();
                        }
                    }
                    LockSupport.parkNanos(this, SAMPLE);
                }
            }
        }
    }
}
