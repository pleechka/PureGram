package org.puregram.smoothness;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.core.Files;
import org.telegram.messenger.FileLog;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class Recording {

    static final double VISIBLE = 25;
    private static final int HITCHES = 400;
    private static final int STACKS = 2000;
    private static final int DEPTH = 48;
    private static final int KEPT = 20;

    static final class Stats {
        final String screen;
        final String motion;
        double time;
        int frames;
        int lost;
        double late;
        int hitches;
        int visible;
        double worst;
        int touches;
        double touchDelay;
        double worstTouch;
        final HashMap<String, Double> rates = new HashMap<>();

        Stats(String screen, String motion) {
            this.screen = screen;
            this.motion = motion;
        }

        void add(double duration, double interval, int count) {
            time += duration;
            frames += count;
            final String rate = String.valueOf(Math.round(1000 / interval / 5) * 5);
            final Double known = rates.get(rate);
            rates.put(rate, (known == null ? 0 : known) + duration);
            if (count > 1) {
                lost += count - 1;
                late += duration - interval;
                jerk(duration - interval);
            }
        }

        void jerk(double length) {
            hitches++;
            worst = Math.max(worst, length);
            if (length >= VISIBLE) {
                visible++;
            }
        }

        void touch(double delay) {
            touches++;
            touchDelay += delay;
            worstTouch = Math.max(worstTouch, delay);
        }

        Stats merge(Stats other) {
            time += other.time;
            frames += other.frames;
            lost += other.lost;
            late += other.late;
            hitches += other.hitches;
            visible += other.visible;
            worst = Math.max(worst, other.worst);
            touches += other.touches;
            touchDelay += other.touchDelay;
            worstTouch = Math.max(worstTouch, other.worstTouch);
            for (Map.Entry<String, Double> rate : other.rates.entrySet()) {
                final Double known = rates.get(rate.getKey());
                rates.put(rate.getKey(), (known == null ? 0 : known) + rate.getValue());
            }
            return this;
        }

        double ratio() {
            return time > 0 ? late * 1000 / time : 0;
        }

        JSONObject json() throws JSONException {
            final JSONObject object = new JSONObject();
            object.put("screen", screen).put("motion", motion).put("time", round(time)).put("frames", frames).put("lost", lost).put("late", round(late));
            object.put("hitches", hitches).put("visible", visible).put("worst", round(worst));
            object.put("touches", touches).put("touchDelay", round(touchDelay)).put("worstTouch", round(worstTouch));
            final JSONObject times = new JSONObject();
            for (Map.Entry<String, Double> rate : rates.entrySet()) {
                times.put(rate.getKey(), round(rate.getValue()));
            }
            return object.put("rates", times);
        }

        static Stats read(JSONObject object) {
            final Stats result = new Stats(object.optString("screen"), object.optString("motion"));
            result.time = object.optDouble("time", 0);
            result.frames = object.optInt("frames");
            result.lost = object.optInt("lost");
            result.late = object.optDouble("late", 0);
            result.hitches = object.optInt("hitches");
            result.visible = object.optInt("visible");
            result.worst = object.optDouble("worst", 0);
            result.touches = object.optInt("touches");
            result.touchDelay = object.optDouble("touchDelay", 0);
            result.worstTouch = object.optDouble("worstTouch", 0);
            final JSONObject times = object.optJSONObject("rates");
            if (times != null) {
                for (java.util.Iterator<String> keys = times.keys(); keys.hasNext(); ) {
                    final String key = keys.next();
                    result.rates.put(key, times.optDouble(key, 0));
                }
            }
            return result;
        }
    }

    static final class Hitch {
        double at;
        String screen;
        String from;
        String motion;
        double length;
        double interval;
        int lost;
        double cpu;
        int samples;
        int waiting;
        final LinkedHashMap<Integer, Integer> stacks = new LinkedHashMap<>();

        JSONObject json() throws JSONException {
            final JSONObject object = new JSONObject();
            object.put("at", round(at)).put("screen", screen).put("motion", motion).put("length", round(length)).put("interval", round(interval));
            object.put("lost", lost).put("cpu", round(cpu)).put("samples", samples).put("waiting", waiting);
            if (from != null) {
                object.put("from", from);
            }
            final JSONArray array = new JSONArray();
            for (Map.Entry<Integer, Integer> stack : stacks.entrySet()) {
                array.put(new JSONArray(Arrays.asList(stack.getKey(), stack.getValue())));
            }
            return object.put("stacks", array);
        }

        static Hitch read(JSONObject object) {
            final Hitch result = new Hitch();
            result.screen = object.optString("screen");
            result.motion = object.optString("motion");
            result.length = object.optDouble("length", 0);
            result.samples = object.optInt("samples");
            result.waiting = object.optInt("waiting");
            return result;
        }
    }

    static final class Sample {
        final long time;
        final StackTraceElement[] trace;
        final boolean waiting;

        Sample(long time, StackTraceElement[] trace, boolean waiting) {
            this.time = time;
            this.trace = trace;
            this.waiting = waiting;
        }
    }

    final long started = System.currentTimeMillis();
    final JSONObject about = new JSONObject();
    double launch;
    double foreground;
    List<Stats> stats = new ArrayList<>();
    private final ArrayList<Hitch> hitches = new ArrayList<>();
    private int dropped;
    private int droppedStacks;
    private final LinkedHashMap<String, Integer> frames = new LinkedHashMap<>();
    private final LinkedHashMap<List<Integer>, Integer> stacks = new LinkedHashMap<>();
    private final HashMap<Integer, Integer> profile = new HashMap<>();

    void add(Hitch hitch, List<Sample> samples) {
        for (Sample sample : samples) {
            hitch.samples++;
            if (sample.waiting) {
                hitch.waiting++;
            }
            final ArrayList<Integer> stack = new ArrayList<>();
            for (int i = 0; i < Math.min(DEPTH, sample.trace.length); i++) {
                final String name = sample.trace[i].getClassName() + "." + sample.trace[i].getMethodName() + ":" + sample.trace[i].getLineNumber();
                Integer index = frames.get(name);
                if (index == null) {
                    index = frames.size();
                    frames.put(name, index);
                }
                stack.add(index);
            }
            Integer index = stacks.get(stack);
            if (index == null) {
                if (stacks.size() >= STACKS) {
                    droppedStacks++;
                    continue;
                }
                index = stacks.size();
                stacks.put(stack, index);
            }
            count(hitch.stacks, index);
            count(profile, index);
        }
        hitches.add(hitch);
        if (hitches.size() > HITCHES) {
            int shortest = 0;
            for (int i = 1; i < hitches.size(); i++) {
                if (hitches.get(i).length < hitches.get(shortest).length) {
                    shortest = i;
                }
            }
            hitches.remove(shortest);
            dropped++;
        }
    }

    private static void count(Map<Integer, Integer> counts, int key) {
        final Integer known = counts.get(key);
        counts.put(key, known == null ? 1 : known + 1);
    }

    void save() {
        try {
            final JSONObject object = new JSONObject(about.toString());
            object.put("version", 1).put("platform", "android").put("started", started).put("launch", round(launch)).put("foreground", round(foreground));
            object.put("dropped", dropped).put("droppedStacks", droppedStacks);
            final JSONArray statsArray = new JSONArray();
            for (Stats value : stats) {
                statsArray.put(value.json());
            }
            object.put("stats", statsArray);
            final JSONArray hitchArray = new JSONArray();
            for (Hitch hitch : hitches) {
                hitchArray.put(hitch.json());
            }
            object.put("hitches", hitchArray);
            object.put("frames", new JSONArray(frames.keySet()));
            final JSONArray stackArray = new JSONArray();
            for (List<Integer> stack : stacks.keySet()) {
                stackArray.put(new JSONArray(stack));
            }
            object.put("stacks", stackArray);
            final JSONArray profileArray = new JSONArray();
            for (Map.Entry<Integer, Integer> entry : profile.entrySet()) {
                profileArray.put(new JSONArray(Arrays.asList(entry.getKey(), entry.getValue())));
            }
            object.put("profile", profileArray);
            Files.write(new File(directory(), started + ".json"), object.toString());
        } catch (JSONException e) {
            FileLog.e(e);
        }
    }

    static double round(double value) {
        return Double.isNaN(value) || Double.isInfinite(value) ? 0 : Math.round(value * 100) / 100.0;
    }

    static File directory() {
        return Files.directory("smoothness");
    }

    private static ArrayList<File> files() {
        final ArrayList<File> result = new ArrayList<>();
        final File[] files = directory().listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.getName().endsWith(".json")) {
                    result.add(file);
                }
            }
        }
        Collections.sort(result, (a, b) -> a.getName().compareTo(b.getName()));
        return result;
    }

    static void removeOldest() {
        final ArrayList<File> files = files();
        for (int i = 0; i < files.size() - KEPT; i++) {
            files.get(i).delete();
        }
    }

    static void removeAll() {
        for (File file : files()) {
            file.delete();
        }
    }

    static byte[] report() {
        final StringBuilder text = new StringBuilder("{\"recordings\":[");
        boolean first = true;
        for (File file : files()) {
            final byte[] data = Files.read(file);
            if (data == null) {
                continue;
            }
            text.append(first ? "\n" : ",\n").append(new String(data, StandardCharsets.UTF_8));
            first = false;
        }
        return first ? null : text.append("\n]}").toString().getBytes(StandardCharsets.UTF_8);
    }

    static final class Summary {
        int recordings;
        int rate;
        final Stats total = new Stats("", "");
        final ArrayList<Stats> screens = new ArrayList<>();
        final ArrayList<Hitch> longest = new ArrayList<>();
        final ArrayList<Map.Entry<String, Double>> packages = new ArrayList<>();
        double launch;
        double waiting;
    }

    static Summary summary() {
        final Summary result = new Summary();
        final HashMap<String, Stats> screens = new HashMap<>();
        final HashMap<String, Integer> packages = new HashMap<>();
        int launches = 0;
        int samples = 0;
        int waiting = 0;
        for (File file : files()) {
            final byte[] data = Files.read(file);
            if (data == null) {
                continue;
            }
            try {
                final JSONObject object = new JSONObject(new String(data, StandardCharsets.UTF_8));
                result.recordings++;
                result.rate = object.optInt("rate");
                if (object.optDouble("launch", 0) > 0) {
                    launches++;
                    result.launch += object.optDouble("launch");
                }
                final JSONArray stats = object.getJSONArray("stats");
                for (int i = 0; i < stats.length(); i++) {
                    final Stats value = Stats.read(stats.getJSONObject(i));
                    if ("idle".equals(value.motion)) {
                        continue;
                    }
                    result.total.merge(value);
                    Stats screen = screens.get(value.screen);
                    if (screen == null) {
                        screen = new Stats(value.screen, "");
                        screens.put(value.screen, screen);
                    }
                    screen.merge(value);
                }
                final JSONArray hitches = object.getJSONArray("hitches");
                for (int i = 0; i < hitches.length(); i++) {
                    final Hitch hitch = Hitch.read(hitches.getJSONObject(i));
                    samples += hitch.samples;
                    waiting += hitch.waiting;
                    result.longest.add(hitch);
                }
                count(packages, object);
            } catch (JSONException e) {
                FileLog.e(e);
            }
        }
        for (Stats screen : screens.values()) {
            if (screen.time >= 1000) {
                result.screens.add(screen);
            }
        }
        Collections.sort(result.screens, (a, b) -> Double.compare(b.ratio(), a.ratio()));
        Collections.sort(result.longest, (a, b) -> Double.compare(b.length, a.length));
        while (result.longest.size() > 10) {
            result.longest.remove(result.longest.size() - 1);
        }
        result.launch = launches == 0 ? 0 : result.launch / launches;
        result.waiting = samples == 0 ? 0 : waiting / (double) samples;
        int all = 0;
        for (int value : packages.values()) {
            all += value;
        }
        for (Map.Entry<String, Integer> entry : packages.entrySet()) {
            result.packages.add(new java.util.AbstractMap.SimpleEntry<>(entry.getKey(), entry.getValue() / (double) all));
        }
        Collections.sort(result.packages, (a, b) -> Double.compare(b.getValue(), a.getValue()));
        return result;
    }

    private static void count(HashMap<String, Integer> packages, JSONObject object) throws JSONException {
        final JSONArray frames = object.getJSONArray("frames");
        final JSONArray stacks = object.getJSONArray("stacks");
        final JSONArray profile = object.getJSONArray("profile");
        for (int i = 0; i < profile.length(); i++) {
            final JSONArray entry = profile.getJSONArray(i);
            final JSONArray stack = stacks.getJSONArray(entry.getInt(0));
            String found = null;
            for (int a = 0; a < stack.length() && found == null; a++) {
                final String frame = frames.getString(stack.getInt(a));
                if (frame.startsWith("android.os.MessageQueue.nativePollOnce")) {
                    break;
                }
                found = owner(frame);
            }
            if (found != null) {
                final Integer known = packages.get(found);
                packages.put(found, (known == null ? 0 : known) + entry.getInt(1));
            }
        }
    }

    private static String owner(String frame) {
        for (String carrier : new String[]{"java.", "javax.", "jdk.", "sun.", "libcore.", "dalvik.", "kotlin.", "android.os.", "android.util."}) {
            if (frame.startsWith(carrier)) {
                return null;
            }
        }
        for (String core : new String[]{"org.telegram.messenger.", "org.telegram.tgnet.", "org.telegram.SQLite."}) {
            if (frame.startsWith(core)) {
                return "core";
            }
        }
        if (frame.indexOf('.') == frame.lastIndexOf('.')) {
            return null;
        }
        if (frame.startsWith("org.telegram.") || frame.startsWith("org.puregram.")) {
            return "interface";
        }
        final int first = frame.indexOf('.');
        final int second = frame.indexOf('.', first + 1);
        return frame.substring(0, second);
    }
}
