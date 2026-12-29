package org.puregram.tiktok;

import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.proxy.Connections;
import org.telegram.messenger.Utilities;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class TikTokClient {

    static final class Failure extends Exception {
        final String code;
        final int http;

        Failure(String code) {
            this(code, 0);
        }

        Failure(String code, int http) {
            super(code);
            this.code = code;
            this.http = http;
        }
    }

    static final class Item {
        String id;
        String author;
        int width;
        int height;
        double duration;
        ArrayList<String> video = new ArrayList<>();
        ArrayList<ArrayList<String>> photos = new ArrayList<>();
    }

    private static final String AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final String MARKER = "id=\"__UNIVERSAL_DATA_FOR_REHYDRATION__\"";
    private static final int PAGE_LIMIT = 8 << 20;
    private static final long FILE_LIMIT = 1L << 30;

    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    private volatile HttpURLConnection current;
    private volatile boolean cancelled;

    void cancel() {
        cancelled = true;
        final HttpURLConnection connection = current;
        if (connection != null) {
            Utilities.globalQueue.postRunnable(connection::disconnect);
        }
    }

    String resolve(String url) throws Failure {
        try {
            final HttpURLConnection connection = open(url, null);
            try {
                return connection.getURL().toString();
            } finally {
                connection.disconnect();
            }
        } catch (IOException e) {
            throw failure(e);
        }
    }

    Item item(String id) throws Failure {
        final String page;
        try {
            final HttpURLConnection connection = open("https://www.tiktok.com/@_/video/" + id, null);
            try (InputStream input = connection.getInputStream()) {
                final ByteArrayOutputStream output = new ByteArrayOutputStream();
                final byte[] buffer = new byte[1 << 16];
                int count;
                while ((count = input.read(buffer)) > 0) {
                    output.write(buffer, 0, count);
                    if (output.size() > PAGE_LIMIT) {
                        throw new Failure("parse");
                    }
                }
                page = new String(output.toByteArray(), StandardCharsets.UTF_8);
            } finally {
                connection.disconnect();
            }
        } catch (IOException e) {
            throw failure(e);
        }
        return parse(page, id);
    }

    void download(List<String> mirrors, File target, Utilities.Callback2<Long, Long> progress) throws Failure {
        Failure failure = new Failure("unavailable");
        for (String url : mirrors) {
            try {
                download(url, target, progress);
                return;
            } catch (Failure e) {
                failure = e;
                if (e.code.equals("cancelled") || e.code.equals("tooLarge") || e.code.equals("proxy")) {
                    break;
                }
            }
        }
        throw failure;
    }

    private void download(String url, File target, Utilities.Callback2<Long, Long> progress) throws Failure {
        try {
            final HttpURLConnection connection = open(url, "https://www.tiktok.com/");
            try (InputStream input = connection.getInputStream(); OutputStream output = new FileOutputStream(target)) {
                final String header = connection.getHeaderField("Content-Length");
                final long total = header == null || connection.getContentEncoding() != null ? 0 : Long.parseLong(header);
                final byte[] buffer = new byte[1 << 16];
                long done = 0;
                int count;
                while ((count = input.read(buffer)) > 0) {
                    if (cancelled) {
                        throw new Failure("cancelled");
                    }
                    output.write(buffer, 0, count);
                    done += count;
                    if (done > FILE_LIMIT) {
                        throw new Failure("tooLarge");
                    }
                    progress.run(done, total);
                }
                if (done == 0 || total > 0 && done < total) {
                    throw new Failure("network");
                }
            } finally {
                connection.disconnect();
            }
        } catch (IOException | NumberFormatException e) {
            throw failure(e);
        }
    }

    private Failure failure(Exception e) {
        return new Failure(cancelled ? "cancelled" : e instanceof Connections.Blocked ? "proxy" : "network");
    }

    private HttpURLConnection open(String address, String referer) throws IOException, Failure {
        String url = address;
        for (int step = 0; step < 10; step++) {
            if (cancelled) {
                throw new Failure("cancelled");
            }
            final URL parsed = new URL(url);
            if (!"https".equalsIgnoreCase(parsed.getProtocol()) || !TikTokLinks.isAllowed(parsed.getHost())) {
                throw new Failure("badLink");
            }
            final HttpURLConnection connection = Connections.open(parsed);
            current = connection;
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(30_000);
            connection.setReadTimeout(30_000);
            connection.setUseCaches(false);
            connection.setRequestProperty("User-Agent", AGENT);
            connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            connection.setRequestProperty("Accept", referer == null ? "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8" : "*/*");
            if (referer != null) {
                connection.setRequestProperty("Referer", referer);
                connection.setRequestProperty("Accept-Encoding", "identity");
            }
            final URI uri;
            try {
                uri = parsed.toURI();
            } catch (Exception e) {
                throw new Failure("badLink");
            }
            for (Map.Entry<String, List<String>> entry : cookies.get(uri, new HashMap<>()).entrySet()) {
                if (!entry.getValue().isEmpty()) {
                    connection.setRequestProperty(entry.getKey(), TextUtils.join("; ", entry.getValue()));
                }
            }
            final int code = connection.getResponseCode();
            final Map<String, List<String>> headers = new HashMap<>(connection.getHeaderFields());
            headers.remove(null);
            cookies.put(uri, headers);
            if (code >= 300 && code < 400 && connection.getHeaderField("Location") != null) {
                url = new URL(parsed, connection.getHeaderField("Location")).toString();
                connection.disconnect();
                continue;
            }
            if (code < 200 || code > 299) {
                connection.disconnect();
                throw new Failure("http", code);
            }
            return connection;
        }
        throw new Failure("network");
    }

    private static Item parse(String html, String id) throws Failure {
        final int marker = html.indexOf(MARKER);
        final int start = marker < 0 ? -1 : html.indexOf('>', marker);
        final int end = start < 0 ? -1 : html.indexOf("</script>", start);
        if (end < 0) {
            throw new Failure("parse");
        }
        final JSONObject detail;
        try {
            detail = new JSONObject(html.substring(start + 1, end)).getJSONObject("__DEFAULT_SCOPE__").getJSONObject("webapp.video-detail");
        } catch (JSONException e) {
            throw new Failure("parse");
        }
        final JSONObject info = detail.optJSONObject("itemInfo");
        final JSONObject post = info == null ? null : info.optJSONObject("itemStruct");
        if (detail.optInt("statusCode") != 0 || post == null) {
            throw new Failure("unavailable");
        }
        final Item item = new Item();
        item.id = id;
        final JSONObject author = post.optJSONObject("author");
        item.author = author == null ? "" : author.optString("uniqueId");
        final JSONObject images = post.optJSONObject("imagePost");
        final JSONArray list = images == null ? null : images.optJSONArray("images");
        if (list != null && list.length() > 0) {
            for (int i = 0; i < list.length(); i++) {
                final JSONObject image = list.optJSONObject(i);
                final JSONObject address = image == null ? null : image.optJSONObject("imageURL");
                final ArrayList<String> urls = urls(address == null ? null : address.optJSONArray("urlList"));
                if (!urls.isEmpty()) {
                    Collections.sort(urls, (a, b) -> Boolean.compare(isJpeg(b), isJpeg(a)));
                    item.photos.add(urls);
                }
            }
            if (item.photos.isEmpty()) {
                throw new Failure("parse");
            }
            return item;
        }
        final JSONObject video = post.optJSONObject("video");
        if (video == null) {
            throw new Failure("parse");
        }
        item.width = video.optInt("width");
        item.height = video.optInt("height");
        item.duration = video.optDouble("duration", 0);
        final ArrayList<JSONObject> gears = new ArrayList<>();
        final JSONArray bitrates = video.optJSONArray("bitrateInfo");
        for (int i = 0; bitrates != null && i < bitrates.length(); i++) {
            if (bitrates.optJSONObject(i) != null) {
                gears.add(bitrates.optJSONObject(i));
            }
        }
        Collections.sort(gears, (a, b) -> {
            final int codec = Boolean.compare(isH264(b), isH264(a));
            return codec != 0 ? codec : Integer.compare(b.optInt("Bitrate"), a.optInt("Bitrate"));
        });
        for (JSONObject gear : gears) {
            final JSONObject address = gear.optJSONObject("PlayAddr");
            add(item.video, urls(address == null ? null : address.optJSONArray("UrlList")));
        }
        add(item.video, urls(new JSONArray().put(video.optString("playAddr"))));
        if (item.video.isEmpty()) {
            throw new Failure("unavailable");
        }
        return item;
    }

    private static void add(ArrayList<String> to, ArrayList<String> urls) {
        for (String url : urls) {
            if (!to.contains(url) && !url.contains("/aweme/v1/play")) {
                to.add(url);
            }
        }
    }

    private static boolean isH264(JSONObject gear) {
        return gear.optString("CodecType").toLowerCase(Locale.ROOT).startsWith("h264");
    }

    private static boolean isJpeg(String url) {
        final String lower = url.toLowerCase(Locale.ROOT);
        return lower.contains(".jpeg") || lower.contains(".jpg");
    }

    private static ArrayList<String> urls(JSONArray list) {
        final ArrayList<String> result = new ArrayList<>();
        for (int i = 0; list != null && i < list.length(); i++) {
            try {
                final URL url = new URL(list.optString(i));
                if ("https".equalsIgnoreCase(url.getProtocol()) && TikTokLinks.isAllowed(url.getHost())) {
                    result.add(url.toString());
                }
            } catch (IOException ignored) {
            }
        }
        return result;
    }
}
