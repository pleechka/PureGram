package org.puregram.camera;

import android.os.Build;
import android.os.PowerManager;

import org.telegram.messenger.ApplicationLoader;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class Governor {

    private double average = -1;
    private double interval = 1000 / 30.0;
    private double lastTime;
    private int over;
    private int under;
    private int sinceCheck = 30;
    private int heat;
    private boolean saving;
    private final ArrayDeque<Integer> history = new ArrayDeque<>();
    final Map<Integer, Integer> steps = new HashMap<>();
    double slowdown = 1;

    void reset() {
        average = -1;
        over = under = 0;
        history.clear();
        steps.clear();
        updateSlowdown();
    }

    boolean simplified() {
        return !history.isEmpty();
    }

    double average() {
        return Math.max(0, average);
    }

    void tick(double time) {
        final double delta = (time - lastTime) * 1000;
        if (delta > 5 && delta < 200) {
            interval = interval * 0.9 + delta * 0.1;
        }
        lastTime = time;
        if (++sinceCheck < 30) {
            return;
        }
        sinceCheck = 0;
        final PowerManager power = (PowerManager) ApplicationLoader.applicationContext.getSystemService(android.content.Context.POWER_SERVICE);
        saving = power != null && power.isPowerSaveMode();
        if (power != null && Build.VERSION.SDK_INT >= 29) {
            final int status = power.getCurrentThermalStatus();
            heat = status >= PowerManager.THERMAL_STATUS_CRITICAL ? 2 : status >= PowerManager.THERMAL_STATUS_SEVERE ? 1 : 0;
        }
        updateSlowdown();
    }

    void record(double spent, int frames, List<Effect> effects) {
        average = average < 0 ? spent : average * 0.7 + spent * 0.3;
        double budget = interval * 0.75;
        if (saving) {
            budget *= 0.75;
        }
        if (heat > 0) {
            budget *= heat == 2 ? 0.5 : 0.7;
        }
        if (average > budget) {
            under = 0;
            over += frames;
            if (over >= 30) {
                over = 0;
                simplify(effects);
            }
        } else if (average < budget * 0.5) {
            over = 0;
            under += frames;
            if (under >= 90) {
                under = 0;
                restore();
            }
        } else {
            over = under = 0;
        }
    }

    private void simplify(List<Effect> effects) {
        int best = -1;
        int cost = -1;
        for (int i = 0; i < effects.size(); i++) {
            final Effect effect = effects.get(i);
            final Filter filter = effect.enabled ? effect.filter() : null;
            if (filter == null || applied(i) >= filter.degrade.size() || filter.cost <= cost) {
                continue;
            }
            best = i;
            cost = filter.cost;
        }
        if (best >= 0) {
            steps.put(best, applied(best) + 1);
            history.addLast(best);
        } else if (slowdown < 3) {
            history.addLast(-1);
            updateSlowdown();
        }
    }

    int applied(int index) {
        final Integer count = steps.get(index);
        return count == null ? 0 : count;
    }

    private void restore() {
        final Integer last = history.pollLast();
        if (last == null) {
            return;
        }
        if (last >= 0) {
            steps.put(last, Math.max(0, applied(last) - 1));
        }
        updateSlowdown();
    }

    private void updateSlowdown() {
        double value = interval < 25 || saving ? 1.5 : 1;
        if (heat == 1) {
            value = Math.max(value, 2);
        } else if (heat == 2) {
            value = 3;
        }
        for (int item : history) {
            value += item < 0 ? 0.5 : 0;
        }
        slowdown = Math.min(3, value);
    }
}
