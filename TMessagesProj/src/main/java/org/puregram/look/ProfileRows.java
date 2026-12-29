package org.puregram.look;

import static org.puregram.core.PureStrings.get;

import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LocaleController;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Date;

public final class ProfileRows {

    public static final class Item {
        public final String title;
        public final String value;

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

    public static ArrayList<Item> build(TLRPC.User user, TLRPC.Chat chat) {
        final ArrayList<Item> result = new ArrayList<>();
        if (user == null && chat == null) {
            return result;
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
        return result;
    }
}
