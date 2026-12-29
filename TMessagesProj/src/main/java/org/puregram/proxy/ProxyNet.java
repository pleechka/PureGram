package org.puregram.proxy;

import org.telegram.messenger.Utilities;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Authenticator;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.PasswordAuthentication;
import java.net.Proxy;
import java.net.Socket;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

final class ProxyNet {

    static final class Route {
        final String host;
        final int port;
        final String user;
        final String password;

        Route(String host, int port, String user, String password) {
            this.host = host;
            this.port = port;
            this.user = user == null ? "" : user;
            this.password = password == null ? "" : password;
        }
    }

    static final Route DIRECT = null;

    static final class Failure extends Exception {
        final String code;

        Failure(String code) {
            super(code);
            this.code = code;
        }
    }

    private static final int LIMIT = 4 << 20;
    private static final String TELEGRAM = "149.154.167.50";
    private static final int TELEGRAM_PORT = 443;

    private static final ConcurrentHashMap<String, Route> known = new ConcurrentHashMap<>();
    private static boolean installed;

    private ProxyNet() {
    }

    private static synchronized void remember(Route route) {
        known.put(route.host + ":" + route.port, route);
        if (!installed) {
            installed = true;
            Authenticator.setDefault(new Authenticator() {
                @Override
                protected PasswordAuthentication getPasswordAuthentication() {
                    final Route proxy = known.get(getRequestingHost() + ":" + getRequestingPort());
                    return proxy == null || !"SOCKS5".equals(getRequestingProtocol()) || proxy.user.isEmpty() ? null : new PasswordAuthentication(proxy.user, proxy.password.toCharArray());
                }
            });
        }
    }

    static void fetch(Subscription subscription, List<Route> routes) throws Failure {
        Failure failure = new Failure("network");
        for (Route route : routes) {
            try {
                fetch(subscription, route);
                return;
            } catch (Failure e) {
                failure = e;
                if (!e.code.equals("network")) {
                    break;
                }
            }
        }
        throw failure;
    }

