package org.puregram.gifts;

import static org.puregram.core.PureStrings.get;

import android.app.DatePickerDialog;
import android.content.Context;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;

import org.puregram.ui.Prompt;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.puregram.core.Peers;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.FlickerLoadingView;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.Gifts.GiftSheet;
import org.telegram.ui.Gifts.ResaleGiftsFragment;
import org.telegram.ui.Stars.StarGiftSheet;
import org.telegram.ui.Stars.StarsController;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;

public final class GiftScreens {

    private GiftScreens() {
    }

    public static class Main extends PureScreen {
        @Override
        public CharSequence getTitle() {
            return get("fakeGifts.list.title");
        }

        @Override
        public void build(Rows rows) {
            rows.toggle(FakeGifts.enabled, get("fakeGifts.menu.enable"), get("fakeGifts.menu.enableInfo")).keywords(get("fakeGifts.menu.keywords"));
            if (FakeGifts.enabled.get()) {
                rows.link(get("fakeGifts.menu.list"), get("fakeGifts.menu.listInfo"), Mine::new).value(String.valueOf(FakeGifts.store(currentAccount).gifts.size()));
            }
            rows.footer(get("fakeGifts.list.footer"));
            rows.header(get("fakeGifts.stars.header"));
            final boolean own = !FakeGifts.stars.get().isEmpty();
            rows.action(get("fakeGifts.stars.title"), get("fakeGifts.stars.info"), this::editStars).value(own ? LocaleController.formatNumber(FakeGifts.stars(0), ' ') : null).keywords(get("fakeGifts.stars.keywords"));
            if (own) {
                rows.action(get("fakeGifts.stars.reset"), null, () -> FakeGifts.stars.set("")).red();
            }
            rows.footer(get("fakeGifts.stars.footer"));
        }

        private void editStars() {
            Prompt.show(this, get("fakeGifts.stars.title"), get("fakeGifts.stars.promptText"), get("fakeGifts.stars.placeholder"), FakeGifts.stars.get(), 32, false, FakeGifts::setStars);
        }
    }

    private abstract static class Tiles extends UniversalFragment implements NotificationCenter.NotificationCenterDelegate {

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
        public View createView(Context context) {
            setHasOwnBackground(true);
            final View view = super.createView(context);
            ThemeBind.backgroundColor(contentView, Theme.key_windowBackgroundGray);
            listView.setSpanCount(3);
            return view;
        }

        @Override
        public boolean onFragmentCreate() {
            getNotificationCenter().addObserver(this, NotificationCenter.starUserGiftsLoaded);
            getNotificationCenter().addObserver(this, NotificationCenter.starGiftsLoaded);
            return super.onFragmentCreate();
        }

        @Override
        public void onFragmentDestroy() {
            getNotificationCenter().removeObserver(this, NotificationCenter.starUserGiftsLoaded);
            getNotificationCenter().removeObserver(this, NotificationCenter.starGiftsLoaded);
            super.onFragmentDestroy();
        }

        @Override
        public void onResume() {
            super.onResume();
            update();
        }

        @Override
        public void didReceivedNotification(int id, int account, Object... args) {
            update();
        }

        void update() {
            if (listView != null) {
                listView.adapter.update(true);
            }
        }

