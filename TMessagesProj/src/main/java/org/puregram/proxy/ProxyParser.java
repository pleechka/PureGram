package org.puregram.proxy;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class ProxyParser {

    private static final List<String> CIPHERS = Arrays.asList(
        "aes-128-gcm", "aes-256-gcm", "chacha20-poly1305", "chacha20-ietf-poly1305", "xchacha20-poly1305", "xchacha20-ietf-poly1305", "none", "plain",
        "2022-blake3-aes-128-gcm", "2022-blake3-aes-256-gcm", "2022-blake3-chacha20-poly1305");
    private static final List<String> VMESS_CIPHERS = Arrays.asList("aes-128-gcm", "chacha20-poly1305", "none", "zero");
    private static final List<String> KINDS = Arrays.asList(ProxyServer.VLESS, ProxyServer.VMESS, ProxyServer.TROJAN, ProxyServer.SHADOWSOCKS);

    private ProxyParser() {
    }

    static ArrayList<ProxyServer> parse(String text) {
        final ArrayList<ProxyServer> found = parse(text, true);
        final ArrayList<ProxyServer> result = new ArrayList<>();
        final HashSet<String> seen = new HashSet<>();
        for (ProxyServer server : found) {
            if (seen.add(server.identified().id)) {
                result.add(server);
            }
        }
        return result;
    }

    private static ArrayList<ProxyServer> parse(String source, boolean base64) {
        final String text = source.trim();
        if (text.startsWith("{") || text.startsWith("[")) {
            return parseJson(text);
        }
        if (text.contains("://")) {
            final ArrayList<ProxyServer> result = new ArrayList<>();
            for (String line : text.split("[\\r\\n]+")) {
                final ProxyServer server = parseLink(line.trim());
                if (server != null) {
                    result.add(server);
                }
            }
            return result;
        }
        final String decoded = base64 && !text.isEmpty() ? decodeBase64(text) : null;
        return decoded == null ? new ArrayList<>() : parse(decoded, false);
    }

    private static ProxyServer parseLink(String link) {
        final int separator = link.indexOf("://");
        if (separator < 0) {
            return null;
        }
        final String body = link.substring(separator + 3);
        try {
            switch (link.substring(0, separator).toLowerCase(Locale.ROOT)) {
                case "vless":
                    return parseUrl(body, ProxyServer.VLESS);
                case "trojan":
                    return parseUrl(body, ProxyServer.TROJAN);
                case "vmess":
                    return body.contains("@") ? parseUrl(body, ProxyServer.VMESS) : parseVmess(body);
                case "ss":
                    return parseShadowsocks(body);
                default:
                    return null;
            }
        } catch (JSONException | RuntimeException e) {
            return null;
        }
    }

    private static ProxyServer parseVmess(String body) throws JSONException {
        final String json = decodeBase64(body.split("[#?]", 2)[0]);
        if (json == null) {
            return null;
        }
        final JSONObject object = new JSONObject(json);
        final String address = object.optString("add").trim();
        final int port = port(object.optString("port").trim());
        final String id = object.optString("id").trim();
        if (address.isEmpty() || port == 0 || id.isEmpty()) {
            return null;
        }
        final ProxyServer server = new ProxyServer(ProxyServer.VMESS, object.optString("ps").trim(), address, port);
        server.uuid = id;
        server.method = vmessCipher(object.optString("scy").trim());
        final HashMap<String, String> query = new HashMap<>();
        for (String key : new String[]{"path", "host", "sni", "alpn", "fp", "pbk", "sid", "spx", "pcs"}) {
            query.put(key, object.optString(key).trim());
        }
        final String network = object.optString("net").trim().toLowerCase(Locale.ROOT);
        query.put("type", network);
        query.put("security", object.optString("tls").trim());
        if (network.equals("xhttp") || network.equals("splithttp")) {
            query.put("mode", object.optString("type").trim());
        } else if (network.isEmpty() || network.equals("tcp") || network.equals("raw")) {
            query.put("headertype", object.optString("type").trim());
        }
        return applyStream(query, server) ? server : null;
    }

    private static ProxyServer parseShadowsocks(String text) {
        final String[] named = splitName(text);
        final String[] parts = named[0].split("\\?", 2);
        String body = parts[0];
        if (!body.contains("@")) {
            body = decodeBase64(body.endsWith("/") ? body.substring(0, body.length() - 1) : body);
        }
        final int at = body == null ? -1 : body.lastIndexOf('@');
        if (at < 0) {
            return null;
        }
        final String user = decode(body.substring(0, at));
        final String credentials = user.contains(":") ? user : decodeBase64(user);
        final int colon = credentials == null ? -1 : credentials.indexOf(':');
        final Map<String, String> query = query(parts.length > 1 ? parts[1] : "");
        if (colon < 0 || !value(query, "plugin").isEmpty()) {
            return null;
        }
        final String[] endpoint = endpoint(body.substring(at + 1));
        if (endpoint == null) {
            return null;
        }
        final ProxyServer server = shadowsocks(named[1], endpoint[0], port(endpoint[1]), credentials.substring(0, colon), credentials.substring(colon + 1));
        return server != null && applyStream(query, server) ? server : null;
    }

    private static ProxyServer parseUrl(String text, String kind) {
        final String[] named = splitName(text);
        final String[] parts = named[0].split("\\?", 2);
        final int at = parts[0].lastIndexOf('@');
        if (at <= 0) {
            return null;
        }
        final String user = decode(parts[0].substring(0, at));
        final String[] endpoint = endpoint(parts[0].substring(at + 1));
        if (endpoint == null) {
            return null;
        }
        final Map<String, String> query = query(parts.length > 1 ? parts[1] : "");
        final ProxyServer server = new ProxyServer(kind, named[1], endpoint[0], port(endpoint[1]));
        switch (kind) {
            case ProxyServer.VLESS:
                if (!isPlain(value(query, "encryption"))) {
                    return null;
                }
                server.uuid = user;
                server.flow = value(query, "flow");
                break;
            case ProxyServer.TROJAN:
                server.password = user;
                if (value(query, "security").isEmpty()) {
                    query.put("security", ProxyServer.TLS);
                }
                break;
            default:
                server.uuid = user;
                server.method = vmessCipher(value(query, "encryption"));
                break;
        }
        return applyStream(query, server) ? server : null;
    }

    private static boolean applyStream(Map<String, String> query, ProxyServer server) {
        final String transport = transport(value(query, "type"));
        final String security = security(value(query, "security"));
        if (transport == null || security == null) {
            return false;
        }
        server.transport = transport;
        server.security = security;
        server.path = value(query, "path");
        server.host = value(query, "host");
        server.serviceName = query.containsKey("servicename") ? value(query, "servicename") : transport.equals(ProxyServer.GRPC) ? server.path : "";
        server.headerType = value(query, "headertype").equals("http") ? "http" : ProxyServer.NONE;
        server.mode = value(query, "mode");
        server.serverName = query.containsKey("sni") ? value(query, "sni") : value(query, "peer");
        server.fingerprint = value(query, "fp");
        for (String protocol : value(query, "alpn").split(",")) {
            if (!protocol.trim().isEmpty()) {
                server.alpn.add(protocol.trim());
            }
        }
        server.publicKey = value(query, "pbk");
        server.shortId = value(query, "sid");
        server.spiderX = value(query, "spx");
        server.pinnedCertificate = value(query, "pcs");
        return !security.equals(ProxyServer.REALITY) || !server.publicKey.isEmpty();
    }

    private static ArrayList<ProxyServer> parseJson(String text) {
        final ArrayList<ProxyServer> result = new ArrayList<>();
        final JSONArray configs = new JSONArray();
        try {
            final Object value = new JSONTokener(text).nextValue();
            if (value instanceof JSONArray) {
                for (int i = 0; i < ((JSONArray) value).length(); i++) {
                    configs.put(((JSONArray) value).opt(i));
                }
            } else {
                configs.put(value);
            }
        } catch (JSONException e) {
            return result;
        }
        for (int i = 0; i < configs.length(); i++) {
            final JSONObject config = configs.optJSONObject(i);
            final JSONArray outbounds = config == null ? null : config.optJSONArray("outbounds");
            for (int a = 0; outbounds != null && a < outbounds.length(); a++) {
                final JSONObject outbound = outbounds.optJSONObject(a);
                if (outbound == null) {
                    continue;
                }
                final ProxyServer server;
                if (KINDS.contains(outbound.optString("protocol"))) {
                    server = xray(outbound, outbound.optString("protocol"), config.optString("remarks"));
                } else if (KINDS.contains(outbound.optString("type"))) {
                    server = singBox(outbound, outbound.optString("type"));
                } else {
                    continue;
                }
                if (server != null) {
                    result.add(server);
                }
            }
        }
        return result;
    }

    private static ProxyServer xray(JSONObject outbound, String kind, String remarks) {
        final JSONObject settings = object(outbound, "settings");
        JSONObject target = settings;
        JSONObject user = settings;
        final JSONArray next = settings.optJSONArray("vnext");
        final JSONArray servers = settings.optJSONArray("servers");
        if (next != null && next.optJSONObject(0) != null) {
            target = next.optJSONObject(0);
            final JSONArray users = target.optJSONArray("users");
            user = users == null ? null : users.optJSONObject(0);
        } else if (servers != null && servers.optJSONObject(0) != null) {
            user = target = servers.optJSONObject(0);
        }
        final String address = target.optString("address");
        final int port = port(target.optString("port"));
        if (address.isEmpty() || port == 0 || user == null) {
            return null;
        }
        final String tag = outbound.optString("tag");
        final String name = !remarks.isEmpty() ? remarks : !tag.isEmpty() && !tag.equals("proxy") ? tag : address;
        final ProxyServer server = server(kind, name, address, port, user.optString("id"), user.optString("password"), user.optString(kind.equals(ProxyServer.VMESS) ? "security" : "method"));
        if (server == null) {
            return null;
        }
        if (kind.equals(ProxyServer.VLESS)) {
            if (!isPlain(user.optString("encryption"))) {
                return null;
            }
            server.flow = user.optString("flow");
        }
        final JSONObject stream = object(outbound, "streamSettings");
        final String transport = transport(stream.optString("network"));
        final String security = security(stream.optString("security"));
        if (transport == null || security == null) {
            return null;
        }
        server.transport = transport;
        server.security = security;
        switch (transport) {
            case ProxyServer.WS: {
                final JSONObject ws = object(stream, "wsSettings");
                server.path = ws.optString("path");
                server.host = ws.has("host") ? ws.optString("host") : object(ws, "headers").optString("Host");
                break;
            }
            case ProxyServer.GRPC:
                server.serviceName = object(stream, "grpcSettings").optString("serviceName");
                break;
            case ProxyServer.HTTP_UPGRADE: {
                final JSONObject upgrade = object(stream, "httpupgradeSettings");
                server.path = upgrade.optString("path");
                server.host = upgrade.optString("host");
                break;
            }
            case ProxyServer.XHTTP: {
                final JSONObject xhttp = object(stream, stream.has("xhttpSettings") ? "xhttpSettings" : "splithttpSettings");
                server.path = xhttp.optString("path");
                server.host = xhttp.optString("host");
                server.mode = xhttp.optString("mode");
                break;
            }
            default: {
                final JSONObject header = object(object(stream, stream.has("tcpSettings") ? "tcpSettings" : "rawSettings"), "header");
                if (header.optString("type").equals("http")) {
                    server.headerType = "http";
                    server.path = first(object(header, "request"), "path");
                    server.host = first(object(object(header, "request"), "headers"), "Host");
                }
                break;
            }
        }
        if (security.equals(ProxyServer.TLS)) {
            final JSONObject tls = object(stream, "tlsSettings");
            server.serverName = tls.optString("serverName");
            server.fingerprint = tls.optString("fingerprint");
            server.alpn = strings(tls, "alpn");
            server.pinnedCertificate = tls.optString("pinnedPeerCertSha256");
        } else if (security.equals(ProxyServer.REALITY)) {
            final JSONObject reality = object(stream, "realitySettings");
            server.serverName = reality.optString("serverName");
            server.fingerprint = reality.optString("fingerprint");
            server.publicKey = reality.has("publicKey") ? reality.optString("publicKey") : reality.optString("password");
            server.shortId = reality.optString("shortId");
            server.spiderX = reality.optString("spiderX");
            if (server.publicKey.isEmpty()) {
                return null;
            }
        }
        return server;
    }

    private static ProxyServer singBox(JSONObject outbound, String kind) {
        final String address = outbound.optString("server");
        final int port = port(outbound.optString("server_port"));
        if (address.isEmpty() || port == 0 || !outbound.optString("plugin").isEmpty()) {
            return null;
        }
        final ProxyServer server = server(kind, outbound.optString("tag"), address, port, outbound.optString("uuid"), outbound.optString("password"), outbound.optString(kind.equals(ProxyServer.VMESS) ? "security" : "method"));
        if (server == null) {
            return null;
        }
        if (kind.equals(ProxyServer.VLESS)) {
            server.flow = outbound.optString("flow");
        }
        final JSONObject transport = outbound.optJSONObject("transport");
        if (transport != null) {
            server.path = transport.optString("path");
            switch (transport.optString("type").toLowerCase(Locale.ROOT)) {
                case "ws":
                    server.transport = ProxyServer.WS;
                    server.host = object(transport, "headers").optString("Host");
                    break;
                case "grpc":
                    server.transport = ProxyServer.GRPC;
                    server.serviceName = transport.optString("service_name");
                    break;
                case "httpupgrade":
                    server.transport = ProxyServer.HTTP_UPGRADE;
                    server.host = transport.optString("host");
                    break;
                case "http":
                    server.headerType = "http";
                    server.host = first(transport, "host");
                    break;
                default:
                    return null;
            }
        }
        final JSONObject tls = object(outbound, "tls");
        if (tls.optBoolean("enabled")) {
            server.serverName = tls.optString("server_name");
            server.alpn = strings(tls, "alpn");
            if (object(tls, "utls").optBoolean("enabled")) {
                server.fingerprint = object(tls, "utls").optString("fingerprint");
            }
            final JSONObject reality = object(tls, "reality");
            server.security = reality.optBoolean("enabled") ? ProxyServer.REALITY : ProxyServer.TLS;
            if (server.security.equals(ProxyServer.REALITY)) {
                server.publicKey = reality.optString("public_key");
                server.shortId = reality.optString("short_id");
                if (server.publicKey.isEmpty()) {
                    return null;
                }
            }
        }
        return server;
    }

    private static ProxyServer server(String kind, String name, String address, int port, String uuid, String password, String method) {
        if (kind.equals(ProxyServer.SHADOWSOCKS)) {
            return shadowsocks(name, address, port, method, password);
        }
        final boolean trojan = kind.equals(ProxyServer.TROJAN);
        if ((trojan ? password : uuid).isEmpty()) {
            return null;
        }
        final ProxyServer server = new ProxyServer(kind, name, address, port);
        if (trojan) {
            server.password = password;
        } else {
            server.uuid = uuid;
            server.method = kind.equals(ProxyServer.VMESS) ? vmessCipher(method) : "";
        }
        return server;
    }

    private static ProxyServer shadowsocks(String name, String address, int port, String method, String password) {
        if (port == 0 || password.isEmpty() || !CIPHERS.contains(method.toLowerCase(Locale.ROOT))) {
            return null;
        }
        final ProxyServer server = new ProxyServer(ProxyServer.SHADOWSOCKS, name, address, port);
        server.method = method.toLowerCase(Locale.ROOT);
        server.password = password;
        return server;
    }

    private static String vmessCipher(String value) {
        final String cipher = value.toLowerCase(Locale.ROOT);
        return VMESS_CIPHERS.contains(cipher) ? cipher : "auto";
    }

    private static String transport(String value) {
        switch (value.toLowerCase(Locale.ROOT)) {
            case "ws":
            case "websocket":
                return ProxyServer.WS;
            case "grpc":
            case "gun":
                return ProxyServer.GRPC;
            case "httpupgrade":
                return ProxyServer.HTTP_UPGRADE;
            case "xhttp":
            case "splithttp":
                return ProxyServer.XHTTP;
            case "tcp":
            case "raw":
            case "":
                return ProxyServer.TCP;
            default:
                return null;
        }
    }

    private static String security(String value) {
        switch (value.toLowerCase(Locale.ROOT)) {
            case "tls":
                return ProxyServer.TLS;
            case "reality":
                return ProxyServer.REALITY;
            case "none":
            case "":
                return ProxyServer.NONE;
            default:
                return null;
        }
    }

    private static boolean isPlain(String encryption) {
        return encryption.isEmpty() || encryption.equals("none");
    }

    private static String[] endpoint(String text) {
        final int slash = text.indexOf('/');
        final String value = slash >= 0 ? text.substring(0, slash) : text;
        final int colon = value.lastIndexOf(':');
        if (colon <= 0 || port(value.substring(colon + 1)) == 0) {
            return null;
        }
        final String address = value.substring(0, colon).replace("[", "").replace("]", "");
        return address.isEmpty() ? null : new String[]{address, value.substring(colon + 1)};
    }

    private static int port(String text) {
        try {
            final int port = Integer.parseInt(text);
            return port > 0 && port <= 65535 ? port : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String[] splitName(String text) {
        final int hash = text.indexOf('#');
        return hash < 0 ? new String[]{text, ""} : new String[]{text.substring(0, hash), decode(text.substring(hash + 1)).trim()};
    }

    private static HashMap<String, String> query(String text) {
        final HashMap<String, String> result = new HashMap<>();
        for (String part : text.split("&")) {
            final int equals = part.indexOf('=');
            if (equals > 0) {
                result.put(decode(part.substring(0, equals)).toLowerCase(Locale.ROOT), decode(part.substring(equals + 1)));
            }
        }
        return result;
    }

    private static String value(Map<String, String> query, String key) {
        final String value = query.get(key);
        return value == null ? "" : value;
    }

    private static String decode(String text) {
        try {
            return URLDecoder.decode(text.replace("+", "%2B"), "UTF-8");
        } catch (Exception e) {
            return text;
        }
    }

    static String decodeBase64(String text) {
        try {
            final byte[] data = Base64.decode(text.replaceAll("\\s", "").replace('-', '+').replace('_', '/'), Base64.DEFAULT);
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static JSONObject object(JSONObject parent, String key) {
        final JSONObject value = parent.optJSONObject(key);
        return value == null ? new JSONObject() : value;
    }

    private static ArrayList<String> strings(JSONObject parent, String key) {
        final ArrayList<String> result = new ArrayList<>();
        final JSONArray array = parent.optJSONArray(key);
        for (int i = 0; array != null && i < array.length(); i++) {
            result.add(array.optString(i));
        }
        return result;
    }

    private static String first(JSONObject parent, String key) {
        final ArrayList<String> values = strings(parent, key);
        return !values.isEmpty() ? values.get(0) : parent.opt(key) instanceof String ? parent.optString(key) : "";
    }
}
