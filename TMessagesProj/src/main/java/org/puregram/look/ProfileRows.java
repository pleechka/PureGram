package org.puregram.look;

import static org.puregram.core.PureStrings.get;

import org.puregram.people.People;
import org.puregram.people.PeopleScreens;
import org.puregram.people.PeopleSettings;
import org.puregram.profile.RegDate;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LocaleController;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;

import java.util.ArrayList;
import java.util.Date;

public final class ProfileRows {

    public static final class Item {
        public final String title;
        public final String value;
        public long note;

        Item(String title, String value) {
            this.title = title;
            this.value = value;
        }
    }

    private ProfileRows() {
    }

    private static String date(int date) {
        return LocaleController.getInstance().getFormatterYear().format(new Date(date * 1000L));
    }

    public static void onClick(BaseFragment fragment, Item item, Runnable onChanged) {
        if (item.note != 0) {
            PeopleScreens.editNote(fragment, item.note, onChanged);
        } else {
            AndroidUtilities.addToClipboard(item.value);
            BulletinFactory.of(fragment).createCopyBulletin(get("appearance.profile.copied")).show();
        }
    }

    public static ArrayList<Item> build(int account, TLRPC.User user, TLRPC.Chat chat, Runnable onChanged) {
        final ArrayList<Item> result = new ArrayList<>();
        if (user == null && chat == null) {
            return result;
        }
        if (user != null && PeopleSettings.showsNote.get()) {
            final String note = People.note(account, user.id);
            if (!note.isEmpty()) {
                final Item item = new Item(get("people.card.note"), note.replace('\n', ' '));
                item.note = user.id;
                result.add(item);
            }
        }
        if (LookSettings.profileId.get()) {
            result.add(new Item(get("appearance.profile.idLabel"), user != null ? String.valueOf(user.id) : (ChatObject.isChannel(chat) ? "-100" : "-") + chat.id));
        }
        if (LookSettings.profileDataCenter.get()) {
            final int center = user != null ? user.photo == null ? 0 : user.photo.dc_id : chat.photo == null ? 0 : chat.photo.dc_id;
            if (center != 0) {
                result.add(new Item(get("appearance.profile.dataCenterLabel"), get("appearance.profile.dataCenterValue", "number", center)));
            }
        }
        if (LookSettings.profileDates.get()) {
            if (chat != null && chat.date > 0) {
                final String title = ChatObject.isChannel(chat) && !ChatObject.isNotInChat(chat) && !chat.creator ? "joinedLabel" : ChatObject.isChannelAndNotMegaGroup(chat) ? "channelCreatedLabel" : "groupCreatedLabel";
                result.add(new Item(get("appearance.profile." + title), date(chat.date)));
            } else if (user != null && user.mutual_contact && !user.self) {
                result.add(new Item(get("appearance.profile.mutualContactLabel"), get("appearance.profile.mutualContactValue")));
            }
        }
        if (user != null && !user.bot && RegDate.show.get()) {
            final String date = RegDate.text(account, user, onChanged);
            if (date != null) {
                result.add(new Item(get("regDate.profile.label"), date));
            }
        }
        return result;
    }
}