    private static void fetch(Subscription subscription, Route route) throws Failure {
        final URL url;
        try {
            url = new URL(subscription.url);
        } catch (IOException e) {
            throw new Failure("invalidURL");
        }
        if (!isHttp(subscription.url) || url.getHost().isEmpty()) {
            throw new Failure("invalidURL");
        }
        HttpURLConnection connection = null;
        try {
            if (route != DIRECT) {
                remember(route);
            }
            connection = (HttpURLConnection) url.openConnection(route == DIRECT ? Proxy.NO_PROXY : new Proxy(Proxy.Type.SOCKS, new InetSocketAddress(route.host, route.port)));
            connection.setConnectTimeout(20_000);
            connection.setReadTimeout(20_000);
            connection.setUseCaches(false);
            connection.setRequestProperty("User-Agent", "PureGram/1.0 (Android)");
            connection.setRequestProperty("Accept", "*/*");
            if (ProxyOptions.sendHwid.get()) {
                connection.setRequestProperty("x-hwid", ProxyOptions.installationId());
                connection.setRequestProperty("x-device-os", "Android");
            }
            final int code = connection.getResponseCode();
            if (code < 200 || code > 299) {
                throw new Failure("http:" + code);
            }
            final byte[] data;
            try (InputStream input = connection.getInputStream()) {
                data = read(input);
            }
            final ArrayList<ProxyServer> servers = ProxyParser.parse(new String(data, StandardCharsets.UTF_8));
            if (servers.isEmpty()) {
                throw new Failure("empty");
            }
            subscription.servers = servers;
            subscription.updatedAt = System.currentTimeMillis();
            subscription.error = "";
            readHeaders(subscription, connection);
        } catch (IOException | RuntimeException e) {
            throw new Failure("network");
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static byte[] read(InputStream input) throws IOException, Failure {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        final byte[] buffer = new byte[16384];
        int count;
        while ((count = input.read(buffer)) > 0) {
            output.write(buffer, 0, count);
            if (output.size() > LIMIT) {
                throw new Failure("tooLarge");
            }
        }
        return output.toByteArray();
    }

    private static void readHeaders(Subscription subscription, HttpURLConnection connection) {
        String title = connection.getHeaderField("profile-title");
        if (title != null && subscription.name.isEmpty()) {
            final String decoded = title.startsWith("base64:") ? ProxyParser.decodeBase64(title.substring(7)) : null;
            subscription.name = (decoded == null ? title : decoded).trim();
        }
        final String usage = connection.getHeaderField("subscription-userinfo");
        if (usage != null) {
            long used = 0;
            for (String part : usage.split(";")) {
                final String[] pair = part.split("=", 2);
                if (pair.length < 2) {
                    continue;
                }
                final long value = number(pair[1].trim());
                switch (pair[0].trim().toLowerCase(Locale.ROOT)) {
                    case "upload":
                    case "download":
                        used += value;
                        break;
                    case "total":
                        subscription.total = value;
                        break;
                    case "expire":
                        subscription.expire = value;
                        break;
                }
            }
            subscription.used = used;
        }
        final long hours = number(String.valueOf(connection.getHeaderField("profile-update-interval")).trim());
        if (hours > 0) {
            subscription.providerHours = (int) Math.min(hours, 10_000);
        }
    }

    private static long number(String text) {
        try {
            return Math.max(0, Math.round(Double.parseDouble(text)));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static boolean isHttp(String text) {
        final String lower = text.toLowerCase(Locale.ROOT);
        return lower.startsWith("https://") || lower.startsWith("http://");
    }

    static int ping(ProxyServer server) {
        try (Socket socket = new Socket(Proxy.NO_PROXY)) {
            final InetSocketAddress address = new InetSocketAddress(InetAddress.getByName(server.address), server.port);
            final long started = System.nanoTime();
            socket.connect(address, 3000);
            return Math.max(1, (int) ((System.nanoTime() - started) / 1_000_000));
        } catch (Exception e) {
            return -1;
        }
    }

    static boolean reachesTelegram(Route tunnel) {
        try (Socket socket = new Socket(Proxy.NO_PROXY)) {
            socket.connect(new InetSocketAddress(tunnel.host, tunnel.port), 2000);
            socket.setSoTimeout(8000);
            final DataInputStream input = new DataInputStream(socket.getInputStream());
            socket.getOutputStream().write(new byte[]{5, 1, 2});
            if (input.readUnsignedByte() != 5 || input.readUnsignedByte() != 2) {
                return false;
            }
            final byte[] user = tunnel.user.getBytes(StandardCharsets.UTF_8);
            final byte[] password = tunnel.password.getBytes(StandardCharsets.UTF_8);
            final ByteBuffer login = ByteBuffer.allocate(3 + user.length + password.length);
            login.put((byte) 1).put((byte) user.length).put(user).put((byte) password.length).put(password);
            socket.getOutputStream().write(login.array());
            input.readByte();
            if (input.readByte() != 0) {
                return false;
            }
            final ByteBuffer target = ByteBuffer.allocate(10);
            target.put(new byte[]{5, 1, 0, 1}).put(InetAddress.getByName(TELEGRAM).getAddress()).putShort((short) TELEGRAM_PORT);
            socket.getOutputStream().write(target.array());
            final byte[] answer = new byte[10];
            input.readFully(answer);
            if (answer[1] != 0) {
                return false;
            }
            final ByteBuffer request = ByteBuffer.allocate(42).order(ByteOrder.LITTLE_ENDIAN);
            final byte[] nonce = new byte[16];
            Utilities.random.nextBytes(nonce);
            request.put((byte) 0xef).put((byte) 10).putLong(0).putLong((long) (System.currentTimeMillis() / 1000.0 * 4294967296.0) & ~3L).putInt(20).putInt(0xbe7e8ef1).put(nonce);
            socket.getOutputStream().write(request.array());
            return input.read() >= 0;
        } catch (Exception e) {
            return false;
        }
    }
}
