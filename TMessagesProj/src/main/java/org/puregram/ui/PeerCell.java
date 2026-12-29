package org.puregram.ui;

import android.content.Context;
import android.view.View;

import org.puregram.core.Peers;
import org.telegram.tgnet.TLObject;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.UserCell;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;

public final class PeerCell {

    private PeerCell() {
    }

    public static class Factory extends UItem.UItemFactory<UserCell> {
        static { setup(new Factory()); }

        @Override
        public UserCell createView(Context context, RecyclerListView listView, int currentAccount, int classGuid, Theme.ResourcesProvider resourcesProvider) {
            final UserCell cell = new UserCell(context, 6, 0, false, resourcesProvider);
            cell.setSelfAsSavedMessages(true);
            return cell;
        }

        @Override
        public void bindView(View view, UItem item, boolean divider, UniversalAdapter adapter, UniversalRecyclerView listView) {
            final Row row = (Row) item.object;
            final TLObject peer = Peers.object(adapter.currentAccount, row.dialogId);
            ((UserCell) view).setData(peer, Peers.name(adapter.currentAccount, row.dialogId), row.info == null ? "" : row.info, 0, divider);
        }

        public static UItem of(int id, Row row) {
            final UItem item = UItem.ofFactory(Factory.class);
            item.id = id;
            item.object = row;
            return item;
        }

        @Override
        public boolean equals(UItem a, UItem b) {
            return ((Row) a.object).sameRow((Row) b.object);
        }

        @Override
        public boolean contentsEquals(UItem a, UItem b) {
            return ((Row) a.object).sameContent((Row) b.object);
        }
    }
}
