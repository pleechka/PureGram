package org.puregram.camera;

final class Face {

    static final int LEFT_EYE = 0;
    static final int RIGHT_EYE = 1;
    static final int LEFT_BROW = 2;
    static final int RIGHT_BROW = 3;
    static final int NOSE = 4;
    static final int LIPS = 5;
    static final int OVAL = 6;
    static final int PARTS = 7;

    float x;
    float y;
    float w;
    float h;
    float roll;
    float[][] parts;

    Face scaled(float width, float height) {
        final Face result = new Face();
        result.x = x * width;
        result.y = y * height;
        result.w = w * width;
        result.h = h * height;
        result.roll = roll;
        if (parts != null) {
            result.parts = new float[PARTS][];
            for (int i = 0; i < PARTS; i++) {
                result.parts[i] = parts[i].clone();
                for (int j = 0; j < parts[i].length; j += 2) {
                    result.parts[i][j] *= width;
                    result.parts[i][j + 1] *= height;
                }
            }
        }
        return result;
    }

    float midX() {
        return x + w / 2;
    }

    float midY() {
        return y + h / 2;
    }

    float side() {
        return Math.max(w, h);
    }

    float[] part(int index) {
        return parts == null || parts[index].length < 4 ? null : parts[index];
    }

    float[] center(int index) {
        final float[] points = part(index);
        if (points == null) {
            return null;
        }
        float sumX = 0;
        float sumY = 0;
        for (int i = 0; i < points.length; i += 2) {
            sumX += points[i];
            sumY += points[i + 1];
        }
        return new float[]{sumX * 2 / points.length, sumY * 2 / points.length};
    }

    static float[] bounds(float[]... sets) {
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (float[] points : sets) {
            for (int i = 0; points != null && i < points.length; i += 2) {
                minX = Math.min(minX, points[i]);
                maxX = Math.max(maxX, points[i]);
                minY = Math.min(minY, points[i + 1]);
                maxY = Math.max(maxY, points[i + 1]);
            }
        }
        return maxX < minX ? null : new float[]{minX, minY, maxX - minX, maxY - minY};
    }

    float eyeDistance() {
        final float[] left = center(LEFT_EYE);
        final float[] right = center(RIGHT_EYE);
        return left == null || right == null ? w * 0.42f : (float) Math.hypot(right[0] - left[0], right[1] - left[1]);
    }

    float[] chin() {
        final float[] oval = part(OVAL);
        if (oval == null) {
            return null;
        }
        final float cos = (float) Math.cos(-roll);
        final float sin = (float) Math.sin(-roll);
        float lowest = Float.MAX_VALUE;
        float[] result = null;
        for (int i = 0; i < oval.length; i += 2) {
            final float value = sin * oval[i] + cos * oval[i + 1];
            if (value < lowest) {
                lowest = value;
                result = new float[]{oval[i], oval[i + 1]};
            }
        }
        return result;
    }

    private static float[] inset(float[] rect, float dx, float dy) {
        return new float[]{rect[0] - rect[2] * dx, rect[1] - rect[3] * dy, rect[2] * (1 + 2 * dx), rect[3] * (1 + 2 * dy)};
    }

    private float[] fallback(float left, float bottom, float width, float height) {
        return new float[]{x + left * w, y + bottom * h, width * w, height * h};
    }

    static float[] anchor(String anchor, Face face, float width, float height) {
        if ("fullFrame".equals(anchor)) {
            return new float[]{0, 0, width, height};
        }
        if (face == null) {
            return null;
        }
        final float[] left = face.part(LEFT_EYE);
        final float[] right = face.part(RIGHT_EYE);
        switch (anchor) {
            case "eyes":
                return left == null || right == null ? face.fallback(0, 0.55f, 1, 0.25f) : inset(bounds(left, right), 0.25f, 0.6f);
            case "leftEye":
                return left == null ? face.fallback(0.1f, 0.56f, 0.32f, 0.2f) : inset(bounds(left), 0.4f, 0.9f);
            case "rightEye":
                return right == null ? face.fallback(0.58f, 0.56f, 0.32f, 0.2f) : inset(bounds(right), 0.4f, 0.9f);
            case "nose":
                final float[] nose = face.part(NOSE);
                return nose == null ? face.fallback(0.35f, 0.4f, 0.3f, 0.25f) : inset(bounds(nose), 0.2f, 0.2f);
            case "mouth":
                final float[] lips = face.part(LIPS);
                return lips == null ? face.fallback(0.25f, 0.1f, 0.5f, 0.2f) : inset(bounds(lips), 0.15f, 0.35f);
            case "forehead":
                final float[] brows = bounds(face.part(LEFT_BROW), face.part(RIGHT_BROW));
                return brows == null ? face.fallback(0.1f, 0.78f, 0.8f, 0.28f) : new float[]{brows[0] + brows[2] / 2 - face.w * 0.4f, brows[1] + brows[3] + face.h * 0.02f, face.w * 0.8f, face.h * 0.28f};
            case "chin":
                final float[] chin = face.chin();
                return chin == null ? face.fallback(0.22f, -0.06f, 0.56f, 0.24f) : new float[]{chin[0] - face.w * 0.28f, chin[1] - face.h * 0.12f, face.w * 0.56f, face.h * 0.24f};
            default:
                return new float[]{face.x, face.y, face.w, face.h};
        }
    }
}
