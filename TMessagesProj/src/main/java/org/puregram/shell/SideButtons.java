package org.puregram.shell;

import static org.puregram.core.PureStrings.get;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.core.Setting;
import org.puregram.ghost.GhostSettings;
import org.puregram.messages.MessagesSettings;
import org.puregram.security.SecuritySettings;
import org.puregram.spy.SpyScreens;
import org.puregram.ui.PureScreen;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.chat.buttons.ChatActivityBlurredRoundButton;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;

public final class SideButtons {

    public static final String[] IDS = {"ghostMode", "antiDelete.deleted", "antiDelete.edited", "sendDelay", "interface.scrollToTop", "translation.beforeSend", "security.screenshotPrivacy"};
    private static final int[] ICONS = {R.drawable.msg_secret, R.drawable.msg_delete, R.drawable.msg_edit, R.drawable.msg_calendar2, R.drawable.msg_go_up, R.drawable.msg_translate, R.drawable.msg_screencast_off};

    private static final ArrayList<WeakReference<Layer>> layers = new ArrayList<>();

    private SideButtons() {
    }

    static void onSetting(Setting<?> setting) {
        if (setting != null && !setting.key.startsWith("interface.bindButtons.")) {
            return;
        }
        for (WeakReference<Layer> reference : layers) {
            final Layer layer = reference.get();
            if (layer != null) {
                layer.post(layer::rebuild);
            }
        }
    }

    public static String title(String id) {
        switch (id) {
            case "ghostMode":
                return get("ghostMode.menu.group");
            case "antiDelete.deleted":
                return get("android.buttons.deleted");
            case "antiDelete.edited":
                return get("android.buttons.edited");
            case "sendDelay":
                return get("menu.tab.privacy.sendDelay");
            case "interface.scrollToTop":
                return get("interface.binds.scrollToTop");
            case "translation.beforeSend":
                return get("translation.menu.beforeSending");
            default:
                return get("security.screenshot.quickAction");
        }
    }

    public static int icon(String id) {
        return ICONS[Arrays.asList(IDS).indexOf(id)];
    }

    public static boolean isHidden(String id) {
        return Arrays.asList(ShellSettings.hiddenButtons.get().split(",")).contains(id);
    }

    public static void setHidden(String id, boolean hidden) {
        final ArrayList<String> list = new ArrayList<>();
        for (String other : IDS) {
            if (other.equals(id) ? hidden : isHidden(other)) {
                list.add(other);
            }
        }
        ShellSettings.hiddenButtons.set(android.text.TextUtils.join(",", list));
    }

    private static Setting.Bool setting(String id) {
        switch (id) {
            case "ghostMode":
                return GhostSettings.enabled;
            case "sendDelay":
                return GhostSettings.sendDelay;
            case "translation.beforeSend":
                return MessagesSettings.translateBeforeSending;
            case "security.screenshotPrivacy":
                return SecuritySettings.hideChat;
            default:
                return null;
        }
    }

    public static float[] position(String id) {
        final JSONArray saved = ShellSettings.buttonPositions.object(0).optJSONArray(id);
        if (saved != null && saved.length() == 2) {
            return new float[]{clamp((float) saved.optDouble(0, 1)), clamp((float) saved.optDouble(1, .5))};
        }
        int index = 0;
        int count = 0;
        for (String other : IDS) {
            if (other.equals(id)) {
                index = count;
            }
            if (!isHidden(other)) {
                count++;
            }
        }
        return new float[]{1, .12f + .1f * index};
    }

    private static float clamp(float value) {
        return Float.isNaN(value) ? 0 : Math.max(0, Math.min(1, value));
    }

    static void savePosition(String id, float x, float y) {
        try {
            final JSONObject all = ShellSettings.buttonPositions.object(0);
            all.put(id, new JSONArray().put(Math.round(clamp(x) * 1000) / 1000.0).put(Math.round(clamp(y) * 1000) / 1000.0));
            ShellSettings.buttonPositions.put(0, all);
        } catch (JSONException ignore) {
        }
    }

    public static Layer attach(ChatActivity chat, Context context, BlurredBackgroundDrawableViewFactory factory, BlurredBackgroundColorProvider colors, Theme.ResourcesProvider resources) {
        final Layer layer = new Layer(context, chat, factory, colors, resources);
        for (int i = layers.size() - 1; i >= 0; i--) {
            if (layers.get(i).get() == null) {
                layers.remove(i);
            }
        }
        layers.add(new WeakReference<>(layer));
        layer.rebuild();
        return layer;
    }

    static Layer editor(Context context, Theme.ResourcesProvider resources) {
        final Layer layer = new Layer(context, null, null, null, resources);
        layer.editing = true;
        layers.add(new WeakReference<>(layer));
        layer.rebuild();
        return layer;
    }

