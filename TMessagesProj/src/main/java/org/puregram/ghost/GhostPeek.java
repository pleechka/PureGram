package org.puregram.ghost;

import org.puregram.core.PureStrings;
import org.puregram.core.Setting;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.Vector;
import org.telegram.tgnet.tl.TL_account;

import java.util.ArrayList;

public final class GhostPeek {

    private static final Setting.Str restore = new Setting.Str("ghostMode.peekRestore", "", true);
    private static boolean running;

    static {
        restore.exported = false;
    }

    private GhostPeek() {
    }

    private static TLRPC.InputPrivacyRule input(MessagesController controller, TLRPC.PrivacyRule rule, long skip) {
        if (rule instanceof TLRPC.TL_privacyValueAllowAll) {
            return new TLRPC.TL_inputPrivacyValueAllowAll();
        } else if (rule instanceof TLRPC.TL_privacyValueAllowContacts) {
            return new TLRPC.TL_inputPrivacyValueAllowContacts();
        } else if (rule instanceof TLRPC.TL_privacyValueAllowCloseFriends) {
            return new TLRPC.TL_inputPrivacyValueAllowCloseFriends();
        } else if (rule instanceof TLRPC.TL_privacyValueAllowPremium) {
            return new TLRPC.TL_inputPrivacyValueAllowPremium();
        } else if (rule instanceof TLRPC.TL_privacyValueAllowBots) {
            return new TLRPC.TL_inputPrivacyValueAllowBots();
        } else if (rule instanceof TLRPC.TL_privacyValueDisallowBots) {
            return new TLRPC.TL_inputPrivacyValueDisallowBots();
        } else if (rule instanceof TLRPC.TL_privacyValueDisallowAll) {
            return new TLRPC.TL_inputPrivacyValueDisallowAll();
        } else if (rule instanceof TLRPC.TL_privacyValueDisallowContacts) {
            return new TLRPC.TL_inputPrivacyValueDisallowContacts();
        } else if (rule instanceof TLRPC.TL_privacyValueAllowChatParticipants) {
            final TLRPC.TL_inputPrivacyValueAllowChatParticipants result = new TLRPC.TL_inputPrivacyValueAllowChatParticipants();
            result.chats.addAll(((TLRPC.TL_privacyValueAllowChatParticipants) rule).chats);
            return result;
        } else if (rule instanceof TLRPC.TL_privacyValueDisallowChatParticipants) {
            final TLRPC.TL_inputPrivacyValueDisallowChatParticipants result = new TLRPC.TL_inputPrivacyValueDisallowChatParticipants();
            result.chats.addAll(((TLRPC.TL_privacyValueDisallowChatParticipants) rule).chats);
            return result;
        } else if (rule instanceof TLRPC.TL_privacyValueAllowUsers) {
            final TLRPC.TL_inputPrivacyValueAllowUsers result = new TLRPC.TL_inputPrivacyValueAllowUsers();
            addUsers(controller, ((TLRPC.TL_privacyValueAllowUsers) rule).users, result.users, skip);
            return result.users.isEmpty() ? null : result;
        } else if (rule instanceof TLRPC.TL_privacyValueDisallowUsers) {
            final TLRPC.TL_inputPrivacyValueDisallowUsers result = new TLRPC.TL_inputPrivacyValueDisallowUsers();
            addUsers(controller, ((TLRPC.TL_privacyValueDisallowUsers) rule).users, result.users, skip);
            return result.users.isEmpty() ? null : result;
        }
        return null;
    }

    private static void addUsers(MessagesController controller, ArrayList<Long> from, ArrayList<TLRPC.InputUser> to, long skip) {
        for (long id : from) {
            if (id != skip) {
                to.add(controller.getInputUser(id));
            }
        }
    }

    private static boolean contains(TL_account.privacyRules rules, boolean allowed, long userId) {
        for (TLRPC.PrivacyRule rule : rules.rules) {
            if (allowed && rule instanceof TLRPC.TL_privacyValueAllowUsers && ((TLRPC.TL_privacyValueAllowUsers) rule).users.contains(userId)) {
                return true;
            }
            if (!allowed && rule instanceof TLRPC.TL_privacyValueDisallowUsers && ((TLRPC.TL_privacyValueDisallowUsers) rule).users.contains(userId)) {
                return true;
            }
        }
        return false;
    }

    private static boolean allows(TL_account.privacyRules rules, TLRPC.User user) {
        if (contains(rules, false, user.id)) {
            return false;
        }
        if (contains(rules, true, user.id)) {
            return true;
        }
        for (TLRPC.PrivacyRule rule : rules.rules) {
            if (rule instanceof TLRPC.TL_privacyValueAllowAll || rule instanceof TLRPC.TL_privacyValueAllowContacts && user.contact) {
                return true;
            }
        }
        return false;
    }

