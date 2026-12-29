package org.puregram.gifts;

import static org.puregram.core.PureStrings.get;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;
import org.puregram.core.Files;
import org.puregram.core.Peers;
import org.puregram.core.Setting;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.Stars.StarGiftSheet;
import org.telegram.ui.Stars.StarsController;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;

public final class FakeGifts {

    public static final Setting.Bool enabled = new Setting.Bool("fakeGifts.isEnabled", false);
    public static final Setting.Str stars = new Setting.Str("fakeGifts.localStars", "");

    private static final long FRESH = 24 * 60 * 60 * 1000L;

    static final class Store {
        final int account;
        final long userId;
        final ArrayList<TL_stars.SavedStarGift> gifts = new ArrayList<>();
        final HashMap<Integer, Long> refreshed = new HashMap<>();
        boolean checked;

        Store(int account, long userId) {
            this.account = account;
            this.userId = userId;
        }
    }

    private static final HashMap<Long, Store> stores = new HashMap<>();

    private FakeGifts() {
    }

    public static void start() {
        Setting.observe(setting -> {
            if (setting == null || setting == enabled || setting == stars) {
                AndroidUtilities.runOnUIThread(() -> {
                    for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
                        if (UserConfig.getInstance(account).isClientActivated()) {
                            refresh(account);
                            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.starBalanceUpdated);
                        }
                    }
                });
            }
        });
    }

    public static boolean isLocal(TL_stars.SavedStarGift gift) {
        return gift != null && gift.msg_id < 0 && (gift.flags & 8) != 0;
    }

    public static boolean withoutSender(TL_stars.SavedStarGift gift) {
        return isLocal(gift) && gift.from_id == null && !gift.name_hidden;
    }

    static Store store(int account) {
        final long userId = UserConfig.getInstance(account).getClientUserId();
        Store store = stores.get(userId);
        if (store == null) {
            store = new Store(account, userId);
            if (userId != 0) {
                read(store);
                stores.put(userId, store);
                loadSenders(store);
            }
        }
        return store;
    }

    static TL_stars.SavedStarGift find(int account, int id) {
        for (TL_stars.SavedStarGift gift : store(account).gifts) {
            if (gift.msg_id == id) {
                return gift;
            }
        }
        return null;
    }

    private static File file(Store store) {
        return new File(Files.directory("gifts"), store.userId + ".json");
    }

    private static void read(Store store) {
        final JSONArray array = Files.readArray(file(store));
        for (int i = 0; i < array.length(); i++) {
            try {
                final JSONObject object = array.getJSONObject(i);
                final SerializedData data = new SerializedData(Base64.decode(object.getString("gift"), Base64.NO_WRAP));
                final TL_stars.TL_savedStarGift gift = new TL_stars.TL_savedStarGift();
                gift.gift = TL_stars.StarGift.TLdeserialize(data, data.readInt32(true), true);
                gift.msg_id = object.getInt("id");
                gift.date = object.getInt("date");
                gift.name_hidden = object.optBoolean("anonymous");
                gift.unsaved = object.optBoolean("hidden");
                gift.pinned_to_top = object.optBoolean("pinned");
                gift.gift_num = object.optInt("number");
                final long from = object.optLong("from");
                gift.from_id = from == 0 ? null : MessagesController.getInstance(store.account).getPeer(from);
                final String text = object.optString("text");
                if (!text.isEmpty()) {
                    final SerializedData content = new SerializedData(Base64.decode(text, Base64.NO_WRAP));
                    gift.message = TLRPC.TL_textWithEntities.TLdeserialize(content, content.readInt32(true), true);
                }
                if (gift.gift == null) {
                    continue;
                }
                complete(store, gift);
                store.gifts.add(gift);
                store.refreshed.put(gift.msg_id, object.optLong("at"));
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
    }

    private static void write(Store store) {
        final JSONArray array = new JSONArray();
        for (TL_stars.SavedStarGift gift : store.gifts) {
            try {
                final JSONObject object = new JSONObject();
                object.put("id", gift.msg_id);
                object.put("gift", encode(gift.gift));
                object.put("date", gift.date);
                object.put("anonymous", gift.name_hidden);
                object.put("hidden", gift.unsaved);
                object.put("pinned", gift.pinned_to_top);
                object.put("number", gift.gift_num);
                object.put("from", DialogObject.getPeerDialogId(gift.from_id));
                if (gift.message != null) {
                    object.put("text", encode(gift.message));
                }
                final Long at = store.refreshed.get(gift.msg_id);
                object.put("at", at == null ? 0 : at);
                array.put(object);
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
        final File file = file(store);
        final String text = array.toString();
        Utilities.globalQueue.postRunnable(() -> Files.write(file, text));
    }

    private static String encode(TLObject object) {
        final SerializedData data = new SerializedData(object.getObjectSize());
        object.serializeToStream(data);
        final String result = Base64.encodeToString(data.toByteArray(), Base64.NO_WRAP);
        data.cleanup();
        return result;
    }

    private static TL_stars.StarGift copy(TL_stars.StarGift gift) {
        final SerializedData output = new SerializedData(gift.getObjectSize());
        gift.serializeToStream(output);
        final SerializedData input = new SerializedData(output.toByteArray());
        output.cleanup();
        return TL_stars.StarGift.TLdeserialize(input, input.readInt32(true), true);
    }

    private static void loadSenders(Store store) {
        final HashSet<Long> ids = new HashSet<>();
        for (TL_stars.SavedStarGift gift : store.gifts) {
            final long id = DialogObject.getPeerDialogId(gift.from_id);
            if (id != 0) {
                ids.add(id);
            }
        }
        if (ids.isEmpty()) {
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            for (long id : ids) {
                Peers.object(store.account, id);
            }
            AndroidUtilities.runOnUIThread(() -> refresh(store.account));
        });
    }

    private static void complete(Store store, TL_stars.SavedStarGift gift) {
        gift.can_upgrade = false;
        gift.convert_stars = 0;
        gift.upgrade_stars = 0;
        gift.flags = 8 | (gift.from_id != null ? 2 : 0) | (gift.message != null ? 4 : 0) | (gift.gift_num != 0 ? TLObject.FLAG_19 : 0);
        if (!(gift.gift instanceof TL_stars.TL_starGiftUnique)) {
            return;
        }
        final TL_stars.StarGift unique = gift.gift;
        unique.owner_id = null;
        unique.owner_address = null;
        unique.gift_address = null;
        unique.host_id = null;
        unique.theme_peer = null;
        unique.resell_amount = null;
        unique.resale_ton_only = false;
        unique.onchain_sale = false;
        unique.fixed_sale = false;
        unique.my_sale = false;
        unique.theme_available = false;
        unique.offer_min_stars = 0;
        unique.offer_min_amount = 0;
        unique.fee_bps = 0;
        unique.craft_chance_permille = 0;
        unique.owner_name = UserObject.getUserName(UserConfig.getInstance(store.account).getCurrentUser());
        unique.flags &= ~(1 | 4 | 8 | TLObject.FLAG_4 | TLObject.FLAG_10 | TLObject.FLAG_12 | TLObject.FLAG_13 | TLObject.FLAG_16 | TLObject.FLAG_18 | TLObject.FLAG_20);
        unique.flags |= 2;
        for (Iterator<TL_stars.StarGiftAttribute> iterator = unique.attributes.iterator(); iterator.hasNext(); ) {
            if (iterator.next() instanceof TL_stars.starGiftAttributeOriginalDetails) {
                iterator.remove();
            }
        }
        final TL_stars.starGiftAttributeOriginalDetails details = new TL_stars.starGiftAttributeOriginalDetails();
        details.recipient_id = MessagesController.getInstance(store.account).getPeer(store.userId);
        details.date = gift.date;
        if (!gift.name_hidden && gift.from_id != null) {
            details.sender_id = gift.from_id;
            details.flags |= 1;
        }
        if (gift.message != null) {
            details.message = gift.message;
            details.flags |= 2;
        }
        unique.attributes.add(details);
    }

    static TL_stars.SavedStarGift add(int account, TL_stars.StarGift gift, long from, boolean anonymous, TLRPC.TL_textWithEntities text, int number) {
        final Store store = store(account);
        final TL_stars.TL_savedStarGift result = new TL_stars.TL_savedStarGift();
        try {
            result.gift = copy(gift);
        } catch (Exception e) {
            FileLog.e(e);
        }
        if (result.gift == null || store.userId == 0) {
            return null;
        }
        int id = -1;
        for (TL_stars.SavedStarGift other : store.gifts) {
            id = Math.min(id, other.msg_id - 1);
        }
        result.msg_id = id;
        result.date = ConnectionsManager.getInstance(account).getCurrentTime();
        result.name_hidden = anonymous;
        result.from_id = from == 0 || from == store.userId ? null : MessagesController.getInstance(account).getPeer(from);
        result.message = text == null || text.text == null || text.text.isEmpty() ? null : text;
        result.gift_num = number;
        store.gifts.add(0, result);
        store.refreshed.put(id, System.currentTimeMillis());
        changed(account, result);
        return result;
    }

    static void edit(int account, int id, Utilities.Callback<TL_stars.SavedStarGift> change) {
        final Store store = store(account);
        final TL_stars.SavedStarGift old = find(account, id);
        if (old == null) {
            return;
        }
        final TL_stars.TL_savedStarGift gift = new TL_stars.TL_savedStarGift();
        gift.gift = old.gift;
        gift.msg_id = old.msg_id;
        gift.saved_id = old.saved_id + 1;
        gift.date = old.date;
        gift.name_hidden = old.name_hidden;
        gift.unsaved = old.unsaved;
        gift.pinned_to_top = old.pinned_to_top;
        gift.gift_num = old.gift_num;
        gift.from_id = old.from_id;
        gift.message = old.message;
        change.run(gift);
        store.gifts.set(store.gifts.indexOf(old), gift);
        changed(account, gift);
    }

    private static void changed(int account, TL_stars.SavedStarGift gift) {
        final Store store = store(account);
        complete(store, gift);
        write(store);
        refresh(account);
    }

    static void remove(int account, int id) {
        final Store store = store(account);
        store.gifts.remove(find(account, id));
        store.refreshed.remove(id);
        write(store);
        refresh(account);
    }

    static void removeAll(int account) {
        final Store store = store(account);
        store.gifts.clear();
        store.refreshed.clear();
        write(store);
        refresh(account);
    }

    public static int count(int account, TLRPC.UserFull info) {
        if (info == null) {
            return 0;
        }
        final boolean own = enabled.get() && info.id == UserConfig.getInstance(account).getClientUserId();
        return info.stargifts_count + (own ? store(account).gifts.size() : 0);
    }

    private static ArrayList<StarsController.GiftsList> lists(int account) {
        final long userId = UserConfig.getInstance(account).getClientUserId();
        final StarsController controller = StarsController.getInstance(account);
        final ArrayList<StarsController.GiftsList> result = new ArrayList<>();
        final StarsController.GiftsList list = controller.getProfileGiftsList(userId, false);
        if (list != null) {
            result.add(list);
        }
        final StarsController.GiftsCollections collections = controller.getProfileGiftCollectionsList(userId, false);
        if (collections != null && collections.all != null && collections.all != list) {
            result.add(collections.all);
        }
        return result;
    }

    private static void refresh(int account) {
        final long userId = UserConfig.getInstance(account).getClientUserId();
        for (StarsController.GiftsList list : lists(account)) {
            if (list.endReached || list.lastOffset != null) {
                merge(list);
                NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.starUserGiftsLoaded, userId, list);
            }
        }
    }

    public static void strip(StarsController.GiftsList list) {
        for (int i = list.gifts.size() - 1; i >= 0; i--) {
            if (isLocal(list.gifts.get(i))) {
                list.gifts.remove(i);
            }
        }
    }

    public static void merge(StarsController.GiftsList list) {
        strip(list);
        list.totalCount = Math.max(0, list.totalCount - list.pureLocal);
        list.pureLocal = 0;
        if (!enabled.get() || !lists(list.currentAccount).contains(list)) {
            return;
        }
        final Store store = store(list.currentAccount);
        if (store.gifts.isEmpty()) {
            return;
        }
        update(store);
        int position = 0;
        while (position < list.gifts.size() && list.gifts.get(position).pinned_to_top) {
            position++;
        }
        final ArrayList<TL_stars.SavedStarGift> others = new ArrayList<>();
        for (TL_stars.SavedStarGift gift : store.gifts) {
            if (!matches(list, gift)) {
                continue;
            }
            list.pureLocal++;
            if (gift.pinned_to_top && !gift.unsaved) {
                list.gifts.add(position++, gift);
            } else {
                others.add(gift);
            }
        }
        for (TL_stars.SavedStarGift gift : others) {
            int index = -1;
            for (int i = position; list.sort_by_date && i < list.gifts.size(); i++) {
                if (list.gifts.get(i).date < gift.date) {
                    index = i;
                    break;
                }
            }
            if (index >= 0) {
                list.gifts.add(index, gift);
            } else if (list.endReached) {
                list.gifts.add(gift);
            }
        }
        list.totalCount += list.pureLocal;
    }

    private static boolean matches(StarsController.GiftsList list, TL_stars.SavedStarGift gift) {
        if (gift.unsaved ? !list.isInclude_hidden() : !list.isInclude_displayed()) {
            return false;
        }
        if (gift.gift instanceof TL_stars.TL_starGiftUnique) {
            return list.isInclude_unique();
        }
        if (!gift.gift.limited) {
            return list.isInclude_unlimited();
        }
        return gift.gift.upgrade_stars > 0 ? list.isInclude_upgradable() : list.isInclude_limited();
    }

    public static boolean togglePinned(StarsController.GiftsList list, TL_stars.SavedStarGift gift, boolean pin) {
        if (!isLocal(gift)) {
            return false;
        }
        gift.pinned_to_top = pin;
        if (pin) {
            gift.unsaved = false;
        }
        changed(list.currentAccount, gift);
        return true;
    }

    private static void update(Store store) {
        if (store.checked) {
            return;
        }
        store.checked = true;
        final long now = System.currentTimeMillis();
        boolean stale = false;
        for (TL_stars.SavedStarGift gift : store.gifts) {
            final Long at = store.refreshed.get(gift.msg_id);
            stale |= !(gift.gift instanceof TL_stars.TL_starGiftUnique) && (at == null || now - at > FRESH);
        }
        if (!stale) {
            return;
        }
        StarsController.getInstance(store.account).getStarGiftsCached((catalog, hash, time, users, chats) -> AndroidUtilities.runOnUIThread(() -> {
            if (catalog == null) {
                return;
            }
            boolean changed = false;
            for (TL_stars.SavedStarGift gift : store.gifts) {
                final Long at = store.refreshed.get(gift.msg_id);
                if (gift.gift instanceof TL_stars.TL_starGiftUnique || at != null && now - at <= FRESH) {
                    continue;
                }
                for (TL_stars.StarGift fresh : catalog) {
                    if (fresh != null && fresh.id == gift.gift.id && !(fresh instanceof TL_stars.TL_starGiftUnique)) {
                        gift.gift = fresh;
                        store.refreshed.put(gift.msg_id, now);
                        changed = true;
                        break;
                    }
                }
            }
            if (changed) {
                write(store);
                refresh(store.account);
            }
        }));
    }

    public static TLObject answer(int account, TLObject request) {
        if (request instanceof TL_stars.saveStarGift) {
            final TL_stars.saveStarGift save = (TL_stars.saveStarGift) request;
            if (!isLocal(save.stargift)) {
                return null;
            }
            final int id = ((TL_stars.TL_inputSavedStarGiftUser) save.stargift).msg_id;
            AndroidUtilities.runOnUIThread(() -> {
                final TL_stars.SavedStarGift gift = find(account, id);
                if (gift != null) {
                    gift.unsaved = save.unsave;
                    if (gift.unsaved) {
                        gift.pinned_to_top = false;
                    }
                    changed(account, gift);
                }
            });
            return new TLRPC.TL_boolTrue();
        }
        if (request instanceof TL_stars.updateStarGiftCollection) {
            final TL_stars.updateStarGiftCollection update = (TL_stars.updateStarGiftCollection) request;
            for (int i = update.order.size() - 1; i >= 0; i--) {
                if (isLocal(update.order.get(i))) {
                    update.order.remove(i);
                }
            }
        }
        return null;
    }

    private static boolean isLocal(TL_stars.InputSavedStarGift input) {
        return input instanceof TL_stars.TL_inputSavedStarGiftUser && ((TL_stars.TL_inputSavedStarGiftUser) input).msg_id < 0;
    }

    public static void menu(ItemOptions options, StarGiftSheet sheet, int account, TL_stars.SavedStarGift saved, MessageObject message, TL_stars.StarGift gift) {
        if (!enabled.get() || gift == null) {
            return;
        }
        if (isLocal(saved)) {
            options.add(R.drawable.msg_edit, get("fakeGifts.menu.edit"), () -> {
                sheet.dismiss();
                edit(LaunchActivity.getSafeLastFragment(), saved);
            });
            options.add(R.drawable.msg_delete, get("fakeGifts.menu.delete"), true, () -> {
                sheet.dismiss();
                remove(account, saved.msg_id);
            });
            return;
        }
        options.add(R.drawable.menu_gift_add, get("fakeGifts.menu.add"), () -> {
            long from = 0;
            boolean anonymous = false;
            TLRPC.TL_textWithEntities text = null;
            int number = 0;
            if (saved != null) {
                from = DialogObject.getPeerDialogId(saved.from_id);
                anonymous = saved.name_hidden;
                text = saved.message;
                number = saved.gift_num;
            } else if (message != null && message.messageOwner != null && message.messageOwner.action instanceof TLRPC.TL_messageActionStarGift) {
                final TLRPC.TL_messageActionStarGift action = (TLRPC.TL_messageActionStarGift) message.messageOwner.action;
                from = action.from_id != null ? DialogObject.getPeerDialogId(action.from_id) : message.isOutOwner() ? 0 : message.getDialogId();
                anonymous = action.name_hidden;
                text = action.message;
                number = action.gift_num;
            }
            final TL_stars.SavedStarGift added = add(account, gift, anonymous ? 0 : from, anonymous, text, number);
            if (added != null) {
                added(sheet.getBulletinFactory(), added, () -> {
                    sheet.dismiss();
                    edit(LaunchActivity.getSafeLastFragment(), added);
                });
            }
        });
    }

    public static void menu(ItemOptions options, BaseFragment fragment, TL_stars.SavedStarGift saved) {
        if (enabled.get() && isLocal(saved)) {
            options.add(R.drawable.msg_edit, get("fakeGifts.menu.edit"), () -> edit(fragment, saved));
            options.add(R.drawable.msg_delete, get("fakeGifts.menu.delete"), true, () -> remove(fragment.getCurrentAccount(), saved.msg_id));
        }
    }

    static void added(BulletinFactory factory, TL_stars.SavedStarGift gift, Runnable edit) {
        factory.createEmojiBulletin(gift.gift.getDocument(), get("fakeGifts.toast.added"), get("fakeGifts.toast.edit"), edit).show();
    }

    static void edit(BaseFragment fragment, TL_stars.SavedStarGift gift) {
        if (fragment != null) {
            fragment.presentFragment(new GiftScreens.Editor(gift.msg_id));
        }
    }

    public static long stars(long real) {
        final String value = stars.get();
        if (value.isEmpty()) {
            return real;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return real;
        }
    }

    public static TL_stars.StarsAmount stars(TL_stars.StarsAmount real) {
        return stars.get().isEmpty() ? real : TL_stars.StarsAmount.ofStars(stars(0));
    }

    static void setStars(String text) {
        final StringBuilder digits = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            final int digit = Character.digit(text.charAt(i), 10);
            if (digit >= 0) {
                digits.append(digit);
            }
        }
        while (digits.length() > 1 && digits.charAt(0) == '0') {
            digits.deleteCharAt(0);
        }
        stars.set(digits.length() > 18 ? "999999999999999999" : digits.toString());
    }
}
