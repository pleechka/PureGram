package org.puregram.proxy;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class XrayConfig {

    private XrayConfig() {
    }

    static String make(ProxyServer server, int port, String user, String password) {
        try {
            final JSONObject inbound = new JSONObject().put("tag", "socks-in").put("listen", Proxies.HOST).put("port", port).put("protocol", "socks")
                .put("settings", new JSONObject().put("auth", "password").put("udp", false)
                    .put("accounts", new JSONArray().put(new JSONObject().put("user", user).put("pass", password))));
            final JSONObject outbound = new JSONObject().put("tag", "proxy").put("protocol", server.kind).put("settings", settings(server)).put("streamSettings", stream(server));
            return new JSONObject()
                .put("log", new JSONObject().put("loglevel", "none"))
                .put("inbounds", new JSONArray().put(inbound))
                .put("outbounds", new JSONArray().put(outbound).put(new JSONObject().put("tag", "direct").put("protocol", "freedom")))
                .put("stats", new JSONObject())
                .put("policy", new JSONObject().put("system", new JSONObject().put("statsOutboundUplink", true).put("statsOutboundDownlink", true)))
                .toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JSONObject settings(ProxyServer server) throws JSONException {
        final JSONObject target = new JSONObject().put("address", server.address).put("port", server.port);
        switch (server.kind) {
            case ProxyServer.VLESS: {
                final JSONObject user = new JSONObject().put("id", server.uuid).put("encryption", "none");
                put(user, "flow", server.flow);
                return new JSONObject().put("vnext", new JSONArray().put(target.put("users", new JSONArray().put(user))));
            }
            case ProxyServer.VMESS: {
                final JSONObject user = new JSONObject().put("id", server.uuid).put("security", server.method.isEmpty() ? "auto" : server.method);
                return new JSONObject().put("vnext", new JSONArray().put(target.put("users", new JSONArray().put(user))));
            }
            case ProxyServer.SHADOWSOCKS:
                target.put("method", server.method);
            default:
                return new JSONObject().put("servers", new JSONArray().put(target.put("password", server.password)));
        }
    }

    private static JSONObject stream(ProxyServer server) throws JSONException {
        final String path = server.path.isEmpty() ? "/" : server.path;
        final JSONObject stream = new JSONObject().put("network", server.transport).put("security", server.security);
        switch (server.transport) {
            case ProxyServer.WS:
                stream.put("wsSettings", put(new JSONObject().put("path", path), "host", server.host));
                break;
            case ProxyServer.GRPC:
                stream.put("grpcSettings", new JSONObject().put("serviceName", server.serviceName));
                break;
            case ProxyServer.HTTP_UPGRADE:
                stream.put("httpupgradeSettings", put(new JSONObject().put("path", path), "host", server.host));
                break;
            case ProxyServer.XHTTP:
                stream.put("xhttpSettings", put(put(new JSONObject().put("path", path), "host", server.host), "mode", server.mode));
                break;
            default:
                if (server.headerType.equals("http")) {
                    final JSONObject request = new JSONObject().put("path", new JSONArray().put(path));
                    if (!server.host.isEmpty()) {
                        request.put("headers", new JSONObject().put("Host", new JSONArray().put(server.host)));
                    }
                    stream.put("tcpSettings", new JSONObject().put("header", new JSONObject().put("type", "http").put("request", request)));
                }
                break;
        }
        if (server.security.equals(ProxyServer.TLS)) {
            final JSONObject tls = new JSONObject();
            put(tls, "pinnedPeerCertSha256", server.pinnedCertificate);
            put(tls, "serverName", server.serverName);
            put(tls, "fingerprint", server.fingerprint);
            if (!server.alpn.isEmpty()) {
                tls.put("alpn", new JSONArray(server.alpn));
            }
            stream.put("tlsSettings", tls);
        } else if (server.security.equals(ProxyServer.REALITY)) {
            final JSONObject reality = new JSONObject().put("publicKey", server.publicKey).put("fingerprint", server.fingerprint.isEmpty() ? "chrome" : server.fingerprint);
            put(reality, "serverName", server.serverName);
            put(reality, "shortId", server.shortId);
            put(reality, "spiderX", server.spiderX);
            stream.put("realitySettings", reality);
        }
        return stream;
    }

    private static JSONObject put(JSONObject json, String key, String value) throws JSONException {
        return value.isEmpty() ? json : json.put(key, value);
    }
}