    private static void click(ChatActivity chat, String id) {
        final int account = chat.getCurrentAccount();
        final Setting.Bool setting = setting(id);
        if (setting != null) {
            if (setting == GhostSettings.enabled) {
                GhostSettings.setEnabled(account, !setting.get(account));
            } else {
                setting.toggle(account);
            }
            PureScreen.toast(chat, title(id) + ": " + get(setting.get(account) ? "android.on" : "android.off"));
            return;
        }
        switch (id) {
            case "antiDelete.deleted":
                chat.presentFragment(new SpyScreens.ChatHistory(chat.getDialogId(), false));
                break;
            case "antiDelete.edited":
                chat.presentFragment(new SpyScreens.ChatHistory(chat.getDialogId(), true));
                break;
            default:
                chat.jumpToDate(1);
        }
    }

    public static final class Layer extends FrameLayout {

        private final ChatActivity chat;
        private final BlurredBackgroundDrawableViewFactory factory;
        private final BlurredBackgroundColorProvider colors;
        private final Theme.ResourcesProvider resources;
        private final SparseArray<View> buttons = new SparseArray<>();
        private final Setting.Observer observer = setting -> post(this::updateState);
        private boolean editing;
        private float topInset;
        private float bottomInset;

        Layer(Context context, ChatActivity chat, BlurredBackgroundDrawableViewFactory factory, BlurredBackgroundColorProvider colors, Theme.ResourcesProvider resources) {
            super(context);
            this.chat = chat;
            this.factory = factory;
            this.colors = colors;
            this.resources = resources;
        }

        private View plain(int icon, int height) {
            final ImageView view = new ImageView(getContext());
            view.setImageResource(icon);
            view.setScaleType(ImageView.ScaleType.CENTER);
            view.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_glass_defaultIcon, resources), PorterDuff.Mode.SRC_IN));
            view.setBackground(Theme.createRoundRectDrawable(height / 2, Theme.getColor(Theme.key_windowBackgroundWhite, resources)));
            return view;
        }

        public void setInsets(float top, float bottom) {
            if (topInset != top || bottomInset != bottom) {
                topInset = top;
                bottomInset = bottom;
                place();
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            Setting.observe(observer);
            updateState();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            Setting.unobserve(observer);
        }

        void rebuild() {
            removeAllViews();
            buttons.clear();
            if (!editing && !ShellSettings.buttons.get()) {
                return;
            }
            final int width = dp(Math.max(28, Math.min(80, ShellSettings.buttonWidth.get())));
            final int height = dp(Math.max(28, Math.min(80, ShellSettings.buttonHeight.get())));
            for (int i = 0; i < IDS.length; i++) {
                final String id = IDS[i];
                if (isHidden(id)) {
                    continue;
                }
                final View button = editing ? plain(ICONS[i], height) : ChatActivityBlurredRoundButton.create(getContext(), factory, colors, resources, ICONS[i], 22);
                button.setContentDescription(title(id));
                if (editing) {
                    button.setOnTouchListener(new Drag(id));
                } else {
                    button.setOnClickListener(v -> click(chat, id));
                }
                buttons.put(i, button);
                addView(button, new LayoutParams(width, height));
            }
            updateState();
            place();
        }

        private void updateState() {
            for (int i = 0; i < buttons.size(); i++) {
                final Setting.Bool setting = setting(IDS[buttons.keyAt(i)]);
                final boolean on = setting != null && setting.get(chat == null ? org.telegram.messenger.UserConfig.selectedAccount : chat.getCurrentAccount());
                if (!(buttons.valueAt(i) instanceof ChatActivityBlurredRoundButton)) {
                    continue;
                }
                ((ChatActivityBlurredRoundButton) buttons.valueAt(i)).setIconColor(Theme.getColor(on ? Theme.key_featuredStickers_addButton : Theme.key_glass_defaultIcon, resources));
            }
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            place();
        }

        private float area(boolean horizontal, View view) {
            return horizontal ? getWidth() - view.getMeasuredWidth() - dp(8) : getHeight() - topInset - bottomInset - view.getMeasuredHeight() - dp(8);
        }

        private void place() {
            for (int i = 0; i < buttons.size(); i++) {
                final View view = buttons.valueAt(i);
                final float[] position = position(IDS[buttons.keyAt(i)]);
                view.setTranslationX(dp(4) + position[0] * Math.max(0, area(true, view)));
                view.setTranslationY(topInset + dp(4) + position[1] * Math.max(0, area(false, view)));
            }
        }

        private final class Drag implements OnTouchListener {

            private final String id;
            private float x;
            private float y;

            Drag(String id) {
                this.id = id;
            }

            @Override
            public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x = event.getRawX() - view.getTranslationX();
                        y = event.getRawY() - view.getTranslationY();
                        getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        view.setTranslationX(Math.max(0, Math.min(getWidth() - view.getWidth(), event.getRawX() - x)));
                        view.setTranslationY(Math.max(0, Math.min(getHeight() - view.getHeight(), event.getRawY() - y)));
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        savePosition(id, (view.getTranslationX() - dp(4)) / Math.max(1, area(true, view)), (view.getTranslationY() - topInset - dp(4)) / Math.max(1, area(false, view)));
                        return true;
                }
                return false;
            }
        }
    }
}
