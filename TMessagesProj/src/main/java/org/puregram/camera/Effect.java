package org.puregram.camera;

import android.graphics.Color;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Effect {

    public static final List<String> ANCHORS = List.of("face", "eyes", "leftEye", "rightEye", "nose", "mouth", "forehead", "chin", "fullFrame");
    public static final List<String> BLENDS = List.of("normal", "multiply", "screen", "overlay", "softLight", "hardLight", "darken", "lighten", "difference", "exclusion", "hue", "saturation", "color", "luminosity", "add");
    private static final List<String> TYPES = List.of("blur", "pixelate", "sticker2d", "colorFilter", "backgroundReplace", "glitchRGB", "faceDistort", "emojiHead", "filter");

    public String type = "filter";
    public String filterId;
    public String asset;
    public String anchor;
    public String preset;
    public String backgroundMode;
    public String backgroundAsset;
    public String backgroundColor;
    public String emoji;
    public String distortKind;
    public Double scale;
    public Double intensity;
    public Double opacity;
    public double[] offset;
    public boolean enabled = true;
    public final Map<String, Object> params = new LinkedHashMap<>();

    public static Effect filter(String id) {
        final Effect effect = new Effect();
        effect.filterId = id;
        return effect;
    }

    public Effect with(String param, Object value) {
        params.put(param, value);
        return this;
    }

    public Filter filter() {
        return "filter".equals(type) ? Filter.find(filterId) : null;
    }

    public String anchor(String def) {
        if (anchor != null) {
            return anchor;
        }
        final Object value = params.get("anchor");
        return value instanceof String && ANCHORS.contains(value) ? (String) value : def;
    }

    public List<String> assets() {
        final List<String> result = new ArrayList<>(2);
        if (asset != null && !asset.isEmpty()) {
            result.add(asset);
        }
        if (backgroundAsset != null && !backgroundAsset.isEmpty()) {
            result.add(backgroundAsset);
        }
        return result;
    }

    public int needs() {
        if (!enabled) {
            return 0;
        }
        switch (type) {
            case "sticker2d":
            case "emojiHead":
            case "faceDistort":
                return Filter.FACE;
            case "blur":
            case "pixelate":
                return "fullFrame".equals(anchor) ? 0 : Filter.FACE;
            case "backgroundReplace":
                return Filter.PERSON;
            case "filter":
                final Filter filter = filter();
                if (filter == null) {
                    return 0;
                }
                if (filter.id.equals("overlay.userImage") || filter.id.equals("overlay.emoji")) {
                    return "fullFrame".equals(anchor(filter.id.equals("overlay.userImage") ? "fullFrame" : "face")) ? 0 : Filter.FACE;
                }
                return filter.needs;
            default:
                return 0;
        }
    }

    public boolean hidesFace() {
        return enabled && ("filter".equals(type) ? filterId != null && (filterId.equals("blur.gaussianFace") || filterId.equals("blur.pixelFace") || filterId.equals("overlay.emoji") || filterId.equals("face.swapImage")) : needs() == Filter.FACE && !"faceDistort".equals(type));
    }

    public Effect copy() {
        try {
            return parse(toJson());
        } catch (JSONException e) {
            return this;
        }
    }

    public static int color(String text, int def) {
        if (text == null) {
            return def;
        }
        final String value = text.trim().replaceFirst("^#", "");
        try {
            if (value.length() == 6) {
                return 0xff000000 | Integer.parseInt(value, 16);
            } else if (value.length() == 8) {
                final long number = Long.parseLong(value, 16);
                return Color.argb((int) (number & 0xff), (int) (number >> 24 & 0xff), (int) (number >> 16 & 0xff), (int) (number >> 8 & 0xff));
            }
        } catch (NumberFormatException ignore) {
        }
        return def;
    }

    static Object value(Object json) {
        if (json instanceof JSONArray) {
            final JSONArray array = (JSONArray) json;
            final double[] result = new double[array.length()];
            for (int i = 0; i < result.length; i++) {
                result[i] = array.optDouble(i, 0);
            }
            return result;
        }
        return json instanceof Number ? (Object) ((Number) json).doubleValue() : json;
    }

    private static String text(JSONObject json, String key) {
        return json.opt(key) instanceof String ? json.optString(key) : null;
    }

    private static Double number(JSONObject json, String key) {
        return json.opt(key) instanceof Number ? json.optDouble(key) : null;
    }

    public static Effect parse(JSONObject json) {
        final Effect result = new Effect();
        result.type = json == null ? "" : json.optString("type");
        if (!TYPES.contains(result.type)) {
            return null;
        }
        result.filterId = text(json, "filterId");
        if ("filter".equals(result.type) && result.filter() == null) {
            return null;
        }
        result.asset = text(json, "asset");
        result.anchor = ANCHORS.contains(json.optString("anchor")) ? json.optString("anchor") : null;
        result.preset = text(json, "preset");
        result.backgroundMode = text(json, "backgroundMode");
        result.backgroundAsset = text(json, "backgroundAsset");
        result.backgroundColor = text(json, "backgroundColor");
        result.emoji = text(json, "emoji");
        result.distortKind = text(json, "distortKind");
        result.scale = number(json, "scale");
        result.intensity = number(json, "intensity");
        result.opacity = number(json, "opacity");
        result.enabled = json.optBoolean("enabled", true);
        if (json.opt("offset") instanceof JSONArray) {
            result.offset = (double[]) value(json.opt("offset"));
        }
        final JSONObject params = json.optJSONObject("params");
        for (Iterator<String> keys = params == null ? Collections.emptyIterator() : params.keys(); keys.hasNext(); ) {
            final String key = keys.next();
            final JSONObject item = params.optJSONObject(key);
            final Object value = item == null ? null : value(item.opt("v"));
            if (value instanceof Double || value instanceof Boolean || value instanceof String || value instanceof double[]) {
                result.params.put(key, value);
            }
        }
        return result;
    }

    public JSONObject toJson() throws JSONException {
        final JSONObject result = new JSONObject().put("type", type);
        result.putOpt("filterId", filterId).putOpt("asset", asset).putOpt("anchor", anchor).putOpt("preset", preset);
        result.putOpt("backgroundMode", backgroundMode).putOpt("backgroundAsset", backgroundAsset).putOpt("backgroundColor", backgroundColor);
        result.putOpt("emoji", emoji).putOpt("distortKind", distortKind).putOpt("scale", scale).putOpt("intensity", intensity).putOpt("opacity", opacity);
        if (offset != null) {
            result.put("offset", array(offset));
        }
        if (!enabled) {
            result.put("enabled", false);
        }
        if (!params.isEmpty()) {
            final JSONObject values = new JSONObject();
            final Filter filter = filter();
            for (Map.Entry<String, Object> entry : params.entrySet()) {
                final Object value = entry.getValue();
                final Filter.Param param = filter == null ? null : filter.param(entry.getKey());
                final JSONObject item = new JSONObject();
                if (value instanceof double[]) {
                    item.put("k", ((double[]) value).length == 2 ? "point" : "numbers").put("v", array((double[]) value));
                } else if (value instanceof String) {
                    item.put("k", param != null && "color".equals(param.kind) ? "color" : "text").put("v", value);
                } else {
                    item.put("k", value instanceof Boolean ? "bool" : "number").put("v", value);
                }
                values.put(entry.getKey(), item);
            }
            result.put("params", values);
        }
        return result;
    }

    private static JSONArray array(double[] values) throws JSONException {
        final JSONArray result = new JSONArray();
        for (double value : values) {
            result.put(value);
        }
        return result;
    }
}
