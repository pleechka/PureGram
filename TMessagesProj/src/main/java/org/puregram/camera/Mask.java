package org.puregram.camera;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.puregram.core.PureStrings;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class Mask {

    public static final List<String> BUILT_IN = List.of("autoBlur", "pixelate", "heavyFaceBlur", "backgroundBlur", "colorNoir", "sepiaVintage", "chrome", "fade", "warmTone", "coldTone", "emojiFire", "emojiSkull", "emojiGhost", "emojiAlien", "emojiClown", "emojiRobot", "emojiCool");

    public String id;
    public final Map<String, String> name = new LinkedHashMap<>();
    public int version = 1;
    public final List<Effect> effects = new ArrayList<>();
    public File directory;

    public Mask(String id, Effect... effects) {
        this.id = id;
        this.effects.addAll(Arrays.asList(effects));
    }

    public static Mask builtIn(String id) {
        final Effect effect = new Effect();
        switch (id) {
            case "autoBlur":
                return new Mask(id, Effect.filter("blur.gaussianFace").with("radius", 28.0));
            case "heavyFaceBlur":
                return new Mask(id, Effect.filter("blur.gaussianFace").with("radius", 45.0));
            case "pixelate":
                return new Mask(id, Effect.filter("blur.pixelFace").with("scale", 24.0));
            case "backgroundBlur":
                return new Mask(id, Effect.filter("blur.background").with("radius", 18.0));
            case "colorNoir":
                effect.preset = "noir";
                break;
            case "sepiaVintage":
                effect.preset = "sepia";
                break;
            case "chrome":
            case "fade":
                effect.preset = id;
                break;
            case "warmTone":
                effect.preset = "warm";
                break;
            case "coldTone":
                effect.preset = "cold";
                break;
            default:
                if (!BUILT_IN.contains(id)) {
                    return null;
                }
                effect.type = "emojiHead";
                effect.emoji = glyph(id);
                return new Mask(id, effect);
        }
        effect.type = "colorFilter";
        return new Mask(id, effect);
    }

    public static String glyph(String id) {
        switch (id) {
            case "autoBlur":
            case "heavyFaceBlur":
                return "🌫";
            case "pixelate":
                return "🟪";
            case "backgroundBlur":
                return "🧍";
            case "colorNoir":
                return "⚫️";
            case "sepiaVintage":
                return "🟤";
            case "chrome":
                return "💿";
            case "fade":
                return "🌁";
            case "warmTone":
                return "🌅";
            case "coldTone":
                return "🧊";
            case "emojiFire":
                return "🔥";
            case "emojiSkull":
                return "💀";
            case "emojiGhost":
                return "👻";
            case "emojiAlien":
                return "👽";
            case "emojiClown":
                return "🤡";
            case "emojiRobot":
                return "🤖";
            case "emojiCool":
                return "😎";
            default:
                return "🎭";
        }
    }

    public String title() {
        final String own = name.get(PureStrings.currentLanguage());
        if (own != null && !own.isEmpty()) {
            return own;
        }
        final String english = name.get("en");
        if (english != null && !english.isEmpty()) {
            return english;
        }
        for (String value : name.values()) {
            if (!value.isEmpty()) {
                return value;
            }
        }
        return id;
    }

    public void rename(String value) {
        name.put(PureStrings.currentLanguage(), value);
        name.put("en", value);
    }

    public int needs() {
        int result = 0;
        for (Effect effect : effects) {
            result |= effect.needs();
        }
        return result;
    }

    public Set<String> assets() {
        final Set<String> result = new LinkedHashSet<>();
        for (Effect effect : effects) {
            result.addAll(effect.assets());
        }
        return result;
    }

    public Mask copy() {
        final Mask result = new Mask(id);
        result.name.putAll(name);
        result.version = version;
        result.directory = directory;
        for (Effect effect : effects) {
            result.effects.add(effect.copy());
        }
        return result;
    }

    public static Mask parse(JSONObject json) {
        final Mask result = new Mask(json.optString("id"));
        if (result.id.isEmpty()) {
            return null;
        }
        final JSONObject names = json.optJSONObject("name");
        if (names != null) {
            for (Iterator<String> keys = names.keys(); keys.hasNext(); ) {
                final String key = keys.next();
                result.name.put(key, names.optString(key));
            }
        }
        result.version = json.optInt("version", 1);
        final JSONArray items = json.optJSONArray("effects");
        for (int i = 0; items != null && i < items.length(); i++) {
            final Effect effect = Effect.parse(items.optJSONObject(i));
            if (effect != null) {
                result.effects.add(effect);
            }
        }
        return result;
    }

    public JSONObject toJson() throws JSONException {
        final JSONArray items = new JSONArray();
        for (Effect effect : effects) {
            items.put(effect.toJson());
        }
        return new JSONObject().put("id", id).put("name", new JSONObject(name)).put("version", version).put("effects", items);
    }
}
