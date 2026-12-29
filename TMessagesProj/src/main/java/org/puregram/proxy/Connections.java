package org.puregram.proxy;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URL;
import java.util.List;

public final class Connections {

    public static final class Blocked extends IOException {
        Blocked() {
            super("proxy");
        }
    }

    private Connections() {
    }

    public static HttpURLConnection open(URL url) throws IOException {
        final List<ProxyNet.Route> routes = Proxies.routes(false);
        if (routes.isEmpty()) {
            throw new Blocked();
        }
        final ProxyNet.Route route = routes.get(0);
        if (route == ProxyNet.DIRECT) {
            return (HttpURLConnection) url.openConnection(Proxy.NO_PROXY);
        }
        ProxyNet.remember(route);
        return (HttpURLConnection) url.openConnection(new Proxy(Proxy.Type.SOCKS, new InetSocketAddress(route.host, route.port)));
    }
}
