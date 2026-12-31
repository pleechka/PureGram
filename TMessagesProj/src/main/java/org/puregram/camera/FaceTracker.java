package org.puregram.camera;

import android.graphics.Bitmap;
import android.graphics.PointF;
import android.graphics.Rect;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.FaceContour;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;
import com.google.mlkit.vision.segmentation.Segmentation;
import com.google.mlkit.vision.segmentation.SegmentationMask;
import com.google.mlkit.vision.segmentation.Segmenter;
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions;

import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.FileLog;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.List;
import java.util.concurrent.TimeUnit;

final class FaceTracker {

    private static final double HOLD = 1.2;

    static volatile Face invented;
    static volatile int people;
    static volatile String outline;

    private final DispatchQueue queue = new DispatchQueue("puregramFaces");
    private final Object lock = new Object();
    private FaceDetector rectangles;
    private FaceDetector contours;
    private Segmenter segmenter;
    private boolean busy;
    private boolean released;
    private double lastFace = -100;
    private double lastPerson = -100;
    private double foundAt = -100;
    private Face latest;
    private Face smooth;
    private int generation;

    private ByteBuffer person;
    private int personWidth;
    private int personHeight;
    private int personVersion;

    int wanted(int needs, double time, double slowdown) {
        synchronized (lock) {
            if (busy || needs == 0 || released) {
                return 0;
            }
            if (time < lastFace || time < lastPerson) {
                lastFace = lastPerson = -100;
            }
            int result = 0;
            if ((needs & Filter.FACE) != 0 && time - lastFace >= ((needs & Filter.LANDMARKS) != 0 ? 0.075 : 0.05) * slowdown) {
                result |= needs & (Filter.FACE | Filter.LANDMARKS);
            }
            if ((needs & Filter.PERSON) != 0 && time - lastPerson >= 0.1 * slowdown) {
                result |= Filter.PERSON;
            }
            return result;
        }
    }

    void submit(Bitmap image, int wanted, double time) {
        final int started;
        synchronized (lock) {
            busy = true;
            started = generation;
            if ((wanted & Filter.FACE) != 0) {
                lastFace = time;
            }
            if ((wanted & Filter.PERSON) != 0) {
                lastPerson = time;
            }
        }
        queue.postRunnable(() -> {
            try {
                final InputImage input = InputImage.fromBitmap(image, 0);
                if ((wanted & Filter.FACE) != 0) {
                    final Face face = detect(input, (wanted & Filter.LANDMARKS) != 0, image.getWidth(), image.getHeight());
                    synchronized (lock) {
                        if (face != null && started == generation) {
                            latest = face;
                            foundAt = time;
                        }
                    }
                }
                if ((wanted & Filter.PERSON) != 0) {
                    segment(input);
                }
            } catch (Throwable e) {
                FileLog.e(e);
            } finally {
                synchronized (lock) {
                    busy = false;
                }
            }
        });
    }

    private Face detect(InputImage input, boolean landmarks, int width, int height) throws Exception {
        FaceDetector detector = landmarks ? contours : rectangles;
        if (detector == null) {
            detector = FaceDetection.getClient(new FaceDetectorOptions.Builder()
                    .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                    .setContourMode(landmarks ? FaceDetectorOptions.CONTOUR_MODE_ALL : FaceDetectorOptions.CONTOUR_MODE_NONE)
                    .setMinFaceSize(0.1f)
                    .build());
            if (landmarks) {
                contours = detector;
            } else {
                rectangles = detector;
            }
        }
        final List<com.google.mlkit.vision.face.Face> faces = Tasks.await(detector.process(input), 3, TimeUnit.SECONDS);
        com.google.mlkit.vision.face.Face best = null;
        int bestArea = 0;
        for (com.google.mlkit.vision.face.Face face : faces) {
            final Rect box = face.getBoundingBox();
            if (box.width() * box.height() > bestArea) {
                bestArea = box.width() * box.height();
                best = face;
            }
        }
        if (best == null) {
            return null;
        }
        final Rect box = best.getBoundingBox();
        final Face result = new Face();
        result.x = box.left / (float) width;
        result.y = 1 - box.bottom / (float) height;
        result.w = box.width() / (float) width;
        result.h = box.height() / (float) height;
        result.roll = (float) Math.toRadians(best.getHeadEulerAngleZ());
        if (landmarks && best.getContour(FaceContour.FACE) != null) {
            result.parts = new float[Face.PARTS][];
            result.parts[Face.LEFT_EYE] = points(best, width, height, FaceContour.RIGHT_EYE);
            result.parts[Face.RIGHT_EYE] = points(best, width, height, FaceContour.LEFT_EYE);
            result.parts[Face.LEFT_BROW] = points(best, width, height, FaceContour.RIGHT_EYEBROW_TOP);
            result.parts[Face.RIGHT_BROW] = points(best, width, height, FaceContour.LEFT_EYEBROW_TOP);
            result.parts[Face.NOSE] = points(best, width, height, FaceContour.NOSE_BRIDGE, FaceContour.NOSE_BOTTOM);
            result.parts[Face.LIPS] = points(best, width, height, FaceContour.UPPER_LIP_TOP, -FaceContour.LOWER_LIP_BOTTOM);
            result.parts[Face.OVAL] = points(best, width, height, FaceContour.FACE);
        }
        return result;
    }

