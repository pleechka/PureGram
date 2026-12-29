package org.puregram.tiktok;

import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TikTokLinks {

    static final class Link {
        final String id;
        final String shortUrl;

        private Link(String id, String shortUrl) {
            this.id = id;
            this.shortUrl = shortUrl;
        }

        @Override
        public boolean equals(Object object) {
            return object instanceof Link && TextUtils.equals(id, ((Link) object).id) && TextUtils.equals(shortUrl, ((Link) object).shortUrl);
        }

        @Override
        public int hashCode() {
            return String.valueOf(id == null ? shortUrl : id).hashCode();
        }
    }

    private static final Pattern FINDER = Pattern.compile("(?<![A-Za-z0-9_./@-])(?:https?://)?(?:[a-z0-9-]+\\.)?tiktok\\.com/[^\\s<>\"'«»]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern ITEM = Pattern.compile("/(?:video|photo|v)/([0-9]{6,25})(?:\\.html)?(?:[/?#]|$)", Pattern.CASE_INSENSITIVE);

    private TikTokLinks() {
    }

    static boolean isAllowed(String host) {
        if (TextUtils.isEmpty(host)) {
            return false;
        }
        final String[] labels = host.toLowerCase(Locale.ROOT).split("\\.");
        if (labels.length < 2 || !"com".equals(labels[labels.length - 1])) {
            return false;
        }
        final String domain = labels[labels.length - 2];
        return domain.equals("tiktok") || domain.equals("tiktokv") || domain.equals("tiktokcdn") || domain.startsWith("tiktokcdn-");
    }

    static String itemId(String url) {
        final String path = Uri.parse(url).getPath();
        final Matcher matcher = ITEM.matcher(path == null ? "" : path);
        return matcher.find() ? matcher.group(1) : null;
    }

    static Link parse(String text) {
        String value = text == null ? "" : text.trim();
        final String lower = value.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://")) {
            value = "https://" + value.substring(7);
        } else if (!lower.startsWith("https://")) {
            value = "https://" + value;
        }
        final Uri uri = Uri.parse(value);
        final String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        final String path = uri.getPath() == null ? "" : uri.getPath();
        if (!host.equals("tiktok.com") && !host.endsWith(".tiktok.com")) {
            return null;
        }
        final String id = itemId(value);
        if (id != null) {
            return new Link(id, null);
        }
        if ((host.equals("vm.tiktok.com") || host.equals("vt.tiktok.com")) && path.length() > 1 || path.toLowerCase(Locale.ROOT).startsWith("/t/") && path.length() > 3) {
            return new Link(null, value);
        }
        return null;
    }

    static ArrayList<Link> find(CharSequence text) {
        final ArrayList<Link> result = new ArrayList<>();
        if (text == null || !text.toString().toLowerCase(Locale.ROOT).contains("tiktok")) {
            return result;
        }
        final Matcher matcher = FINDER.matcher(text);
        while (matcher.find()) {
            String candidate = matcher.group();
            while (!candidate.isEmpty() && ".,;:!?)]}".indexOf(candidate.charAt(candidate.length() - 1)) >= 0) {
                candidate = candidate.substring(0, candidate.length() - 1);
            }
            final Link link = parse(candidate);
            if (link != null && !result.contains(link)) {
                result.add(link);
            }
        }
        return result;
    }

    static CharSequence without(CharSequence text) {
        final SpannableStringBuilder result = new SpannableStringBuilder(text);
        final Matcher matcher = FINDER.matcher(text.toString());
        final ArrayList<int[]> ranges = new ArrayList<>();
        while (matcher.find()) {
            ranges.add(new int[]{matcher.start(), matcher.end()});
        }
        for (int i = ranges.size() - 1; i >= 0; i--) {
            int start = ranges.get(i)[0];
            final int end = ranges.get(i)[1];
            while (start > 0 && result.charAt(start - 1) == ' ') {
                start--;
            }
            result.delete(start, end);
        }
        while (result.length() > 0 && Character.isWhitespace(result.charAt(0))) {
            result.delete(0, 1);
        }
        while (result.length() > 0 && Character.isWhitespace(result.charAt(result.length() - 1))) {
            result.delete(result.length() - 1, result.length());
        }
        return result;
    }
}
