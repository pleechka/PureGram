package org.puregram.camera;

import java.util.HashMap;
import java.util.Map;

final class Looks {

    static final class Look {
        float exposure;
        float contrast = 1;
        float saturation = 1;
        float split;
        float[] lift = {0, 0, 0};
        float[] gamma = {1, 1, 1};
        float[] gain = {1, 1, 1};
        float[] shadow = {0, 0, 0};
        float[] high = {1, 1, 1};
        float[] mix = {1, 0, 0, 0, 1, 0, 0, 0, 1};

        Look tone(double exposure, double contrast, double saturation) {
            this.exposure = (float) exposure;
            this.contrast = (float) contrast;
            this.saturation = (float) saturation;
            return this;
        }

        Look lift(double r, double g, double b) {
            lift = new float[]{(float) r, (float) g, (float) b};
            return this;
        }

        Look gain(double r, double g, double b) {
            gain = new float[]{(float) r, (float) g, (float) b};
            return this;
        }

        Look shadow(double r, double g, double b) {
            shadow = new float[]{(float) r, (float) g, (float) b};
            return this;
        }

        Look high(double r, double g, double b) {
            high = new float[]{(float) r, (float) g, (float) b};
            return this;
        }

        Look split(double value) {
            split = (float) value;
            return this;
        }

        Look mix(double... values) {
            for (int i = 0; i < 9; i++) {
                mix[i] = (float) values[i];
            }
            return this;
        }
    }

    private static final Map<String, Look> all = new HashMap<>();

    private Looks() {
    }

    private static Look add(String name) {
        final Look look = new Look();
        all.put("film." + name, look);
        return look;
    }

    static {
        add("portra").tone(0.10, 0.92, 0.95).lift(0.02, 0.01, 0).gain(1.03, 1, 0.97).shadow(0.04, 0.08, 0.13).split(0.12);
        add("kodachrome").tone(0, 1.25, 1.15).lift(0, -0.01, -0.02).gain(1.06, 0.99, 0.95).shadow(0.06, 0.03, 0.02).split(0.15);
        add("ektar").tone(0.05, 1.15, 1.25).gain(1.02, 1.01, 1.02);
        add("provia").tone(0, 1.10, 1.05).gain(1, 1, 1.02);
        add("velvia").tone(0, 1.30, 1.45).lift(0, 0, -0.01).gain(1.04, 1.02, 0.98);
        add("cinema").tone(-0.05, 1.18, 1.05).lift(0.01, 0, 0.03).gain(1.05, 0.99, 0.94).shadow(0.05, 0.23, 0.27).high(1, 0.69, 0.44).split(0.30).mix(1.02, -0.02, 0, 0, 1, 0, 0, 0.06, 0.94);
        add("bleach").tone(0.15, 1.45, 0.45).lift(0.03, 0.03, 0.03);
        add("crossProcess").tone(0, 1.30, 1.20).lift(-0.02, 0.04, -0.03).gain(1.05, 1, 0.92).shadow(0.10, 0.23, 0.06).high(1, 0.88, 0.38).split(0.25);
        add("polaroid").tone(0.08, 0.85, 0.90).lift(0.06, 0.05, 0.07).gain(0.98, 0.98, 1).high(1, 0.94, 0.82).split(0.20);
        add("lomo").tone(0, 1.35, 1.30).lift(0, 0, 0.02).gain(1.05, 1, 0.95);
        add("noirFilm").tone(0, 1.40, 0);
        add("archive").tone(0, 0.95, 0.15).lift(0.05, 0.03, 0).gain(1.10, 1, 0.80);
        add("fadedSummer").tone(0.12, 0.80, 0.75).lift(0.07, 0.06, 0.04).gain(1.02, 1, 0.96).high(1, 0.91, 0.75).split(0.25);
        add("winterAsh").tone(-0.05, 1.05, 0.55).lift(0, 0.01, 0.04).gain(0.95, 0.99, 1.06).shadow(0.10, 0.14, 0.19).split(0.20);
        add("neonNight").tone(-0.10, 1.25, 1.20).lift(0.02, -0.02, 0.05).gain(1.02, 0.94, 1.08).shadow(0, 0.22, 0.27).high(1, 0.25, 0.75).split(0.35);
        add("infrared").tone(0, 1.20, 1.30).mix(0, 1, 0, 1, 0, 0, 0, 0, 1);
        add("autumn").tone(0, 1.10, 1).lift(0.03, 0, -0.02).gain(1.08, 0.98, 0.88);
        add("pastel").tone(0.15, 0.75, 0.85).lift(0.08, 0.08, 0.08).gain(0.96, 0.96, 0.98);
    }

    static Look find(String id) {
        return all.get(id);
    }

    static float[] balance(double kelvin, double tint) {
        final double[] target = blackbody(kelvin);
        final double[] neutral = blackbody(6500);
        final float[] result = new float[3];
        double luma = 0;
        final double[] weights = {0.2126, 0.7152, 0.0722};
        for (int i = 0; i < 3; i++) {
            double value = target[i] / neutral[i];
            value *= i == 1 ? 1 - tint / 150 * 0.25 : 1 + tint / 150 * 0.12;
            result[i] = (float) value;
            luma += value * weights[i];
        }
        for (int i = 0; i < 3; i++) {
            result[i] /= (float) luma;
        }
        return result;
    }

    private static double[] blackbody(double kelvin) {
        final double t = kelvin / 100;
        final double r = t <= 66 ? 255 : 329.698727446 * Math.pow(t - 60, -0.1332047592);
        final double g = t <= 66 ? 99.4708025861 * Math.log(t) - 161.1195681661 : 288.1221695283 * Math.pow(t - 60, -0.0755148492);
        final double b = t >= 66 ? 255 : 138.5177312231 * Math.log(t - 10) - 305.0447927307;
        return new double[]{linear(r), linear(g), linear(b)};
    }

    private static double linear(double value) {
        return Math.pow(Math.max(1, Math.min(255, value)) / 255, 2.2);
    }
}