    private static TL_account.setPrivacy change(int account, TL_account.privacyRules rules, long userId, boolean allow, boolean disallow) {
        final MessagesController controller = MessagesController.getInstance(account);
        final TL_account.setPrivacy request = new TL_account.setPrivacy();
        request.key = new TLRPC.TL_inputPrivacyKeyStatusTimestamp();
        TLRPC.TL_inputPrivacyValueAllowUsers allowed = null;
        TLRPC.TL_inputPrivacyValueDisallowUsers disallowed = null;
        for (TLRPC.PrivacyRule rule : rules.rules) {
            final TLRPC.InputPrivacyRule input = input(controller, rule, userId);
            if (input == null) {
                continue;
            }
            if (input instanceof TLRPC.TL_inputPrivacyValueAllowUsers) {
                allowed = (TLRPC.TL_inputPrivacyValueAllowUsers) input;
            } else if (input instanceof TLRPC.TL_inputPrivacyValueDisallowUsers) {
                disallowed = (TLRPC.TL_inputPrivacyValueDisallowUsers) input;
            }
            request.rules.add(input);
        }
        if (allow) {
            if (allowed == null) {
                request.rules.add(0, allowed = new TLRPC.TL_inputPrivacyValueAllowUsers());
            }
            allowed.users.add(controller.getInputUser(userId));
        }
        if (disallow) {
            if (disallowed == null) {
                request.rules.add(0, disallowed = new TLRPC.TL_inputPrivacyValueDisallowUsers());
            }
            disallowed.users.add(controller.getInputUser(userId));
        }
        return request;
    }

    public static void peek(int account, TLRPC.User user, Utilities.Callback<String> done) {
        if (running) {
            return;
        }
        running = true;
        final Utilities.Callback<String> finish = text -> AndroidUtilities.runOnUIThread(() -> {
            running = false;
            done.run(text);
        });
        final ConnectionsManager connections = ConnectionsManager.getInstance(account);
        final TL_account.getPrivacy get = new TL_account.getPrivacy();
        get.key = new TLRPC.TL_inputPrivacyKeyStatusTimestamp();
        connections.sendRequest(get, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (!(response instanceof TL_account.privacyRules)) {
                finish.run(PureStrings.get("ghostMode.action.failed"));
                return;
            }
            final TL_account.privacyRules rules = (TL_account.privacyRules) response;
            MessagesController.getInstance(account).putUsers(rules.users, false);
            MessagesController.getInstance(account).putChats(rules.chats, false);
            if (allows(rules, user)) {
                fetch(account, user, finish);
                return;
            }
            final boolean disallowed = contains(rules, false, user.id);
            final boolean allowed = contains(rules, true, user.id);
            restore.set(account, user.id + "," + (allowed ? 0 : 1) + "," + (disallowed ? 1 : 0));
            Setting.prefs().edit().commit();
            connections.sendRequest(change(account, rules, user.id, true, false), (response2, error2) -> {
                if (error2 != null) {
                    AndroidUtilities.runOnUIThread(() -> restore.set(account, ""));
                    finish.run(PureStrings.get("ghostMode.action.failed"));
                    return;
                }
                fetch(account, user, text -> connections.sendRequest(change(account, rules, user.id, allowed, disallowed), (response3, error3) -> {
                    if (error3 == null) {
                        AndroidUtilities.runOnUIThread(() -> restore.set(account, ""));
                    }
                    finish.run(text);
                }));
            });
        }));
    }

    private static void fetch(int account, TLRPC.User user, Utilities.Callback<String> done) {
        final TLRPC.TL_users_getUsers request = new TLRPC.TL_users_getUsers();
        request.id.add(MessagesController.getInstance(account).getInputUser(user));
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            TLRPC.User loaded = null;
            if (response instanceof Vector) {
                for (Object object : ((Vector<?>) response).objects) {
                    if (object instanceof TLRPC.User && ((TLRPC.User) object).id == user.id) {
                        loaded = (TLRPC.User) object;
                    }
                }
            }
            if (loaded == null) {
                done.run(PureStrings.get("ghostMode.action.failed"));
                return;
            }
            final String name = UserObject.getFirstName(user);
            if (loaded.status instanceof TLRPC.TL_userStatusOnline || loaded.status instanceof TLRPC.TL_userStatusOffline) {
                done.run(PureStrings.get("ghostMode.profile.peekResult", "name", name, "status", LocaleController.formatUserStatus(account, loaded)));
            } else {
                done.run(PureStrings.get("ghostMode.profile.peekHidden", "name", name));
            }
        }));
    }

    public static void recover(int account) {
        final String saved = restore.get(account);
        if (saved.isEmpty() || running) {
            return;
        }
        final String[] parts = saved.split(",");
        if (parts.length != 3) {
            restore.set(account, "");
            return;
        }
        final long userId = Long.parseLong(parts[0]);
        final boolean added = "1".equals(parts[1]);
        final boolean removed = "1".equals(parts[2]);
        final TL_account.getPrivacy get = new TL_account.getPrivacy();
        get.key = new TLRPC.TL_inputPrivacyKeyStatusTimestamp();
        ConnectionsManager.getInstance(account).sendRequest(get, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (!(response instanceof TL_account.privacyRules)) {
                return;
            }
            final TL_account.privacyRules rules = (TL_account.privacyRules) response;
            MessagesController.getInstance(account).putUsers(rules.users, false);
            MessagesController.getInstance(account).putChats(rules.chats, false);
            final boolean allowed = contains(rules, true, userId) && !added;
            ConnectionsManager.getInstance(account).sendRequest(change(account, rules, userId, allowed, removed || contains(rules, false, userId)), (response2, error2) -> {
                if (error2 == null) {
                    AndroidUtilities.runOnUIThread(() -> restore.set(account, ""));
                }
            });
        }));
    }
}
