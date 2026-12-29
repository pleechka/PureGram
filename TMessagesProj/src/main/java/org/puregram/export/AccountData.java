package org.puregram.export;

import static org.puregram.core.PureStrings.get;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.history.History;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.tgnet.tl.TL_stories;

import java.util.ArrayList;

final class AccountData {

    static final String[][] LISTS = {{"contacts", "contacts"}, {"frequent", "frequent"}, {"sessions", "sessions"}, {"webSessions", "web_sessions"}, {"profilePictures", "profile_pictures"}, {"stories", "stories"}};
    private static final int STORIES = 2000;

    interface Writer {
        void write(String path, String text) throws Job.Failure;
    }

    private TLRPC.User self;
    private String about = "";
    private final ArrayList<TLRPC.User> contacts = new ArrayList<>();
    private final ArrayList<TLObject> frequent = new ArrayList<>();
    private ArrayList<TLRPC.TL_authorization> sessions = new ArrayList<>();
    private ArrayList<TLRPC.TL_webAuthorization> sites = new ArrayList<>();
    private final ArrayList<TLRPC.User> bots = new ArrayList<>();
    private final ArrayList<TLRPC.Photo> photos = new ArrayList<>();
    private final ArrayList<TL_stories.StoryItem> stories = new ArrayList<>();
    final ArrayList<Item.Media> photoFiles = new ArrayList<>();
    final ArrayList<Item.Media> storyFiles = new ArrayList<>();

    private AccountData() {
    }

    private static TLObject ask(int account, TLObject method, History.Stop stop) throws History.Failure {
        try {
            return History.request(account, method, stop);
        } catch (History.Failure e) {
            if (e.stopped) {
                throw e;
            }
            return null;
        }
    }

    static AccountData collect(int account, History.Stop stop) throws History.Failure {
        final AccountData data = new AccountData();
        final MessagesController controller = MessagesController.getInstance(account);
        data.self = UserConfig.getInstance(account).getCurrentUser();
        Job.ui(() -> {
            for (TLRPC.TL_contact contact : new ArrayList<>(ContactsController.getInstance(account).contacts)) {
                final TLRPC.User user = controller.getUser(contact.user_id);
                if (user != null) {
                    data.contacts.add(user);
                }
            }
            for (TLRPC.TL_topPeer top : MediaDataController.getInstance(account).hints) {
                final TLObject peer = controller.getUserOrChat(DialogObject.getPeerDialogId(top.peer));
                if (peer != null) {
                    data.frequent.add(peer);
                }
            }
        });
        final TLRPC.TL_users_getFullUser full = new TLRPC.TL_users_getFullUser();
        full.id = new TLRPC.TL_inputUserSelf();
        final TLObject info = ask(account, full, stop);
        if (info instanceof TLRPC.TL_users_userFull && ((TLRPC.TL_users_userFull) info).full_user.about != null) {
            data.about = ((TLRPC.TL_users_userFull) info).full_user.about;
        }
        final TLObject sessions = ask(account, new TL_account.getAuthorizations(), stop);
        if (sessions instanceof TL_account.authorizations) {
            data.sessions = ((TL_account.authorizations) sessions).authorizations;
        }
        final TLObject sites = ask(account, new TL_account.getWebAuthorizations(), stop);
        if (sites instanceof TL_account.webAuthorizations) {
            data.sites = ((TL_account.webAuthorizations) sites).authorizations;
            data.bots.addAll(((TL_account.webAuthorizations) sites).users);
        }
        final Format format = new Format();
        while (true) {
            final TLRPC.TL_photos_getUserPhotos method = new TLRPC.TL_photos_getUserPhotos();
            method.user_id = new TLRPC.TL_inputUserSelf();
            method.offset = data.photos.size();
            method.limit = 100;
            final TLObject page = ask(account, method, stop);
            if (!(page instanceof TLRPC.photos_Photos) || ((TLRPC.photos_Photos) page).photos.isEmpty()) {
                break;
            }
            for (TLRPC.Photo photo : ((TLRPC.photos_Photos) page).photos) {
                data.photos.add(photo);
                final Item.Media media = Item.photo(photo, "photo_" + data.photos.size() + "@" + format.file(photo.date) + ".jpg");
                if (media != null) {
                    media.parent = data.self;
                }
                data.photoFiles.add(media);
            }
            if (!(page instanceof TLRPC.TL_photos_photosSlice)) {
                break;
            }
        }
        int offset = 0;
        while (data.stories.size() < STORIES) {
            final TL_stories.TL_stories_getStoriesArchive method = new TL_stories.TL_stories_getStoriesArchive();
            method.peer = new TLRPC.TL_inputPeerSelf();
            method.offset_id = offset;
            method.limit = 100;
            final TLObject page = ask(account, method, stop);
            if (!(page instanceof TL_stories.TL_stories_stories) || ((TL_stories.TL_stories_stories) page).stories.isEmpty()) {
                break;
            }
            for (TL_stories.StoryItem story : ((TL_stories.TL_stories_stories) page).stories) {
                offset = story.id;
                if (story.media == null) {
                    continue;
                }
                story.dialogId = data.self.id;
                Item.Media media = null;
                final String name = "story_" + story.id + "@" + format.file(story.date);
                if (story.media.document != null) {
                    media = Item.document(story.media.document, story.id, format.file(story.date));
                    media.target = name + ".mp4";
                } else if (story.media.photo != null) {
                    media = Item.photo(story.media.photo, name + ".jpg");
                }
                if (media != null) {
                    media.parent = story;
                }
                data.stories.add(story);
                data.storyFiles.add(media);
            }
        }
        return data;
    }

