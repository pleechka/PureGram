package org.puregram.proxy;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class Subscription {

    static final String[] INTERVALS = {"provider", "hours6", "hours12", "hours24", "manual"};

    String id = UUID.randomUUID().toString();
    String name = "";
    String url = "";
    List<ProxyServer> servers = new ArrayList<>();
    long used = -1;
    long total;
    long expire;
    int providerHours;
    String interval = INTERVALS[0];
    long updatedAt;
    String error = "";

    long intervalMillis() {
        switch (interval) {
            case "hours6":
                return 6 * 3600_000L;
            case "hours12":
                return 12 * 3600_000L;
            case "hours24":
                return 24 * 3600_000L;
            case "manual":
                return Long.MAX_VALUE;
            default:
                return Math.max(1, Math.min(providerHours > 0 ? providerHours : 24, 24 * 7)) * 3600_000L;
        }
    }

    Subscription copy() {
        final Subscription copy = new Subscription();
        copy.id = id;
        copy.name = name;
        copy.url = url;
        copy.servers = servers;
        copy.used = used;
        copy.total = total;
        copy.expire = expire;
        copy.providerHours = providerHours;
        copy.interval = interval;
        copy.updatedAt = updatedAt;
        copy.error = error;
        return copy;
    }

    JSONObject toJson() {
        try {
            final JSONArray list = new JSONArray();
            for (ProxyServer server : servers) {
                list.put(server.toJson());
            }
            return new JSONObject().put("id", id).put("name", name).put("url", url).put("servers", list).put("used", used).put("total", total).put("expire", expire)
                .put("providerHours", providerHours).put("interval", interval).put("updatedAt", updatedAt).put("error", error);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    static Subscription fromJson(JSONObject json) {
        if (json == null || json.optString("id").isEmpty()) {
            return null;
        }
        final Subscription result = new Subscription();
        result.id = json.optString("id");
        result.name = json.optString("name");
        result.url = json.optString("url");
        result.used = json.optLong("used", -1);
        result.total = json.optLong("total");
        result.expire = json.optLong("expire");
        result.providerHours = json.optInt("providerHours");
        result.interval = json.optString("interval", INTERVALS[0]);
        result.updatedAt = json.optLong("updatedAt");
        result.error = json.optString("error");
        final JSONArray list = json.optJSONArray("servers");
        for (int i = 0; list != null && i < list.length(); i++) {
            final ProxyServer server = ProxyServer.fromJson(list.optJSONObject(i));
            if (server != null) {
                result.servers.add(server);
            }
        }
        return result;
    }
}