        @Override
        protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
            return false;
        }
    }

    public static class Mine extends Tiles {

        private static final int ADD = 1;
        private static final int REMOVE_ALL = 2;

        @Override
        public CharSequence getTitle() {
            return get("fakeGifts.menu.list");
        }

        @Override
        protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
            final ArrayList<TL_stars.SavedStarGift> gifts = FakeGifts.store(currentAccount).gifts;
            items.add(UItem.asButton(ADD, R.drawable.menu_gift_add, get("fakeGifts.grid.add")).accent());
            if (gifts.isEmpty()) {
                items.add(UItem.asShadow(-1, get("fakeGifts.grid.empty")));
                return;
            }
            items.add(UItem.asShadow(-2, null));
            for (TL_stars.SavedStarGift gift : gifts) {
                items.add(GiftSheet.GiftCell.Factory.asStarGift(0, gift, true));
            }
            items.add(UItem.asShadow(-3, null));
            items.add(UItem.asButton(REMOVE_ALL, R.drawable.msg_delete, get("fakeGifts.list.deleteAll")).red());
            items.add(UItem.asShadow(-4, get("fakeGifts.list.footer")));
        }

        @Override
        protected void onClick(UItem item, View view, int position, float x, float y) {
            if (item.id == ADD) {
                presentFragment(new Catalog());
            } else if (item.id == REMOVE_ALL) {
                PureScreen.confirm(this, get("fakeGifts.list.deleteAllTitle"), get("fakeGifts.list.deleteAllText"), get("fakeGifts.list.deleteAllConfirm"), true, () -> {
                    FakeGifts.removeAll(currentAccount);
                    update();
                });
            } else if (item.object instanceof TL_stars.SavedStarGift) {
                options((TL_stars.SavedStarGift) item.object, view);
            }
        }

        @Override
        protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
            if (item.object instanceof TL_stars.SavedStarGift) {
                options((TL_stars.SavedStarGift) item.object, view);
                return true;
            }
            return false;
        }

        private void options(TL_stars.SavedStarGift gift, View view) {
            final int id = gift.msg_id;
            ItemOptions.makeOptions(this, view)
                .add(R.drawable.msg_edit, get("fakeGifts.grid.edit"), () -> presentFragment(new Editor(id)))
                .add(gift.unsaved ? R.drawable.menu_show_on_profile : R.drawable.menu_hide_from_profile, get(gift.unsaved ? "fakeGifts.grid.show" : "fakeGifts.grid.hide"), () -> change(id, value -> {
                    value.unsaved = !value.unsaved;
                    value.pinned_to_top &= !value.unsaved;
                }))
                .add(gift.pinned_to_top ? R.drawable.msg_unpin : R.drawable.msg_pin, get(gift.pinned_to_top ? "fakeGifts.grid.unpin" : "fakeGifts.grid.pin"), () -> change(id, value -> {
                    value.pinned_to_top = !value.pinned_to_top;
                    value.unsaved &= !value.pinned_to_top;
                }))
                .add(R.drawable.msg_delete, get("fakeGifts.grid.remove"), true, () -> {
                    FakeGifts.remove(currentAccount, id);
                    update();
                })
                .setGravity(Gravity.RIGHT)
                .setBlur(true)
                .show();
        }

        private void change(int id, org.telegram.messenger.Utilities.Callback<TL_stars.SavedStarGift> change) {
            FakeGifts.edit(currentAccount, id, change);
            update();
        }
    }

    public static class Catalog extends Tiles {

        private static final int LINK = 1;

        private final HashMap<Long, TL_stars.SavedStarGift> plain = new HashMap<>();
        private String query = "";
        private int tab;

        @Override
        public CharSequence getTitle() {
            return get("fakeGifts.catalog.title");
        }

        @Override
        public View createView(Context context) {
            final View view = super.createView(context);
            final ActionBarMenuItem search = simpleActionBar.createMenu().addItem(0, R.drawable.outline_header_search).setIsSearchField(true).setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                @Override
                public void onSearchCollapse() {
                    query = "";
                    update();
                }

                @Override
                public void onTextChanged(EditText field) {
                    query = field.getText().toString().trim().toLowerCase();
                    update();
                    listView.scrollToPosition(0);
                }
            });
            search.setSearchFieldHint(get("fakeGifts.catalog.search"));
            search.setContentDescription(LocaleController.getString(R.string.Search));
            StarsController.getInstance(currentAccount).loadStarGifts();
            return view;
        }

        @Override
        protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
            final ArrayList<CharSequence> tabs = new ArrayList<>();
            tabs.add(get("fakeGifts.catalog.gifts"));
            tabs.add(get("fakeGifts.catalog.collectibles"));
            items.add(UItem.asSpace(-1, AndroidUtilities.dp(8)));
            items.add(GiftSheet.Tabs.Factory.asTabs(100, tabs, tab, value -> {
                tab = value;
                update();
            }));
            items.add(UItem.asSpace(-2, AndroidUtilities.dp(8)));
            if (tab == 1 && query.isEmpty()) {
                items.add(UItem.asButton(LINK, R.drawable.msg_link, get("fakeGifts.catalog.byLink")).accent());
                items.add(UItem.asShadow(-3, null));
            }
            final StarsController controller = StarsController.getInstance(currentAccount);
            int count = 0;
            for (TL_stars.StarGift gift : controller.gifts) {
                if (tab == 1 && gift.availability_resale <= 0) {
                    continue;
                }
                if (!query.isEmpty() && (gift.title == null || !gift.title.toLowerCase().contains(query))) {
                    continue;
                }
                count++;
                items.add(tab == 1 ? GiftSheet.GiftCell.Factory.asStarGift(1, gift, false, false, true, false, false) : GiftSheet.GiftCell.Factory.asStarGift(0, wrap(gift), true));
            }
            if (count == 0) {
                if (controller.giftsLoading) {
                    for (int i = 0; i < 9; i++) {
                        items.add(UItem.asFlicker(200 + i, FlickerLoadingView.STAR_GIFT).setSpanCount(1));
                    }
                } else {
                    items.add(UItem.asCenterShadow(get("fakeGifts.catalog.empty")));
                }
            }
            items.add(UItem.asSpace(-4, AndroidUtilities.dp(24)));
        }

        private TL_stars.SavedStarGift wrap(TL_stars.StarGift gift) {
            TL_stars.SavedStarGift result = plain.get(gift.id);
            if (result == null || result.gift != gift) {
                result = new TL_stars.TL_savedStarGift();
                result.gift = gift;
                plain.put(gift.id, result);
            }
            return result;
        }

        @Override
        protected void onClick(UItem item, View view, int position, float x, float y) {
            if (item.id == LINK) {
                Prompt.show(this, get("fakeGifts.catalog.linkTitle"), get("fakeGifts.catalog.linkText"), get("fakeGifts.catalog.linkPlaceholder"), "", 300, false, this::openLink);
            } else if (item.object instanceof TL_stars.SavedStarGift) {
                pick(this, ((TL_stars.SavedStarGift) item.object).gift);
            } else if (item.object instanceof TL_stars.StarGift) {
                final TL_stars.StarGift gift = (TL_stars.StarGift) item.object;
                final ResaleGiftsFragment fragment = new ResaleGiftsFragment(UserConfig.getInstance(currentAccount).getClientUserId(), StarGiftSheet.getGiftName(gift), gift.id, resourceProvider);
                fragment.purePick = unique -> pick(fragment, unique);
                presentFragment(fragment);
            }
        }

        private static void pick(org.telegram.ui.ActionBar.BaseFragment fragment, TL_stars.StarGift gift) {
            final TL_stars.SavedStarGift added = FakeGifts.add(fragment.getCurrentAccount(), gift, 0, false, null, 0);
            if (added != null) {
                FakeGifts.added(BulletinFactory.of(fragment), added, () -> fragment.presentFragment(new Editor(added.msg_id)));
            }
        }

        private void openLink(String text) {
            final TL_stars.getUniqueStarGift request = new TL_stars.getUniqueStarGift();
            request.slug = slug(text);
            if (request.slug.isEmpty()) {
                notFound();
                return;
            }
            ConnectionsManager.getInstance(currentAccount).sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
                if (getParentActivity() == null || listView == null) {
                    return;
                }
                if (response instanceof TL_stars.TL_payments_uniqueStarGift && ((TL_stars.TL_payments_uniqueStarGift) response).gift != null) {
                    final TL_stars.TL_payments_uniqueStarGift result = (TL_stars.TL_payments_uniqueStarGift) response;
                    MessagesController.getInstance(currentAccount).putUsers(result.users, false);
                    MessagesController.getInstance(currentAccount).putChats(result.chats, false);
                    pick(this, result.gift);
                } else {
                    notFound();
                }
            }));
        }

        private void notFound() {
            BulletinFactory.of(this).createErrorBulletin(get("fakeGifts.catalog.linkNotFound")).show();
        }

        private static String slug(String text) {
            String result = text.trim();
            int index = result.indexOf("slug=");
            if (index >= 0) {
                result = result.substring(index + 5);
            } else if ((index = result.indexOf("/nft/")) >= 0) {
                result = result.substring(index + 5);
            }
            int end = 0;
            while (end < result.length() && (Character.isLetterOrDigit(result.charAt(end)) || result.charAt(end) == '-' || result.charAt(end) == '_')) {
                end++;
            }
            return result.substring(0, end);
        }
    }

    public static class Editor extends PureScreen {

        private final int id;

        public Editor(int id) {
            this.id = id;
        }

        private TL_stars.SavedStarGift gift() {
            return FakeGifts.find(currentAccount, id);
        }

        @Override
        public CharSequence getTitle() {
            final TL_stars.SavedStarGift gift = gift();
            return gift == null ? get("fakeGifts.list.giftTitle") : StarGiftSheet.getGiftName(gift.gift);
        }

        @Override
        public void build(Rows rows) {
            final TL_stars.SavedStarGift gift = gift();
            if (gift == null) {
                return;
            }
            final long from = DialogObject.getPeerDialogId(gift.from_id);
            rows.header(get("fakeGifts.editor.senderHeader"));
            rows.choice(get("fakeGifts.editor.sender"), null, new String[]{get("fakeGifts.editor.noSender"), get("fakeGifts.editor.anonymous"), get("fakeGifts.editor.chooseSender")}, gift.name_hidden ? 1 : from != 0 ? 2 : 0, value -> {
                if (value == 2) {
                    chooseSender();
                } else {
                    change(edited -> {
                        edited.from_id = null;
                        edited.name_hidden = value == 1;
                    });
                }
            }).value(gift.name_hidden ? get("fakeGifts.editor.anonymous") : from != 0 ? Peers.name(currentAccount, from) : get("fakeGifts.editor.noSender"));
            rows.header(get("fakeGifts.editor.captionHeader"));
            final String text = gift.message == null ? "" : gift.message.text;
            rows.action(text.isEmpty() ? get("fakeGifts.editor.captionPlaceholder") : text, null, () -> Prompt.show(this, get("fakeGifts.editor.captionHeader"), null, get("fakeGifts.editor.captionPlaceholder"), text, 1024, true, value -> {
                if (value.contentEquals(text)) {
                    return;
                }
                change(edited -> {
                    edited.message = null;
                    if (!value.trim().isEmpty()) {
                        edited.message = new TLRPC.TL_textWithEntities();
                        edited.message.text = value.trim();
                    }
                });
            }));
            rows.header(get("fakeGifts.editor.dateHeader"));
            rows.action(get("fakeGifts.editor.date"), null, this::chooseDate).value(LocaleController.formatDateTime(gift.date, true));
            rows.gap();
            rows.toggle(!gift.unsaved, get("fakeGifts.editor.shown"), null, value -> change(edited -> {
                edited.unsaved = !value;
                edited.pinned_to_top &= value;
            }));
            rows.toggle(gift.pinned_to_top, get("fakeGifts.editor.pinned"), null, value -> change(edited -> {
                edited.pinned_to_top = value;
                edited.unsaved &= !value;
            }));
            rows.footer(get("fakeGifts.editor.flagsFooter"));
            rows.action(get("fakeGifts.editor.delete"), null, () -> confirm(get("fakeGifts.editor.deleteTitle"), get("fakeGifts.editor.deleteText"), LocaleController.getString(R.string.Delete), true, () -> {
                FakeGifts.remove(currentAccount, id);
                finishFragment();
            })).red();
        }

        private void change(org.telegram.messenger.Utilities.Callback<TL_stars.SavedStarGift> change) {
            FakeGifts.edit(currentAccount, id, change);
            update();
        }

        private void chooseSender() {
            final Bundle args = new Bundle();
            args.putBoolean("onlySelect", true);
            args.putBoolean("checkCanWrite", false);
            args.putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_DEFAULT);
            final DialogsActivity picker = new DialogsActivity(args);
            picker.setDelegate((dialogs, dids, message, param, notify, scheduleDate, scheduleRepeatPeriod, topics) -> {
                final long peer = dids.isEmpty() ? 0 : Peers.base(currentAccount, dids.get(0).dialogId);
                if (peer != 0 && peer != UserConfig.getInstance(currentAccount).getClientUserId()) {
                    change(edited -> {
                        edited.from_id = MessagesController.getInstance(currentAccount).getPeer(peer);
                        edited.name_hidden = false;
                    });
                }
                dialogs.finishFragment();
                return true;
            });
            presentFragment(picker);
        }

        private void chooseDate() {
            if (getParentActivity() == null) {
                return;
            }
            final CharSequence[] options = {
                get("fakeGifts.editor.dateNow"), get("fakeGifts.editor.dateYesterday"), get("fakeGifts.editor.dateWeek"),
                get("fakeGifts.editor.dateMonth"), get("fakeGifts.editor.dateYear"), get("fakeGifts.editor.date") + "…"
            };
            final int[] fields = {Calendar.DATE, Calendar.DATE, Calendar.DATE, Calendar.MONTH, Calendar.YEAR};
            final int[] amounts = {0, -1, -7, -1, -1};
            showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(get("fakeGifts.editor.dateHeader"))
                .setItems(options, (dialog, which) -> {
                    if (which == fields.length) {
                        chooseDay();
                        return;
                    }
                    final Calendar calendar = Calendar.getInstance();
                    calendar.add(fields[which], amounts[which]);
                    setDate(calendar);
                })
                .create());
        }

        private void chooseDay() {
            final TL_stars.SavedStarGift gift = gift();
            if (gift == null || getParentActivity() == null) {
                return;
            }
            final Calendar calendar = Calendar.getInstance();
            calendar.setTimeInMillis(gift.date * 1000L);
            final DatePickerDialog dialog = new DatePickerDialog(getParentActivity(), (view, year, month, day) -> {
                calendar.set(year, month, day);
                setDate(calendar);
            }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH));
            dialog.getDatePicker().setMaxDate(System.currentTimeMillis());
            showDialog(dialog);
        }

        private void setDate(Calendar calendar) {
            final int date = (int) (Math.min(calendar.getTimeInMillis(), System.currentTimeMillis()) / 1000);
            change(edited -> edited.date = date);
        }
    }
}
