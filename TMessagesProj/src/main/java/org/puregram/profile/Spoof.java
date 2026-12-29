package org.puregram.profile;

import static org.puregram.core.PureStrings.get;

import android.os.Bundle;

import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.core.Peers;
import org.puregram.core.Setting;
import org.puregram.ui.PeerPicker;
import org.puregram.ui.Prompt;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.telegram.PhoneFormat.PhoneFormat;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.Set;

public final class Spoof {

    public static final Setting.Bool phoneEnabled = new Setting.Bool("networkSpoof.fakePhoneEnabled", false, true);
    public static final Setting.Str phone = new Setting.Str("networkSpoof.fakePhone", "", true);
    public static final Setting.Bool profilesEnabled = new Setting.Bool("networkSpoof.profileRedirectEnabled", false, true);
    public static final Setting.Json profiles = new Setting.Json("networkSpoof.profileRedirects", true);

    private Spoof() {
    }

    public static boolean replacesPhone(TLRPC.User user) {
        return user != null && user.self && phoneEnabled.getFor(user.id) && !phone.getFor(user.id).isEmpty();
    }

    public static String phone(TLRPC.User user) {
        return replacesPhone(user) ? phone.getFor(user.id) : user.phone;
    }

    public static boolean redirect(int account, Bundle arguments) {
        if (!profilesEnabled.get(account) || arguments.getLong("topic_id", 0) != 0 || arguments.getBoolean("my_profile", false) || arguments.getBoolean("saved", false)) {
            return false;
        }
        final long userId = arguments.getLong("user_id", 0);
        final long source = userId != 0 ? userId : -arguments.getLong("chat_id", 0);
        if (source == 0 || source == UserConfig.getInstance(account).getClientUserId()) {
            return false;
        }
        final JSONObject pairs = profiles.object(account);
        final long target = Peers.fromKey(pairs.optString(Peers.toKey(account, source)));
        if (target == 0 || target == source || (target > 0 ? Peers.user(account, target) == null : Peers.chat(account, target) == null)) {
            return false;
        }
        arguments.remove("user_id");
        arguments.remove("chat_id");
        arguments.remove("dialog_id");
        arguments.putLong(target > 0 ? "user_id" : "chat_id", Math.abs(target));
        return true;
    }

    public static class Main extends PureScreen {

        @Override
        public CharSequence getTitle() {
            return get("menu.tab.privacy.spoofing");
        }

        @Override
        public void build(Rows rows) {
            rows.link(get("networkSpoof.phone.title"), get("networkSpoof.phone.info"), Phone::new).icon(R.drawable.msg_calls).keywords(get("networkSpoof.phone.keywords"))
                .value(get(phoneEnabled.get(rows.account) ? "networkSpoof.menu.on" : "networkSpoof.menu.off"));
            rows.link(get("networkSpoof.profiles.title"), get("networkSpoof.profiles.info"), Profiles::new).icon(R.drawable.msg_openprofile).keywords(get("networkSpoof.profiles.keywords"))
                .value(get(profilesEnabled.get(rows.account) ? "networkSpoof.menu.on" : "networkSpoof.menu.off"));
        }
    }

    public static class Phone extends PureScreen {

        @Override
        public CharSequence getTitle() {
            return get("networkSpoof.phone.title");
        }

        @Override
        public void build(Rows rows) {
            final String number = phone.get(rows.account);
            rows.toggle(phoneEnabled.get(rows.account), get("networkSpoof.phone.enable"), null, value -> {
                phoneEnabled.set(rows.account, value);
                if (value && phone.get(rows.account).isEmpty()) {
                    edit();
                }
            }).keywords(get("networkSpoof.phone.keywords"));
            rows.action(get("networkSpoof.phone.numberHeader"), null, this::edit).value(number.isEmpty() ? null : PhoneFormat.getInstance().format("+" + number));
            rows.footer(get("networkSpoof.phone.footer"));
        }

        private void edit() {
            Prompt.show(this, get("networkSpoof.phone.numberHeader"), null, "+7 900 000-00-00", phone.get(currentAccount), 24, false, text -> {
                final String digits = PhoneFormat.stripExceptNumbers(text);
                phone.set(currentAccount, digits.substring(0, Math.min(15, digits.length())));
            });
        }
    }

    public static class Profiles extends PureScreen {

        @Override
        public CharSequence getTitle() {
            return get("networkSpoof.profiles.title");
        }

        @Override
        public void build(Rows rows) {
            rows.toggle(profilesEnabled, get("networkSpoof.profiles.enable"), null).keywords(get("networkSpoof.profiles.keywords"));
            rows.footer(get("networkSpoof.profiles.footer"));
            rows.header(get("networkSpoof.profiles.pairsHeader"));
            final JSONObject pairs = profiles.object(rows.account);
            for (Iterator<String> keys = pairs.keys(); keys.hasNext(); ) {
                final String source = keys.next();
                rows.action(get("networkSpoof.profiles.pair", "source", name(source), "target", name(pairs.optString(source))), null,
                    () -> confirm(get("networkSpoof.profiles.remove"), get("networkSpoof.profiles.removeConfirm"), get("networkSpoof.profiles.remove"), true, () -> {
                        final JSONObject left = profiles.object(currentAccount);
                        left.remove(source);
                        profiles.put(currentAccount, left);
                    }));
            }
            rows.action(get("networkSpoof.profiles.add"), null, this::add).icon(R.drawable.msg_add);
        }

        private String name(String key) {
            final String name = Peers.name(currentAccount, Peers.fromKey(key));
            return name == null || name.isEmpty() ? get("networkSpoof.profiles.unknownPeer") : name;
        }

        private void add() {
            PeerPicker.open(this, get("networkSpoof.profiles.pickSource"), Collections.emptySet(), sources -> {
                if (sources.isEmpty()) {
                    return;
                }
                AndroidUtilities.runOnUIThread(() -> PeerPicker.open(this, get("networkSpoof.profiles.pickTarget"), Collections.emptySet(), targets -> save(sources, targets)), 400);
            });
        }

        private void save(Set<Long> sources, Set<Long> targets) {
            if (targets.isEmpty()) {
                return;
            }
            final long target = targets.iterator().next();
            final JSONObject pairs = profiles.object(currentAccount);
            try {
                for (long source : new ArrayList<>(sources)) {
                    if (source != target) {
                        pairs.put(Peers.toKey(currentAccount, source), Peers.toKey(currentAccount, target));
                    }
                }
            } catch (JSONException e) {
                return;
            }
            profiles.put(currentAccount, pairs);
            profilesEnabled.set(currentAccount, true);
        }
    }
}