    private static float[] points(com.google.mlkit.vision.face.Face face, int width, int height, int... types) {
        int count = 0;
        for (int type : types) {
            final FaceContour contour = face.getContour(Math.abs(type));
            count += contour == null ? 0 : contour.getPoints().size();
        }
        final float[] result = new float[count * 2];
        int index = 0;
        for (int type : types) {
            final FaceContour contour = face.getContour(Math.abs(type));
            if (contour == null) {
                continue;
            }
            final List<PointF> points = contour.getPoints();
            final PointF last = index == 0 ? null : new PointF(result[index - 2] * width, (1 - result[index - 1]) * height);
            final boolean reversed = last != null && !points.isEmpty() && distance(last, points.get(0)) > distance(last, points.get(points.size() - 1));
            for (int i = 0; i < points.size(); i++) {
                final PointF point = points.get(reversed ? points.size() - 1 - i : i);
                result[index++] = point.x / width;
                result[index++] = 1 - point.y / height;
            }
        }
        return result;
    }

    private static float distance(PointF a, PointF b) {
        return (float) Math.hypot(a.x - b.x, a.y - b.y);
    }

    private void segment(InputImage input) throws Exception {
        if (segmenter == null) {
            segmenter = Segmentation.getClient(new SelfieSegmenterOptions.Builder().setDetectorMode(SelfieSegmenterOptions.STREAM_MODE).enableRawSizeMask().build());
        }
        final SegmentationMask mask = Tasks.await(segmenter.process(input), 10, TimeUnit.SECONDS);
        final ByteBuffer raw = mask.getBuffer();
        raw.rewind();
        final FloatBuffer values = raw.asFloatBuffer();
        final int count = mask.getWidth() * mask.getHeight();
        final ByteBuffer bytes = ByteBuffer.allocateDirect(count);
        for (int i = 0; i < count; i++) {
            bytes.put((byte) Math.round(Math.max(0, Math.min(1, values.get(i))) * 255));
        }
        bytes.position(0);
        synchronized (lock) {
            person = bytes;
            personWidth = mask.getWidth();
            personHeight = mask.getHeight();
            personVersion++;
        }
        outline = (bytes.get(count / 2 + mask.getWidth() / 2) & 255) + " in the middle, " + (bytes.get(0) & 255) + " in the corner";
        people++;
    }

    int personVersion() {
        synchronized (lock) {
            return personVersion;
        }
    }

    ByteBuffer person(int[] size) {
        synchronized (lock) {
            size[0] = personWidth;
            size[1] = personHeight;
            return person;
        }
    }

    Face face(double time, float width, float height) {
        final Face given = invented;
        if (given != null) {
            return given.scaled(width, height);
        }
        synchronized (lock) {
            if (latest == null || time - foundAt > HOLD) {
                return null;
            }
            if (smooth == null) {
                smooth = latest.scaled(1, 1);
            } else {
                follow();
            }
            return smooth.scaled(width, height);
        }
    }

    private void follow() {
        final float size = Math.max(0.0001f, Math.max(smooth.w, smooth.h));
        final float motion = Math.max(
                (float) Math.hypot(latest.midX() - smooth.midX(), latest.midY() - smooth.midY()) / size,
                (Math.abs(latest.w - smooth.w) + Math.abs(latest.h - smooth.h)) / (2 * size));
        final float alpha = factor(motion);
        smooth.x += (latest.x - smooth.x) * alpha;
        smooth.y += (latest.y - smooth.y) * alpha;
        smooth.w += (latest.w - smooth.w) * alpha;
        smooth.h += (latest.h - smooth.h) * alpha;
        float delta = latest.roll - smooth.roll;
        while (delta > Math.PI) {
            delta -= 2 * Math.PI;
        }
        while (delta < -Math.PI) {
            delta += 2 * Math.PI;
        }
        if (Math.abs(delta) > 1.2f) {
            smooth.roll = latest.roll;
        } else if (Math.abs(delta) > 0.004f) {
            smooth.roll += delta * 0.35f;
        }
        if (latest.parts == null) {
            smooth.parts = null;
            return;
        }
        boolean same = smooth.parts != null;
        for (int i = 0; same && i < Face.PARTS; i++) {
            same = smooth.parts[i].length == latest.parts[i].length;
        }
        if (!same) {
            smooth.parts = latest.scaled(1, 1).parts;
            return;
        }
        for (int i = 0; i < Face.PARTS; i++) {
            final float[] from = smooth.parts[i];
            final float[] to = latest.parts[i];
            for (int j = 0; j < from.length; j += 2) {
                final float distance = (float) Math.hypot(to[j] - from[j], to[j + 1] - from[j + 1]) / size;
                if (distance >= 0.012f) {
                    final float step = factor(distance);
                    from[j] += (to[j] - from[j]) * step;
                    from[j + 1] += (to[j + 1] - from[j + 1]) * step;
                }
            }
        }
    }

    private static float factor(float motion) {
        if (motion < 0.006f) {
            return 0;
        }
        if (motion > 0.45f) {
            return 1;
        }
        final float t = Math.min(1, (motion - 0.006f) / 0.314f);
        return 0.15f + 0.75f * t * t;
    }

    void reset() {
        synchronized (lock) {
            generation++;
            latest = null;
            smooth = null;
            foundAt = -100;
            person = null;
            personVersion++;
        }
    }

    void release() {
        synchronized (lock) {
            released = true;
        }
        queue.postRunnable(() -> {
            if (rectangles != null) {
                rectangles.close();
            }
            if (contours != null) {
                contours.close();
            }
            if (segmenter != null) {
                segmenter.close();
            }
            queue.recycle();
        });
    }
}
