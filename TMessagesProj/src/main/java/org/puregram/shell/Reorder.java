package org.puregram.shell;

import static org.puregram.core.PureStrings.get;

import android.content.Context;
import android.view.View;

import org.puregram.ui.PureScreen;
import org.puregram.ui.Row;
import org.puregram.ui.Rows;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;

public abstract class Reorder extends PureScreen {

    abstract int movable();

    abstract void onOrder(ArrayList<String> keys);

    @Override
    public View createView(Context context) {
        final View view = super.createView(context);
        listView.listenReorder((section, items) -> {
            final ArrayList<String> keys = new ArrayList<>();
            for (UItem item : items) {
                final Row row = rowOf(item);
                if (row != null && row.keywords != null) {
                    keys.add(row.keywords);
                }
            }
            onOrder(keys);
        });
        listView.allowReorder(true);
        return view;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        final Rows rows = new Rows(currentAccount);
        build(rows);
        final ArrayList<UItem> all = new ArrayList<>();
        addRows(all, rows);
        final int count = Math.min(all.size(), movable());
        adapter.reorderSectionStart();
        items.addAll(all.subList(0, count));
        adapter.reorderSectionEnd();
        items.addAll(all.subList(count, all.size()));
    }

    public static void menu(PureScreen screen, CharSequence title, CharSequence[] names, Runnable... actions) {
        if (screen.getParentActivity() == null) {
            return;
        }
        final ArrayList<CharSequence> shown = new ArrayList<>();
        final ArrayList<Runnable> run = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            if (names[i] != null) {
                shown.add(names[i]);
                run.add(actions[i]);
            }
        }
        screen.showDialog(new BottomSheet.Builder(screen.getParentActivity(), false, screen.getResourceProvider())
            .setTitle(title)
            .setItems(shown.toArray(new CharSequence[0]), (dialog, which) -> {
                run.get(which).run();
                screen.update();
            })
            .create());
    }

    void reset(String text, Runnable action) {
        confirm(get("interface.common.resetTitle"), text, get("interface.common.reset"), true, () -> {
            action.run();
            update();
        });
    }
}
