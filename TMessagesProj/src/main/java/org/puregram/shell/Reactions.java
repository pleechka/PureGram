package org.puregram.shell;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.json.JSONArray;
import org.puregram.core.PureStrings;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Reactions.ReactionsLayoutInBubble.VisibleReaction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

public final class Reactions {

    public static final int MAX = 50;
    private static final List<String> STANDARD = Arrays.asList("e:👍", "e:👎", "e:❤", "e:🔥", "e:🥳", "e:😱", "e:😢");

    private Reactions() {
    }

    public static ArrayList<String> list() {
        final ArrayList<String> result = new ArrayList<>();
        final String saved = ShellSettings.reactionList.get();
        if (saved.isEmpty()) {
            result.addAll(STANDARD);
            return result;
        }
        final JSONArray array = ShellSettings.reactionList.array(0);
        for (int i = 0; i < array.length(); i++) {
            final String item = array.optString(i);
            if (item.length() > 2 && !result.contains(item)) {
                result.add(item);
            }
        }
        return result;
    }

    public static void save(List<String> list) {
        ShellSettings.reactionList.set(list.equals(STANDARD) ? "" : new JSONArray(list).toString());
    }

    public static VisibleReaction parse(String item) {
        if (item.startsWith("e:")) {
            return VisibleReaction.fromEmojicon(item.substring(2));
        }
        try {
            return VisibleReaction.fromCustomEmoji(Long.parseLong(item.substring(item.indexOf(':') + 1)));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static String key(VisibleReaction reaction) {
        return reaction.emojicon != null ? "e:" + reaction.emojicon : reaction.documentId != 0 ? "doc:" + reaction.documentId : null;
    }

    public static boolean fill(int account, List<VisibleReaction> visible, HashSet<VisibleReaction> known) {
        if (!ShellSettings.reactions.get()) {
            return false;
        }
        final boolean premium = UserConfig.getInstance(account).isPremium();
        final HashSet<String> available = new HashSet<>();
        for (TLRPC.TL_availableReaction reaction : MediaDataController.getInstance(account).getEnabledReactionsList()) {
            available.add(reaction.reaction);
        }
        int added = 0;
        for (String item : list()) {
            final VisibleReaction reaction = parse(item);
            if (reaction == null || reaction.documentId != 0 && !premium || reaction.emojicon != null && !available.isEmpty() && !available.contains(reaction.emojicon)) {
                continue;
            }
            if (known.add(reaction)) {
                visible.add(reaction);
                added++;
            }
        }
        return added > 0 && !ShellSettings.appendReactions.get();
    }

    private static boolean canAdd(VisibleReaction reaction) {
        final String key = key(reaction);
        final ArrayList<String> list = list();
        return ShellSettings.reactions.get() && key != null && !list.contains(key) && list.size() < MAX;
    }

    public static boolean fillMenu(Context context, Theme.ResourcesProvider resources, FrameLayout menu, VisibleReaction reaction, Runnable added) {
        if (!canAdd(reaction)) {
            return false;
        }
        final ActionBarMenuSubItem item = new ActionBarMenuSubItem(context, true, true, resources);
        item.setTextAndIcon(PureStrings.get("interface.reactions.addToSet"), R.drawable.msg_add);
        item.setOnClickListener(v -> {
            if (add(reaction)) {
                added.run();
            }
        });
        final View content = menu.getChildCount() > 0 ? menu.getChildAt(0) : null;
        if (content instanceof LinearLayout) {
            final LinearLayout list = (LinearLayout) content;
            list.addView(new ActionBarPopupWindow.GapView(context, resources), 0, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 8));
            list.addView(item, 0, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48));
            return false;
        }
        final LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(item, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48));
        if (content != null) {
            menu.removeView(content);
            layout.addView(content, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        menu.addView(layout, LayoutHelper.createFrame(240, LayoutHelper.WRAP_CONTENT));
        menu.setVisibility(View.VISIBLE);
        return true;
    }

    public static boolean add(VisibleReaction reaction) {
        final String key = key(reaction);
        final ArrayList<String> list = list();
        if (key == null || list.contains(key) || list.size() >= MAX) {
            return false;
        }
        list.add(key);
        save(list);
        return true;
    }
}
