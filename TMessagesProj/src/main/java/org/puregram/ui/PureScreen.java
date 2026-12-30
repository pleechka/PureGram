package org.puregram.ui;

import android.app.Activity;
import android.app.Dialog;
import android.view.View;

import org.puregram.core.Setting;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.SlideIntChooseView;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

public abstract class PureScreen extends UniversalFragment implements Setting.Observer {

    private boolean updateScheduled;
    private String highlight;

    public abstract void build(Rows rows);

    @Override
    public abstract CharSequence getTitle();

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public View createView(android.content.Context context) {
        setHasOwnBackground(true);
        final View view = super.createView(context);
        listView.setSections();
        listView.setSectionsDrawBackground(true);
        return view;
    }

    @Override
    public boolean onFragmentCreate() {
        Setting.observe(this);
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        Setting.unobserve(this);
        super.onFragmentDestroy();
    }

    @Override
    public void onResume() {
        super.onResume();
        update();
        showHighlight();
    }

    public PureScreen highlight(CharSequence title) {
        highlight = title == null ? null : title.toString();
        return this;
    }

    private void showHighlight() {
        if (highlight == null || listView == null) {
            return;
        }
        for (int i = 0; i < listView.adapter.getItemCount(); i++) {
            final UItem item = listView.adapter.getItem(i);
            final Row row = rowOf(item);
            if (row != null && row.title != null && highlight.contentEquals(row.title) || row == null && item != null && item.text != null && highlight.contentEquals(item.text)) {
                final int position = i;
                listView.layoutManager.scrollToPositionWithOffset(position, AndroidUtilities.dp(120));
                AndroidUtilities.runOnUIThread(() -> {
                    if (listView != null) {
                        listView.highlightRow(() -> position);
                    }
                }, 350);
                break;
            }
        }
        highlight = null;
    }

    @Override
    public void onSettingChanged(Setting<?> setting) {
        AndroidUtilities.runOnUIThread(this::update);
    }

    public void update() {
        if (updateScheduled || listView == null) {
            return;
        }
        updateScheduled = true;
        AndroidUtilities.runOnUIThread(() -> {
            updateScheduled = false;
            if (listView != null) {
                listView.adapter.update(true);
            }
        });
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        final Rows rows = new Rows(currentAccount);
        build(rows);
        addRows(items, rows);
    }

    protected static void addRows(ArrayList<UItem> items, Rows rows) {
        for (int i = 0; i < rows.list.size(); i++) {
            final Row row = rows.list.get(i);
            final int id = i + 1;
            switch (row.kind) {
                case Row.HEADER:
                    items.add(UItem.asHeader(10000 + id, row.title));
                    break;
                case Row.FOOTER:
                    items.add(UItem.asShadow(10000 + id, row.title));
                    break;
                case Row.SLIDER: {
                    items.add(UItem.asHeader(20000 + id, row.title));
                    final int[] steps = new int[(row.max - row.min) / row.step + 1];
                    for (int a = 0; a < steps.length; a++) {
                        steps[a] = row.min + a * row.step;
                    }
                    final UItem item = new UItem(UniversalAdapter.VIEW_TYPE_INTSLIDE, false);
                    item.id = id;
                    item.intValue = Math.max(row.min, Math.min(row.max, row.number));
                    item.intCallback = row.onSelect;
                    item.object = SlideIntChooseView.Options.make(0, steps, 1, (type, value) -> row.format.run(value));
                    item.longValue = row.min;
                    items.add(item);
                    break;
                }
                case Row.PEER: {
                    final UItem item = PeerCell.Factory.of(id, row);
                    items.add(item);
                    break;
                }
                case Row.VIEW:
                    items.add(UItem.asCustom(id, row.view));
                    break;
                default:
                    items.add(PureCell.Factory.of(id, row));
                    break;
            }
        }
        if (!rows.list.isEmpty() && rows.list.get(rows.list.size() - 1).kind != Row.FOOTER) {
            items.add(UItem.asShadow(9999, null));
        }
    }

    protected static Row rowOf(UItem item) {
        return item != null && item.object instanceof Row ? (Row) item.object : null;
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        final Row row = rowOf(item);
        if (row != null) {
            perform(row);
        }
    }

    protected void perform(Row row) {
        if (!row.enabled) {
            return;
        }
        switch (row.kind) {
            case Row.TOGGLE:
                row.onToggle.run(!row.checked);
                update();
                break;
            case Row.LINK:
                presentFragment(row.screen.create());
                break;
            case Row.CHOICE:
                choose(row);
                break;
            default:
                if (row.action != null) {
                    row.action.run();
                    update();
                }
                break;
        }
    }

    private void choose(Row row) {
        final Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        final Dialog dialog = AlertsCreator.createSingleChoiceDialog(activity, row.options, String.valueOf(row.title), row.selected, (d, which) -> {
            row.onSelect.run(which);
            update();
        });
        showDialog(dialog);
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        final Row row = rowOf(item);
        if (row == null || row.longAction == null) {
            return false;
        }
        row.longAction.run();
        return true;
    }

    public void confirm(CharSequence title, CharSequence text, CharSequence button, boolean red, Runnable action) {
        confirm(this, title, text, button, red, action);
    }

    public static void confirm(BaseFragment fragment, CharSequence title, CharSequence text, CharSequence button, boolean red, Runnable action) {
        if (fragment.getParentActivity() == null) {
            return;
        }
        final AlertDialog dialog = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
            .setTitle(title)
            .setMessage(text)
            .setPositiveButton(button, (d, which) -> action.run())
            .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
            .create();
        fragment.showDialog(dialog);
        if (red) {
            final View positive = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE);
            if (positive instanceof android.widget.TextView) {
                ((android.widget.TextView) positive).setTextColor(Theme.getColor(Theme.key_text_RedBold, fragment.getResourceProvider()));
            }
        }
    }

    public void toast(CharSequence text) {
        toast(this, text);
    }

    public static void toast(BaseFragment fragment, CharSequence text) {
        if (fragment != null && BulletinFactory.canShowBulletin(fragment)) {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.contact_check, text).show();
        }
    }
}
