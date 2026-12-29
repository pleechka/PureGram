package org.puregram.proxy;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;

final class ProxyServer {

    static final String VLESS = "vless";
    static final String VMESS = "vmess";
    static final String TROJAN = "trojan";
    static final String SHADOWSOCKS = "shadowsocks";

    static final String TCP = "tcp";
    static final String WS = "ws";
    static final String GRPC = "grpc";
    static final String HTTP_UPGRADE = "httpupgrade";
    static final String XHTTP = "xhttp";

    static final String NONE = "none";
    static final String TLS = "tls";
    static final String REALITY = "reality";

    String id = "";
    String kind = VLESS;
    String name = "";
    String address = "";
    int port;
    String uuid = "";
    String password = "";
    String method = "";
    String flow = "";
    String transport = TCP;
    String path = "";
    String host = "";
    String serviceName = "";
    String headerType = NONE;
    String mode = "";
    String security = NONE;
    String serverName = "";
    String fingerprint = "";
    ArrayList<String> alpn = new ArrayList<>();
    String publicKey = "";
    String shortId = "";
    String spiderX = "";
    String pinnedCertificate = "";

    ProxyServer(String kind, String name, String address, int port) {
        this.kind = kind;
        this.name = name == null || name.isEmpty() ? address : name;
        this.address = address;
        this.port = port;
    }

    private ProxyServer() {
    }

    String title() {
        switch (kind) {
            case VMESS:
                return "VMess";
            case TROJAN:
                return "Trojan";
            case SHADOWSOCKS:
                return "Shadowsocks";
            default:
                return "VLESS";
        }
    }

    ProxyServer identified() {
        final StringBuilder text = new StringBuilder();
        for (String part : new String[]{address.toLowerCase(Locale.ROOT), String.valueOf(port), uuid.toLowerCase(Locale.ROOT), flow, transport, path, host, serviceName, headerType, mode, security, serverName, publicKey, shortId}) {
            text.append(text.length() == 0 ? "" : "\u001f").append(part);
        }
        if (!kind.equals(VLESS)) {
            text.append('\u001f').append(kind).append('\u001f').append(password).append('\u001f').append(method);
        }
        long hash = 0xcbf29ce484222325L;
        for (byte value : text.toString().getBytes(StandardCharsets.UTF_8)) {
            hash = (hash ^ (value & 0xff)) * 0x100000001b3L;
        }
        id = Long.toHexString(hash);
        return this;
    }

    boolean sameAs(ProxyServer other) {
        return other != null && parameters().equals(other.parameters());
    }

    private String parameters() {
        final JSONObject json = toJson();
        json.remove("name");
        return json.toString();
    }

    JSONObject toJson() {
        final JSONObject json = new JSONObject();
        try {
            json.put("id", id).put("kind", kind).put("name", name).put("address", address).put("port", port);
            put(json, "uuid", uuid);
            put(json, "password", password);
            put(json, "method", method);
            put(json, "flow", flow);
            put(json, "transport", transport);
            put(json, "path", path);
            put(json, "host", host);
            put(json, "serviceName", serviceName);
            put(json, "headerType", headerType);
            put(json, "mode", mode);
            put(json, "security", security);
            put(json, "serverName", serverName);
            put(json, "fingerprint", fingerprint);
            put(json, "publicKey", publicKey);
            put(json, "shortId", shortId);
            put(json, "spiderX", spiderX);
            put(json, "pinnedCertificate", pinnedCertificate);
            if (!alpn.isEmpty()) {
                json.put("alpn", new JSONArray(alpn));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return json;
    }

    private static void put(JSONObject json, String key, String value) throws JSONException {
        if (!value.isEmpty()) {
            json.put(key, value);
        }
    }

    static ProxyServer fromJson(JSONObject json) {
        if (json == null || json.optString("id").isEmpty() || json.optString("address").isEmpty()) {
            return null;
        }
        final ProxyServer server = new ProxyServer();
        server.id = json.optString("id");
        server.kind = json.optString("kind", VLESS);
        server.name = json.optString("name");
        server.address = json.optString("address");
        server.port = json.optInt("port");
        server.uuid = json.optString("uuid");
        server.password = json.optString("password");
        server.method = json.optString("method");
        server.flow = json.optString("flow");
        server.transport = json.optString("transport", TCP);
        server.path = json.optString("path");
        server.host = json.optString("host");
        server.serviceName = json.optString("serviceName");
        server.headerType = json.optString("headerType", NONE);
        server.mode = json.optString("mode");
        server.security = json.optString("security", NONE);
        server.serverName = json.optString("serverName");
        server.fingerprint = json.optString("fingerprint");
        server.publicKey = json.optString("publicKey");
        server.shortId = json.optString("shortId");
        server.spiderX = json.optString("spiderX");
        server.pinnedCertificate = json.optString("pinnedCertificate");
        final JSONArray alpn = json.optJSONArray("alpn");
        for (int i = 0; alpn != null && i < alpn.length(); i++) {
            server.alpn.add(alpn.optString(i));
        }
        return server;
    }
}