    private static String phone(TLRPC.User user) {
        return user.phone == null || user.phone.isEmpty() ? "" : "+" + user.phone;
    }

    private static String username(TLObject peer) {
        final String name = DialogObject.getPublicUsername(peer);
        return name == null || name.isEmpty() ? "" : "@" + name;
    }

    private static String name(TLObject peer) {
        return peer instanceof TLRPC.User ? UserObject.getUserName((TLRPC.User) peer) : Json.text(((TLRPC.Chat) peer).title);
    }

    private String bot(long id) {
        for (TLRPC.User user : bots) {
            if (user.id == id) {
                return username(user);
            }
        }
        return "";
    }

    private static String path(Item.Media media) {
        return media == null || media.path == null ? Json.NOT_INCLUDED : media.path;
    }

    private static JSONObject section(String about, JSONArray list) throws JSONException {
        return new JSONObject().put("about", get("chatExport.output." + about)).put("list", list);
    }

    String json(Format format) throws JSONException {
        final JSONObject result = new JSONObject();
        result.put("about", get("chatExport.output.about"));
        result.put("personal_information", person(self).put("username", username(self)).put("bio", about));
        final JSONArray pictures = new JSONArray();
        for (int i = 0; i < photos.size(); i++) {
            pictures.put(Json.dated("date", photos.get(i).date, format).put("photo", path(photoFiles.get(i))));
        }
        result.put("profile_pictures", pictures);
        final JSONArray people = new JSONArray();
        for (TLRPC.User user : contacts) {
            people.put(person(user));
        }
        result.put("contacts", section("contactsAbout", people));
        final JSONArray top = new JSONArray();
        for (TLObject peer : frequent) {
            final String type = peer instanceof TLRPC.User ? "user" : !ChatObject.isChannel((TLRPC.Chat) peer) ? "private_group" : ((TLRPC.Chat) peer).megagroup ? "public_supergroup" : "public_channel";
            top.put(new JSONObject().put("id", peer instanceof TLRPC.User ? ((TLRPC.User) peer).id : ((TLRPC.Chat) peer).id).put("category", "people").put("type", type).put("name", name(peer)).put("rating", 0));
        }
        result.put("frequent_contacts", section("frequentAbout", top));
        final JSONArray devices = new JSONArray();
        for (TLRPC.TL_authorization session : sessions) {
            devices.put(Json.dated("last_active", session.date_active, format).put("last_ip", session.ip).put("last_country", session.country).put("last_region", session.region)
                .put("application_name", session.app_name).put("application_version", session.app_version).put("device_model", session.device_model).put("platform", session.platform).put("system_version", session.system_version)
                .put("created", format.iso(session.date_created)).put("created_unixtime", String.valueOf(session.date_created)));
        }
        result.put("sessions", section("sessionsAbout", devices));
        final JSONArray web = new JSONArray();
        for (TLRPC.TL_webAuthorization site : sites) {
            web.put(Json.dated("last_active", site.date_active, format).put("last_ip", site.ip).put("last_region", site.region).put("bot_username", bot(site.bot_id)).put("domain_name", site.domain)
                .put("browser", site.browser).put("platform", site.platform).put("created", format.iso(site.date_created)).put("created_unixtime", String.valueOf(site.date_created)));
        }
        result.put("web_sessions", section("webSessionsAbout", web));
        final JSONArray archive = new JSONArray();
        for (int i = 0; i < stories.size(); i++) {
            final TL_stories.StoryItem story = stories.get(i);
            archive.put(Json.dated("date", story.date, format).put("expires", format.iso(story.expire_date)).put("expires_unixtime", String.valueOf(story.expire_date))
                .put("pinned", story.pinned).put("media", path(storyFiles.get(i))).put("text", Json.text(story.caption)));
        }
        result.put("stories", archive);
        final String text = result.toString();
        return text.substring(0, text.length() - 1);
    }

