package org.puregram.camera;

import org.puregram.core.PureStrings;

import java.util.ArrayList;
import java.util.List;

public final class Budget {

    public static final int LIMIT = 60;
    public static final int WARNING = 42;
    public static final int LAYERS = 12;

    public final List<String> violations = new ArrayList<>();
    public final int units;

    public Budget(List<Effect> effects) {
        int total = 0;
        int active = 0;
        int heavy = 0;
        int people = 0;
        int warps = 0;
        int animated = 0;
        int needs = 0;
        boolean fused = false;
        for (Effect effect : effects) {
            if (!effect.enabled) {
                continue;
            }
            active++;
            needs |= effect.needs();
            final Filter filter = effect.filter();
            final int cost = cost(effect);
            if (filter == null) {
                total += cost;
                fused = false;
                if (effect.type.equals("backgroundReplace")) {
                    people++;
                    heavy++;
                }
                continue;
            }
            total += filter.fuses && fused ? Math.max(1, (int) (cost * 0.2)) : cost;
            fused = filter.fuses;
            heavy += filter.heavy ? 1 : 0;
            people += filter.needs == Filter.PERSON ? 1 : 0;
            warps += filter.category.equals("face") && !filter.id.equals("face.sticker") ? 1 : 0;
            animated += filter.animated ? 1 : 0;
        }
        total += ((needs & Filter.FACE) != 0 ? 12 : 0) + ((needs & Filter.LANDMARKS) != 0 ? 16 : 0) + ((needs & Filter.PERSON) != 0 ? 14 : 0);
        units = total;
        if (active > LAYERS) {
            violations.add("tooManyEffects");
        }
        if (heavy > 2) {
            violations.add("tooManyHeavy");
        }
        if (people > 1) {
            violations.add("tooManySegmentation");
        }
        if (warps > 4) {
            violations.add("tooManyFaceWarps");
        }
        if (animated > 1) {
            violations.add("tooManyAnimated");
        }
        if (total > LIMIT) {
            violations.add("overBudget");
        }
    }

    public int fps() {
        return Math.max(5, (int) (Math.min(30, 1000 / (16 + 0.25 * units)) / 5) * 5);
    }

    public boolean isWarning() {
        return units >= WARNING && units <= LIMIT;
    }

    public static int cost(Effect effect) {
        switch (effect.type) {
            case "filter":
                final Filter filter = effect.filter();
                return filter == null ? 0 : filter.cost;
            case "blur":
                return "fullFrame".equals(effect.anchor) ? 12 : 5;
            case "pixelate":
                return "fullFrame".equals(effect.anchor) ? 5 : 4;
            case "sticker2d":
                return 3;
            case "glitchRGB":
                return 5;
            case "faceDistort":
                return 6;
            case "backgroundReplace":
                return 16;
            default:
                return 2;
        }
    }

    public static boolean canAppend(Effect effect, List<Effect> effects) {
        final List<Effect> extended = new ArrayList<>(effects);
        extended.add(effect);
        return new Budget(effects).violations.containsAll(new Budget(extended).violations);
    }

    public static String describe(String violation) {
        final String key = "cameraMasks.studio.violation." + violation;
        return violation.equals("tooManyEffects") ? PureStrings.plural(key, LAYERS) : PureStrings.get(key);
    }
}
