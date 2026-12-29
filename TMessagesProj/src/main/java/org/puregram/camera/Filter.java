package org.puregram.camera;

import org.json.JSONArray;
import org.json.JSONObject;
import org.puregram.core.PureStrings;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Filter {

    public static final int FACE = 1;
    public static final int LANDMARKS = 2;
    public static final int PERSON = 4;
    public static final List<String> CATEGORIES = List.of("film", "tone", "light", "retro", "art", "distort", "blur", "face", "overlay");

    public static final class Param {
        public final String id;
        public final String kind;
        public final Object def;
        public final double min;
        public final double max;
        public final double step;

        private Param(JSONObject json) {
            id = json.optString("id");
            kind = json.optString("kind");
            def = json.has("value") ? Effect.value(json.opt("value")) : null;
            min = json.optDouble("min", 0);
            max = json.optDouble("max", 1);
            step = json.optDouble("step", 0.01);
        }

        public String title() {
            return PureStrings.get("cameraMasks.param." + id);
        }
    }

    static final class Step {
        final String param;
        final double scale;
        final Object set;
        final boolean disable;

        private Step(JSONObject json) {
            param = json.optString("param");
            scale = json.optDouble("scale", 1);
            set = json.has("set") ? Effect.value(json.opt("set")) : null;
            disable = json.optBoolean("disable");
        }
    }

    public final String id;
    public final String category;
    public final int cost;
    public final boolean heavy;
    public final boolean fuses;
    public final boolean animated;
    public final int needs;
    public final List<Param> params = new ArrayList<>();
    final List<Step> degrade = new ArrayList<>();

    private static volatile Map<String, Filter> all;

    private Filter(JSONObject json) {
        id = json.optString("id");
        category = json.optString("category");
        cost = json.optInt("cost");
        heavy = json.optBoolean("heavy");
        fuses = json.optBoolean("fuses");
        animated = json.optBoolean("animated");
        final String need = json.optString("needs");
        needs = need.equals("face") ? FACE : need.equals("landmarks") ? FACE | LANDMARKS : need.equals("segmentation") ? PERSON : 0;
        final JSONArray values = json.optJSONArray("params");
        for (int i = 0; values != null && i < values.length(); i++) {
            params.add(new Param(values.optJSONObject(i)));
        }
        final JSONArray steps = json.optJSONArray("degrade");
        for (int i = 0; steps != null && i < steps.length(); i++) {
            degrade.add(new Step(steps.optJSONObject(i)));
        }
    }

    static String asset(String name) {
        try (InputStream input = ApplicationLoader.applicationContext.getAssets().open("puregram/" + name)) {
            final ByteArrayOutputStream output = new ByteArrayOutputStream(1 << 15);
            org.puregram.core.Files.copy(input, output);
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            FileLog.e(e);
            return "";
        }
    }

    private static Map<String, Filter> all() {
        Map<String, Filter> result = all;
        if (result == null) {
            synchronized (Filter.class) {
                result = all;
                if (result == null) {
                    result = new LinkedHashMap<>();
                    try {
                        final JSONArray array = new JSONArray(asset("filters.json"));
                        for (int i = 0; i < array.length(); i++) {
                            final Filter filter = new Filter(array.getJSONObject(i));
                            result.put(filter.id, filter);
                        }
                    } catch (Exception e) {
                        FileLog.e(e);
                    }
                    all = result = Collections.unmodifiableMap(result);
                }
            }
        }
        return result;
    }

    public static Filter find(String id) {
        return id == null ? null : all().get(id);
    }

    public static List<Filter> in(String category) {
        final List<Filter> result = new ArrayList<>();
        for (Filter filter : all().values()) {
            if (filter.category.equals(category)) {
                result.add(filter);
            }
        }
        return result;
    }

    public Param param(String id) {
        for (Param param : params) {
            if (param.id.equals(id)) {
                return param;
            }
        }
        return null;
    }

    public Effect effect() {
        final Effect result = Effect.filter(id);
        for (Param param : params) {
            if (param.def != null) {
                result.params.put(param.id, param.def);
            }
        }
        return result;
    }

    public String title() {
        return PureStrings.get("cameraMasks.filter." + id);
    }
}