    private static JSONObject person(TLRPC.User user) throws JSONException {
        return new JSONObject().put("user_id", user.id).put("first_name", Json.text(user.first_name)).put("last_name", Json.text(user.last_name)).put("phone_number", phone(user));
    }

    ArrayList<String[]> header() {
        final ArrayList<String[]> result = new ArrayList<>();
        result.add(new String[]{get("chatExport.output.name"), UserObject.getUserName(self)});
        result.add(new String[]{get("chatExport.output.phone"), phone(self)});
        result.add(new String[]{get("chatExport.output.username"), username(self)});
        result.add(new String[]{get("chatExport.output.bio"), about});
        return result;
    }

    void pages(Format format, Writer writer) throws Job.Failure {
        final ArrayList<ArrayList<Html.Entry>> lists = new ArrayList<>();
        for (int i = 0; i < LISTS.length; i++) {
            lists.add(new ArrayList<>());
        }
        for (TLRPC.User user : contacts) {
            lists.get(0).add(new Html.Entry(name(user)).line(get("chatExport.output.phone"), phone(user)));
        }
        for (TLObject peer : frequent) {
            lists.get(1).add(new Html.Entry(name(peer)).line(get("chatExport.output.username"), username(peer)));
        }
        for (TLRPC.TL_authorization session : sessions) {
            lists.get(2).add(new Html.Entry(session.app_name + " " + session.app_version)
                .line(get("chatExport.output.device"), session.device_model + ", " + session.platform + " " + session.system_version)
                .line(get("chatExport.output.ip"), session.ip)
                .line(get("chatExport.output.region"), (Json.text(session.region) + " " + Json.text(session.country)).trim())
                .line(get("chatExport.output.lastActive"), format.full(session.date_active))
                .line(get("chatExport.output.created"), format.full(session.date_created)));
        }
        for (TLRPC.TL_webAuthorization site : sites) {
            lists.get(3).add(new Html.Entry(site.domain)
                .line(get("chatExport.output.bot"), bot(site.bot_id))
                .line(get("chatExport.output.browser"), site.browser + ", " + site.platform)
                .line(get("chatExport.output.ip"), site.ip)
                .line(get("chatExport.output.region"), site.region)
                .line(get("chatExport.output.lastActive"), format.full(site.date_active))
                .line(get("chatExport.output.created"), format.full(site.date_created)));
        }
        for (int i = 0; i < photos.size(); i++) {
            if (photoFiles.get(i) != null && photoFiles.get(i).path != null) {
                lists.get(4).add(new Html.Entry(format.full(photos.get(i).date)).link("../" + photoFiles.get(i).path, null));
            }
        }
        for (int i = 0; i < stories.size(); i++) {
            if (storyFiles.get(i) != null && storyFiles.get(i).path != null) {
                lists.get(5).add(new Html.Entry(format.full(stories.get(i).date)).link("../" + storyFiles.get(i).path, stories.get(i).caption));
            }
        }
        for (int i = 0; i < LISTS.length; i++) {
            writer.write("lists/" + LISTS[i][1] + ".html", Html.list(get("chatExport.output." + LISTS[i][0]), null, lists.get(i), "../"));
        }
    }
}
