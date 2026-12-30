package org.puregram.ui;

import static org.puregram.core.PureStrings.get;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.Locale;

public class RootScreen extends PureScreen {

    private static final class Found {
        Row row;
        Screens.Entry entry;
        boolean header;
    }

    private String query = "";
    private ArrayList<Found> index;

    @Override
    public CharSequence getTitle() {
        return get("menu.title");
    }

    @Override
    public View createView(Context context) {
        final View view = super.createView(context);
        final ActionBarMenuItem search = simpleActionBar.createMenu().addItem(0, R.drawable.outline_header_search).setIsSearchField(true).setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {
            @Override
            public void onSearchExpand() {
                index = buildIndex();
            }

            @Override
            public void onSearchCollapse() {
                query = "";
                index = null;
                update();
                scrollToTop();
            }

            @Override
            public void onTextChanged(EditText editText) {
                query = editText.getText().toString().trim();
                update();
                scrollToTop();
            }
        });
        search.setSearchFieldHint(get("menu.root.searchPlaceholder"));
        return view;
    }

    private void scrollToTop() {
        AndroidUtilities.runOnUIThread(() -> {
            if (listView != null) {
                listView.layoutManager.scrollToPositionWithOffset(0, 0);
            }
        });
    }

    private ArrayList<Found> buildIndex() {
        final ArrayList<Found> result = new ArrayList<>();
        for (Screens.Entry entry : Screens.index()) {
            final PureScreen screen = entry.factory.create();
            screen.setCurrentAccount(currentAccount);
            final Rows rows = new Rows(currentAccount);
            screen.build(rows);
            for (Row row : rows.list) {
                if (row.kind == Row.HEADER || row.kind == Row.FOOTER || row.kind == Row.VIEW || row.kind == Row.PEER || TextUtils.isEmpty(row.title)) {
                    continue;
                }
                final Found found = new Found();
                found.row = row;
                found.entry = entry;
                result.add(found);
            }
        }
        return result;
    }

    private static boolean matches(Found found, String[] words) {
        final String text = (found.row.title + " " + (found.row.info == null ? "" : found.row.info) + " " + (found.row.keywords == null ? "" : found.row.keywords)).toLowerCase(Locale.ROOT);
        for (String word : words) {
            if (!text.contains(word)) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (query.isEmpty()) {
            super.fillItems(items, adapter);
            return;
        }
        final Rows rows = new Rows(currentAccount);
        final String[] words = query.toLowerCase(Locale.ROOT).split("\\s+");
        for (int pass = 0; pass < 2; pass++) {
            for (Found found : index == null ? index = buildIndex() : index) {
                final boolean inTitle = found.row.title.toString().toLowerCase(Locale.ROOT).contains(words[0]);
                if (inTitle == (pass == 0) && matches(found, words)) {
                    rows.link(found.row.title, found.entry.path, () -> found.entry.factory.create().highlight(found.row.title));
                }
            }
        }
        if (rows.list.isEmpty()) {
            rows.footer(get("menu.search.noResults"));
        }
        addRows(items, rows);
    }

    @Override
    public void build(Rows rows) {
        rows.header(get("menu.root.categories"));
        rows.link(get("menu.category.privacy"), get("menu.category.privacyInfo"), Screens.Privacy::new).icon(R.drawable.settings_privacy, 0xFF55CA47, 0xFF27B434);
        rows.link(get("menu.category.appearance"), get("menu.category.appearanceInfo"), org.puregram.look.LookScreens.Main::new).icon(R.drawable.settings_features, 0xFFFFA63D, 0xFFF07F1B);
        rows.link(get("menu.category.messages"), get("menu.category.messagesInfo"), Screens.Messages::new).icon(R.drawable.settings_chat, 0xFF44A7F4, 0xFF2187E3);
        rows.link(get("menu.category.media"), get("menu.category.mediaInfo"), Screens.Media::new).icon(R.drawable.settings_calls, 0xFF3EC8D8, 0xFF1E9DB4);
        rows.link(get("menu.category.security"), get("menu.category.securityInfo"), org.puregram.security.SecurityScreens.Main::new).icon(R.drawable.settings_policy, 0xFFF45255, 0xFFDF3955);
        rows.link(get("menu.category.more"), get("menu.category.moreInfo"), Screens.More::new).icon(R.drawable.settings_features, 0xFFB67BF1, 0xFF8D4FD9);
        rows.footer(get("menu.root.footer", "version", org.telegram.messenger.BuildVars.BUILD_VERSION_STRING));
    }
}
