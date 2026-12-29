package org.puregram.calls;

import static org.puregram.core.PureStrings.get;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.TrafficStats;
import android.os.Process;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.voip.VoIPService;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;

public final class CallOverlay extends FrameLayout {

    private final boolean group;
    private final LinearLayout chips;
    private final TextView recordChip;
    private final TextView silentChip;
    private final ImageView soundButton;
    private final HorizontalScrollView soundPanel;
    private final LinearLayout soundList;
    private final ImageView maskButton;
    private final org.puregram.camera.MaskChips maskPanel;
    private final TextView cameraChip;
    private final Runnable tick = this::tick;
    private StatsPanel stats;
    private TextView playing;
    private int playRequest;
    private int topInset;
    private int bottomInset;
    private int bars = -1;
    private boolean ended;
    private boolean controls = true;

    public CallOverlay(Context context, boolean group) {
        super(context);
        this.group = group;
        setClipChildren(false);

        chips = new LinearLayout(context);
        recordChip = chip(context, get("calls.overlay.recording"), 0xFFFF453A);
        silentChip = chip(context, get("calls.overlay.silentMute"), 0xFFFFB340);
        chips.addView(recordChip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 24, 0, 0, 6, 0));
        chips.addView(silentChip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 24, 0, 0, 6, 0));
        cameraChip = chip(context, get("cameraMasks.virtualCamera.enabled"), 0xFF64D2FF);
        chips.addView(cameraChip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 24));
        addView(chips, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 24, Gravity.LEFT | Gravity.TOP, 16, 0, 0, 0));

        soundButton = new ImageView(context);
        soundButton.setImageResource(R.drawable.msg_filled_data_music);
        soundButton.setScaleType(ImageView.ScaleType.CENTER);
        soundButton.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        soundButton.setContentDescription(get("calls.menu.soundboard"));
        soundButton.setOnClickListener(v -> toggleSounds());
        addView(soundButton, LayoutHelper.createFrame(44, 44, Gravity.RIGHT | (group ? Gravity.BOTTOM : Gravity.TOP), 0, 0, 12, 0));

        maskButton = new ImageView(context);
        maskButton.setImageResource(R.drawable.msg_mask);
        maskButton.setScaleType(ImageView.ScaleType.CENTER);
        maskButton.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
        maskButton.setContentDescription(get("cameraMasks.masks.title"));
        maskButton.setOnClickListener(v -> toggleMasks());
        addView(maskButton, LayoutHelper.createFrame(44, 44, Gravity.RIGHT | (group ? Gravity.BOTTOM : Gravity.TOP), 0, 0, 12, 0));

        soundList = new LinearLayout(context);
        soundList.setPadding(dp(10), dp(10), dp(10), dp(10));
        soundPanel = new HorizontalScrollView(context);
        soundPanel.setHorizontalScrollBarEnabled(false);
        soundPanel.setBackground(Theme.createRoundRectDrawable(dp(18), 0xB3000000));
        soundPanel.setClipToOutline(true);
        soundPanel.addView(soundList);
        soundPanel.setVisibility(GONE);
        addView(soundPanel, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 56, group ? Gravity.BOTTOM : Gravity.TOP, 12, 0, 12, 0));

        final VoIPService service = VoIPService.getSharedInstance();
        maskPanel = new org.puregram.camera.MaskChips(context, service == null ? org.telegram.messenger.UserConfig.selectedAccount : service.getAccount());
        maskPanel.setVisibility(GONE);
        addView(maskPanel, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 64, group ? Gravity.BOTTOM : Gravity.TOP, 12, 0, 12, 0));

        place();
        Calls.addOverlay(this);
        update();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        tick();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(tick);
    }

    private void tick() {
        removeCallbacks(tick);
        updateMasks();
        postDelayed(tick, 1000);
    }

    private void updateMasks() {
        final VoIPService service = VoIPService.getSharedInstance();
        final boolean camera = service != null && !ended && service.getVideoState(false) == org.telegram.messenger.voip.Instance.VIDEO_STATE_ACTIVE;
        final boolean virtual = camera && org.puregram.camera.VirtualCapturer.isShowing();
        final boolean masks = camera && !virtual && controls && org.puregram.camera.Masks.available(service.getAccount(), true);
        cameraChip.setVisibility(virtual ? VISIBLE : GONE);
        maskButton.setVisibility(masks ? VISIBLE : GONE);
        if (!masks) {
            maskPanel.setVisibility(GONE);
        }
        maskButton.setBackground(Theme.createCircleDrawable(dp(44), maskPanel.getVisibility() == VISIBLE ? 0x4DFFFFFF : 0x66000000));
        final int right = soundButton.getVisibility() == VISIBLE ? dp(64) : dp(12);
        final LayoutParams params = (LayoutParams) maskButton.getLayoutParams();
        if (params.rightMargin != right) {
            params.rightMargin = right;
            maskButton.setLayoutParams(params);
        }
    }

    private void toggleMasks() {
        if (maskPanel.getVisibility() == VISIBLE) {
            maskPanel.setVisibility(GONE);
        } else {
            soundPanel.setVisibility(GONE);
            maskPanel.fill();
            maskPanel.setVisibility(VISIBLE);
            maskPanel.setAlpha(0);
            maskPanel.animate().alpha(1).setDuration(180).start();
        }
        update();
    }

    private static TextView chip(Context context, String text, int color) {
        final TextView view = new TextView(context);
        view.setText(TextUtils.concat("● ", text));
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        view.setTypeface(AndroidUtilities.bold());
        view.setTextColor(Color.WHITE);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(10), 0, dp(10), 0);
        view.setBackground(Theme.createRoundRectDrawable(dp(12), 0x73000000));
        final android.text.SpannableString string = new android.text.SpannableString(view.getText());
        string.setSpan(new android.text.style.ForegroundColorSpan(color), 0, 1, 0);
        view.setText(string);
        return view;
    }

    public void setInsets(int top, int bottom) {
        if (topInset != top || bottomInset != bottom) {
            topInset = top;
            bottomInset = bottom;
            place();
        }
    }

    private void place() {
        ((LayoutParams) chips.getLayoutParams()).topMargin = topInset + dp(58);
        final LayoutParams button = (LayoutParams) soundButton.getLayoutParams();
        final LayoutParams panel = (LayoutParams) soundPanel.getLayoutParams();
        final LayoutParams mask = (LayoutParams) maskButton.getLayoutParams();
        final LayoutParams masks = (LayoutParams) maskPanel.getLayoutParams();
        if (group) {
            button.bottomMargin = bottomInset + dp(236);
            panel.bottomMargin = bottomInset + dp(288);
        } else {
            button.topMargin = topInset + dp(112);
            panel.topMargin = topInset + dp(164);
        }
        mask.topMargin = button.topMargin;
        mask.bottomMargin = button.bottomMargin;
        masks.topMargin = panel.topMargin;
        masks.bottomMargin = panel.bottomMargin;
        requestLayout();
    }

    public void setControlsVisible(boolean visible) {
        if (controls == visible) {
            return;
        }
        controls = visible;
        if (!visible) {
            soundPanel.setVisibility(GONE);
        }
        update();
    }

    public void setSignalBars(int count) {
        bars = count;
        if (stats != null) {
            stats.refresh();
        }
    }

    public void setEnded(boolean value) {
        ended = value;
        update();
    }

    void update() {
        setVisibility(ended ? GONE : VISIBLE);
        if (group) {
            chips.setVisibility(GONE);
        } else {
            recordChip.setVisibility(Calls.isRecording() ? VISIBLE : GONE);
            silentChip.setVisibility(Calls.isSilentlyMuted() ? VISIBLE : GONE);
        }
        final boolean sounds = CallSettings.soundboard.get() && controls;
        soundButton.setVisibility(sounds ? VISIBLE : GONE);
        if (!sounds) {
            soundPanel.setVisibility(GONE);
        }
        soundButton.setBackground(Theme.createCircleDrawable(dp(44), soundPanel.getVisibility() == VISIBLE ? 0x4DFFFFFF : 0x66000000));
        updateMasks();
        final boolean statistics = CallSettings.statsOverlay.get() && !group && !ended;
        if (statistics && stats == null) {
            stats = new StatsPanel(getContext());
            addView(stats, 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
        } else if (!statistics && stats != null) {
            removeView(stats);
            stats = null;
        }
    }

    private void toggleSounds() {
        if (soundPanel.getVisibility() == VISIBLE) {
            soundPanel.setVisibility(GONE);
        } else {
            fill();
            maskPanel.setVisibility(GONE);
            soundPanel.setVisibility(VISIBLE);
            soundPanel.setAlpha(0);
            soundPanel.animate().alpha(1).setDuration(180).start();
        }
        update();
    }

    private void fill() {
        soundList.removeAllViews();
        playing = null;
        final ArrayList<Sounds.Item> items = Sounds.all();
        if (items.isEmpty()) {
            final TextView empty = new TextView(getContext());
            empty.setText(get("calls.sounds.empty"));
            empty.setTextColor(0xB3FFFFFF);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            empty.setGravity(Gravity.CENTER_VERTICAL);
            soundList.addView(empty, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 36, 8, 0, 8, 0));
            return;
        }
        for (Sounds.Item item : items) {
            final TextView view = new TextView(getContext());
            view.setText(item.title);
            view.setTextColor(Color.WHITE);
            view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            view.setSingleLine(true);
            view.setEllipsize(TextUtils.TruncateAt.END);
            view.setMaxWidth(dp(180));
            view.setGravity(Gravity.CENTER);
            view.setPadding(dp(14), 0, dp(14), 0);
            view.setBackground(chipBackground(false));
            view.setOnClickListener(v -> tap(view, item));
            soundList.addView(view, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 36, 0, 0, 8, 0));
        }
    }

    private static android.graphics.drawable.Drawable chipBackground(boolean on) {
        return Theme.createSimpleSelectorRoundRectDrawable(dp(18), on ? 0x80FFFFFF : 0x33FFFFFF, 0x59FFFFFF);
    }

    private void tap(TextView view, Sounds.Item item) {
        final int request = ++playRequest;
        CallAudio.nativeStopClip();
        final boolean same = playing == view;
        if (playing != null) {
            playing.setBackground(chipBackground(false));
            playing = null;
        }
        if (same) {
            return;
        }
        playing = view;
        view.setBackground(chipBackground(true));
        Utilities.globalQueue.postRunnable(() -> {
            final short[] samples = Sounds.load(item);
            AndroidUtilities.runOnUIThread(() -> {
                if (request != playRequest) {
                    return;
                }
                if (samples != null) {
                    CallAudio.nativePlayClip(samples, CallSettings.soundboardVolume.value(), CallSettings.soundboardDuck.get());
                }
                AndroidUtilities.runOnUIThread(() -> {
                    if (request == playRequest && playing == view) {
                        view.setBackground(chipBackground(false));
                        playing = null;
                    }
                }, samples == null ? 0 : samples.length * 1000L / Sounds.RATE);
            });
        });
    }

    private final class StatsPanel extends LinearLayout {

        private final TextView[] lines = new TextView[4];
        private final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        private float startX;
        private float startY;
        private float originX;
        private float originY;
        private boolean placed;
        private long time;
        private long received;
        private long sent;
        private int down = -1;
        private int up = -1;

        private final Runnable tick = new Runnable() {
            @Override
            public void run() {
                measureTraffic();
                refresh();
                AndroidUtilities.runOnUIThread(this, 1000);
            }
        };

        StatsPanel(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setPadding(dp(12), dp(9), dp(12), dp(10));
            setBackground(Theme.createRoundRectDrawable(dp(14), 0x8C000000));
            final TextView title = line(context);
            title.setText(get("calls.stats.title"));
            title.setTypeface(AndroidUtilities.bold());
            addView(title);
            for (int i = 0; i < lines.length; i++) {
                addView(lines[i] = line(context), LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
            }
            setMinimumWidth(dp(150));
        }

        private TextView line(Context context) {
            final TextView view = new TextView(context);
            view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            view.setTextColor(Color.WHITE);
            return view;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            time = 0;
            tick.run();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            AndroidUtilities.cancelRunOnUIThread(tick);
        }

        private void measureTraffic() {
            final long now = SystemClock.elapsedRealtime();
            final long rx = TrafficStats.getUidRxBytes(Process.myUid());
            final long tx = TrafficStats.getUidTxBytes(Process.myUid());
            if (time != 0 && now > time && rx >= received && tx >= sent) {
                down = (int) ((rx - received) * 8 / (now - time));
                up = (int) ((tx - sent) * 8 / (now - time));
            }
            time = now;
            received = rx;
            sent = tx;
        }

        void refresh() {
            final VoIPService service = VoIPService.getSharedInstance();
            final long duration = service == null ? 0 : service.getCallDuration();
            lines[0].setText(get("calls.stats.time", "value", duration <= 0 ? "--:--" : AndroidUtilities.formatShortDuration((int) (duration / 1000))));
            lines[1].setText(get("calls.stats.quality", "value", bars < 0 ? "—" : bars + "/4"));
            lines[2].setText(get("calls.stats.throughput", "down", down < 0 ? "--" : down, "up", up < 0 ? "--" : up));
            lines[3].setText(get("calls.stats.network", "value", network()));
        }

        private String network() {
            try {
                final ConnectivityManager manager = (ConnectivityManager) ApplicationLoader.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE);
                final NetworkCapabilities capabilities = manager.getNetworkCapabilities(manager.getActiveNetwork());
                if (capabilities == null) {
                    return "—";
                }
                String name = "—";
                if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    name = get("calls.stats.wifi");
                } else if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    name = get("calls.stats.cellular");
                } else if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                    name = "Ethernet";
                }
                return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ? name + " + VPN" : name;
            } catch (Exception e) {
                return "—";
            }
        }

        private void moveTo(float x, float y) {
            setTranslationX(Math.max(0, Math.min(CallOverlay.this.getWidth() - getWidth(), x)));
            setTranslationY(Math.max(topInset, Math.min(CallOverlay.this.getHeight() - bottomInset - getHeight(), y)));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            if (CallOverlay.this.getWidth() == 0) {
                return;
            }
            if (!placed) {
                placed = true;
                float x = dp(16);
                float y = topInset + dp(90);
                final String[] saved = CallSettings.statsPlace.get().split(",");
                if (saved.length == 2) {
                    try {
                        x = Float.parseFloat(saved[0]) * CallOverlay.this.getWidth();
                        y = Float.parseFloat(saved[1]) * CallOverlay.this.getHeight();
                    } catch (NumberFormatException ignore) {
                    }
                }
                moveTo(x, y);
            } else {
                moveTo(getTranslationX(), getTranslationY());
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startX = event.getRawX();
                    startY = event.getRawY();
                    originX = getTranslationX();
                    originY = getTranslationY();
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.hypot(event.getRawX() - startX, event.getRawY() - startY) > slop) {
                        moveTo(originX + event.getRawX() - startX, originY + event.getRawY() - startY);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    CallSettings.statsPlace.set(getTranslationX() / CallOverlay.this.getWidth() + "," + getTranslationY() / CallOverlay.this.getHeight());
                    return true;
            }
            return super.onTouchEvent(event);
        }
    }
}
