package org.puregram.messages;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_feed;

public final class Ads {

    private Ads() {
    }

    public static boolean removes() {
        return MessagesSettings.removeAds.get();
    }

    public static boolean blocks(TLObject request) {
        return (request instanceof TLRPC.TL_messages_getSponsoredMessages || request instanceof TLRPC.TL_contacts_getSponsoredPeers || request instanceof TL_feed.TL_feed_getSponsoredMessages) && removes();
    }

    public static boolean hidesPromo(TLRPC.TL_help_promoData data) {
        return removes() && (data.proxy || data.psa_type == null || data.psa_type.isEmpty());
    }

    public static void onChanged(int account) {
        AndroidUtilities.runOnUIThread(() -> MessagesController.getInstance(account).checkPromoInfo(true));
    }
}
