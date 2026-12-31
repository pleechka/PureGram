package org.puregram.camera;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.util.Log;

import org.webrtc.EglBase;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Draws every mask and every filter on an invented picture, for the self check. */
public final class MaskCheck {

    private static final int SIDE = 480;
    private static final int FRAMES = 14;
    private static final float[] IDENTITY = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

    private MaskCheck() {
    }

    public static void invent(boolean on) {
        FaceTracker.invented = on ? face() : null;
    }

    public static void start(String tag, Runnable done) {
        final Thread thread = new Thread(() -> {
            try {
                run(tag);
            } catch (Throwable e) {
                Log.e(tag, "FAIL masks", e);
            }
            FaceTracker.invented = null;
            done.run();
        }, "MaskCheck");
        thread.start();
    }

    private static void run(String tag) throws Exception {
        final EglBase egl = EglBase.create(null, EglBase.CONFIG_PIXEL_BUFFER);
        egl.createPbufferSurface(16, 16);
        egl.makeCurrent();
        final int texture = MaskChain.texture();
        final Bitmap picture = picture();
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, picture, 0);
        picture.recycle();
        final MaskChain chain = new MaskChain();
        final List<Mask> masks = new ArrayList<>();
        for (String id : Mask.BUILT_IN) {
            masks.add(Mask.builtIn(id));
        }
        for (String category : Filter.CATEGORIES) {
            for (Filter filter : Filter.in(category)) {
                masks.add(new Mask(filter.id, Effect.filter(filter.id)));
            }
        }
        double time = 0;
        final int before = FaceTracker.people;
        final long started = System.currentTimeMillis();
        int sharp = 0;
        for (int frame = 0; frame < 1200 && FaceTracker.people < before + 2; frame++) {
            chain.begin(SIDE, SIDE);
            chain.load(texture, false, IDENTITY);
            chain.render(Mask.builtIn("backgroundBlur"), null, false, time += 0.04);
            sharp = frame == 0 ? colours(chain) : sharp;
            Thread.sleep(30);
        }
        chain.begin(SIDE, SIDE);
        chain.load(texture, false, IDENTITY);
        chain.render(Mask.builtIn("backgroundBlur"), null, false, time += 0.04);
        final int blurred = colours(chain);
        Log.i(tag, "MASK person: " + (FaceTracker.people - before) + " outlines in " + (System.currentTimeMillis() - started) + " ms, " + FaceTracker.outline + ", colours " + sharp + " and " + blurred);
        if (FaceTracker.people == before || blurred == sharp) {
            Log.e(tag, "FAIL the background is not told from the person");
        }
        for (int pass = 0; pass < 2; pass++) {
            FaceTracker.invented = pass == 0 ? null : face();
            for (Mask mask : masks) {
                for (int frame = 0; frame < FRAMES; frame++) {
                    chain.begin(SIDE, SIDE);
                    chain.load(texture, false, IDENTITY);
                    chain.render(mask, null, false, time += 0.04);
                    Thread.sleep(mask.needs() == 0 ? 1 : 12);
                }
                final int colours = colours(chain);
                final int error = GLES20.glGetError();
                Log.i(tag, "MASK " + pass + " " + mask.id + " colours " + colours);
                if (error != 0 || !chain.broken().isEmpty()) {
                    Log.e(tag, "FAIL mask " + mask.id + " error " + error + " " + chain.broken());
                }
            }
        }
        chain.release();
        egl.release();
    }

    private static int colours(MaskChain chain) {
        final ByteBuffer pixels = ByteBuffer.allocateDirect(SIDE * SIDE * 4);
        chain.read(pixels);
        final HashSet<Integer> found = new HashSet<>();
        for (int i = 0; i < SIDE * SIDE; i += 7) {
            found.add(pixels.getInt(i * 4));
        }
        return found.size();
    }

    private static Bitmap picture() {
        final Bitmap result = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(result);
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, SIDE, SIDE, Color.BLUE, Color.GREEN, Shader.TileMode.CLAMP));
        canvas.drawPaint(paint);
        paint.setShader(new LinearGradient(0, 120, 0, 400, 0xFFF1C9A5, 0xFFC98F6B, Shader.TileMode.CLAMP));
        canvas.drawRect(120, 380, 360, SIDE, paint);
        canvas.drawOval(140, 100, 340, 380, paint);
        paint.setShader(null);
        paint.setColor(Color.WHITE);
        canvas.drawOval(175, 200, 225, 226, paint);
        canvas.drawOval(255, 200, 305, 226, paint);
        paint.setColor(0xFF3A2416);
        canvas.drawCircle(200, 213, 11, paint);
        canvas.drawCircle(280, 213, 11, paint);
        canvas.drawRect(172, 178, 228, 188, paint);
        canvas.drawRect(252, 178, 308, 188, paint);
        paint.setColor(0xFFB06A4C);
        canvas.drawOval(228, 220, 252, 280, paint);
        paint.setColor(0xFFA83A3A);
        canvas.drawOval(200, 305, 280, 332, paint);
        return result;
    }

    private static Face face() {
        final Face result = new Face();
        result.x = 0.29f;
        result.y = 0.21f;
        result.w = 0.42f;
        result.h = 0.58f;
        result.roll = 0.1f;
        result.parts = new float[Face.PARTS][];
        result.parts[Face.LEFT_EYE] = ring(0.417f, 0.556f, 0.05f, 0.03f);
        result.parts[Face.RIGHT_EYE] = ring(0.583f, 0.556f, 0.05f, 0.03f);
        result.parts[Face.LEFT_BROW] = ring(0.417f, 0.62f, 0.05f, 0.01f);
        result.parts[Face.RIGHT_BROW] = ring(0.583f, 0.62f, 0.05f, 0.01f);
        result.parts[Face.NOSE] = ring(0.5f, 0.48f, 0.03f, 0.06f);
        result.parts[Face.LIPS] = ring(0.5f, 0.336f, 0.08f, 0.03f);
        result.parts[Face.OVAL] = ring(0.5f, 0.5f, 0.21f, 0.29f);
        return result;
    }

    private static float[] ring(float x, float y, float width, float height) {
        final float[] result = new float[32];
        for (int i = 0; i < 16; i++) {
            result[i * 2] = x + width * (float) Math.cos(Math.PI * i / 8);
            result[i * 2 + 1] = y + height * (float) Math.sin(Math.PI * i / 8);
        }
        return result;
    }
}
