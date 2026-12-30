package org.puregram.camera;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.opengl.EGL14;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLUtils;

import org.telegram.messenger.FileLog;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MaskChain {

    private static final String VERTEX = "attribute vec2 p;varying vec2 v;void main(){v=p*0.5+0.5;gl_Position=vec4(p,0.0,1.0);}";
    private static final String TAIL = "\nvoid main(){gl_FragColor=vec4(clamp(effect(v*frame).rgb,0.0,1.0),1.0);}";
    private static final int MEASURE = 6;

    static final class Target {
        int texture;
        int buffer;
        int width;
        int height;
    }

    private static final class Image {
        int texture;
        int width;
        int height;
    }

    private static final class Program {
        int id;
        final Map<String, Integer> locations = new HashMap<>();

        int at(String name) {
            Integer location = locations.get(name);
            if (location == null) {
                locations.put(name, location = GLES20.glGetUniformLocation(id, name));
            }
            return location;
        }
    }

    private static volatile Map<String, String> sections;

    private final FloatBuffer quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
    private final Map<String, Program> programs = new HashMap<>();
    private final Set<String> broken = new HashSet<>();
    private final Map<String, Image> images = new HashMap<>();
    private final List<Target> free = new ArrayList<>();
    private final List<Target> used = new ArrayList<>();
    private final FaceTracker tracker = new FaceTracker();
    private final Governor governor = new Governor();

    private Target input;
    private Target result;
    private Target marks;
    private Mask mask;
    private int width;
    private int height;
    private float unit;
    private double time;
    private Face face;
    private int frames;
    private long startedAt;
    private long lastMeasured;
    private ByteBuffer pixels;
    private int personTexture;
    private int personVersion;
    private int personReady;
    private Map<String, Object> params;
    private Map<String, Double> scales;
    private Filter filter;
    private boolean strict;
    private boolean failed;
    private volatile int measuredFps;

    static {
        // The graphics driver of Samsung's Xclipse crashes when the last user of the display ends it.
        final int[] version = new int[2];
        EGL14.eglInitialize(EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY), version, 0, version, 1);
    }

    public MaskChain() {
        quad.put(new float[]{-1, -1, 1, -1, -1, 1, 1, 1}).position(0);
    }

    private static Map<String, String> sections() {
        Map<String, String> value = sections;
        if (value == null) {
            value = new HashMap<>();
            for (String part : Filter.asset("filters.glsl").split("(^|\n)//# ")) {
                final int end = part.indexOf('\n');
                if (end > 0) {
                    value.put(part.substring(0, end).trim(), part.substring(end + 1));
                }
            }
            sections = value;
        }
        return value;
    }

    public int fps() {
        return measuredFps;
    }

    public boolean simplified() {
        return governor.simplified();
    }

    public int begin(int width, int height) {
        startedAt = System.nanoTime();
        if (input == null || this.width != width || this.height != height) {
            this.width = width;
            this.height = height;
            for (Target target : free) {
                delete(target);
            }
            free.clear();
            if (input != null) {
                delete(input);
            }
            if (result != null) {
                delete(result);
                result = null;
            }
            input = create(width, height);
            unit = Math.min(width, height) / 720f;
        }
        return input.buffer;
    }

    public int input() {
        return input == null ? 0 : input.texture;
    }

    public void load(int texture, boolean external, float[] matrix) {
        final int[] attribute = new int[1];
        GLES20.glGetVertexAttribiv(0, GLES20.GL_VERTEX_ATTRIB_ARRAY_ENABLED, attribute, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glDisable(GLES20.GL_BLEND);
        final String name = external ? "\nexternal" : "\nplain";
        Program program = programs.get(name);
        if (program == null) {
            final String sampler = external ? "samplerExternalOES" : "sampler2D";
            program = new Program();
            program.id = link(VERTEX, (external ? "#extension GL_OES_EGL_image_external : require\n" : "") + "precision highp float;varying vec2 v;uniform " + sampler + " s;uniform mat4 place;void main(){gl_FragColor=vec4(texture2D(s,(place*vec4(v,0.0,1.0)).xy).rgb,1.0);}");
            programs.put(name, program);
        }
        final int target = external ? GLES11Ext.GL_TEXTURE_EXTERNAL_OES : GLES20.GL_TEXTURE_2D;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, input.buffer);
        GLES20.glViewport(0, 0, width, height);
        GLES20.glUseProgram(program.id);
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, quad);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(target, texture);
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glUniform1i(program.at("s"), 0);
        GLES20.glUniformMatrix4fv(program.at("place"), 1, false, matrix, 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glBindTexture(target, 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        if (attribute[0] == 0) {
            GLES20.glDisableVertexAttribArray(0);
        }
    }

    public int render(Mask mask, WatermarkImage watermark, boolean strict, double time) {
        this.time = time;
        this.strict = strict;
        if (this.mask != mask) {
            final int before = this.mask == null ? 0 : this.mask.needs();
            this.mask = mask;
            failed = false;
            MaskGuard.enter(mask);
            governor.reset();
            dropImages();
            if (mask == null || before == 0) {
                tracker.reset();
            }
        }
        governor.tick(time);
        final int[] attribute = new int[1];
        GLES20.glGetVertexAttribiv(0, GLES20.GL_VERTEX_ATTRIB_ARRAY_ENABLED, attribute, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
        if (result != null) {
            free.add(result);
            result = null;
        }
        Target image = input;
        try {
            if (mask != null && failed) {
                if (strict) {
                    image = draw("solid", image, "p_color", new float[]{0, 0, 0, 1});
                }
            } else if (mask != null) {
                final int needs = mask.needs();
                final int wanted = tracker.wanted(needs, time, governor.slowdown);
                if (wanted != 0) {
                    look(wanted);
                }
                face = (needs & Filter.FACE) != 0 ? tracker.face(time, width, height) : null;
                if ((needs & Filter.PERSON) != 0) {
                    uploadPerson();
                }
                for (int i = 0; i < mask.effects.size(); i++) {
                    final Effect effect = mask.effects.get(i);
                    if (effect.enabled) {
                        image = apply(effect, governor.applied(i), image);
                        for (int j = used.size() - 1; j >= 0; j--) {
                            if (used.get(j) != image) {
                                free.add(used.remove(j));
                            }
                        }
                    }
                }
            }
            filter = null;
            if (watermark != null) {
                image = watermark(watermark, image);
            }
        } catch (Throwable e) {
            FileLog.e(e);
            failed = e instanceof Error;
            filter = null;
            if (strict) {
                image = draw("solid", image, "p_color", new float[]{0, 0, 0, 1});
            }
        }
        if (image == input) {
            image = draw("copy", image);
        }
        used.remove(image);
        free.addAll(used);
        used.clear();
        result = image;
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        if (attribute[0] == 0) {
            GLES20.glDisableVertexAttribArray(0);
        }
        if (mask != null && ++frames % MEASURE == 0) {
            GLES20.glFinish();
            final double spent = (System.nanoTime() - startedAt) / 1e6;
            governor.record(spent, MEASURE, mask.effects);
            measuredFps = lastMeasured == 0 ? 0 : (int) Math.round(Math.min(30, MEASURE * 1e9 / Math.max(1, System.nanoTime() - lastMeasured)));
            lastMeasured = System.nanoTime();
        }
        return result.texture;
    }

    void turn(int texture, int framebuffer, int width, int height, int degrees) {
        final int[] attribute = new int[1];
        GLES20.glGetVertexAttribiv(0, GLES20.GL_VERTEX_ATTRIB_ARRAY_ENABLED, attribute, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glDisable(GLES20.GL_BLEND);
        final Program program = program("turn");
        if (program != null) {
            start(program, texture, framebuffer, width, height);
            final float cos = Math.round(Math.cos(Math.toRadians(degrees)));
            final float sin = Math.round(Math.sin(Math.toRadians(degrees)));
            GLES20.glUniform4f(program.at("spin"), cos, sin, -sin, cos);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        if (attribute[0] == 0) {
            GLES20.glDisableVertexAttribArray(0);
        }
    }

    Set<String> broken() {
        return broken;
    }

    void read(ByteBuffer buffer) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, result.buffer);
        GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buffer);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
    }

    public void reset() {
        tracker.reset();
        governor.reset();
        measuredFps = 0;
        lastMeasured = 0;
    }

    public void release() {
        MaskGuard.enter(null);
        tracker.release();
        for (Program program : programs.values()) {
            GLES20.glDeleteProgram(program.id);
        }
        programs.clear();
        dropImages();
        used.addAll(free);
        free.clear();
        if (input != null) {
            used.add(input);
        }
        if (result != null) {
            used.add(result);
        }
        if (marks != null) {
            used.add(marks);
        }
        for (Target target : used) {
            delete(target);
        }
        used.clear();
        input = result = marks = null;
        if (personTexture != 0) {
            GLES20.glDeleteTextures(1, new int[]{personTexture}, 0);
            personTexture = 0;
        }
    }

    private void look(int wanted) {
        final float scale = Math.min(1, ((wanted & Filter.LANDMARKS) != 0 ? 360f : 256f) / Math.min(width, height));
        final int w = Math.max(32, Math.round(width * scale) & ~1);
        final int h = Math.max(32, Math.round(height * scale) & ~1);
        if (marks == null || marks.width != w || marks.height != h) {
            if (marks != null) {
                delete(marks);
            }
            marks = create(w, h);
            pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        }
        final Program program = program("flip");
        if (program == null) {
            return;
        }
        start(program, input.texture, marks.buffer, w, h);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        pixels.position(0);
        GLES20.glPixelStorei(GLES20.GL_PACK_ALIGNMENT, 4);
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels);
        final Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        pixels.position(0);
        bitmap.copyPixelsFromBuffer(pixels);
        tracker.submit(bitmap, wanted, time);
    }

    private void uploadPerson() {
        final int version = tracker.personVersion();
        if (version == personVersion) {
            return;
        }
        personVersion = version;
        final int[] size = new int[2];
        final ByteBuffer data = tracker.person(size);
        if (data == null) {
            personReady = 0;
            return;
        }
        if (personTexture == 0) {
            personTexture = texture();
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, personTexture);
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_LUMINANCE, size[0], size[1], 0, GLES20.GL_LUMINANCE, GLES20.GL_UNSIGNED_BYTE, data);
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 4);
        personReady = personTexture;
    }

    private Target apply(Effect effect, int degraded, Target source) {
        filter = effect.filter();
        params = effect.params;
        scales = null;
        if (filter != null && degraded > 0) {
            params = new HashMap<>(effect.params);
            scales = new HashMap<>();
            for (int i = 0; i < Math.min(degraded, filter.degrade.size()); i++) {
                final Filter.Step step = filter.degrade.get(i);
                if (step.disable) {
                    if (!strict || !effect.hidesFace()) {
                        return source;
                    }
                } else if (step.set != null) {
                    params.put(step.param, step.set);
                } else {
                    final Double before = scales.get(step.param);
                    scales.put(step.param, (before == null ? 1 : before) * step.scale);
                }
            }
        }
        if (strict && effect.hidesFace() && face == null) {
            return draw("art.pixelate", source, "p_center", new float[]{width / 2f, height / 2f}, "p_scale", 48f);
        }
        final Target output = filter != null ? filter(effect, source) : legacy(effect, source);
        if (filter != null && effect.opacity != null && effect.opacity < 0.999 && filter.param("opacity") == null && output != source) {
            return draw("mixer", source, "b", output, "amount", effect.opacity.floatValue());
        }
        return output;
    }

    private Object value(String id) {
        final Object value = params.get(id);
        if (value != null) {
            return value;
        }
        final Filter.Param param = filter == null ? null : filter.param(id);
        return param == null ? null : param.def;
    }

    private float number(String id) {
        final Object value = value(id);
        final double number = value instanceof Double ? (Double) value : value instanceof Boolean ? ((Boolean) value ? 1 : 0) : 0;
        final Double scale = scales == null ? null : scales.get(id);
        return (float) (scale == null ? number : number * scale);
    }

    private boolean flag(String id) {
        return number(id) >= 0.5f;
    }

    private String text(String id) {
        final Object value = value(id);
        return value instanceof String ? (String) value : "";
    }

    private float[] color(String id) {
        return color(Effect.color(text(id), Color.WHITE));
    }

    private static float[] color(int value) {
        return new float[]{Color.red(value) / 255f, Color.green(value) / 255f, Color.blue(value) / 255f, Color.alpha(value) / 255f};
    }

    private float shortSide() {
        return Math.min(width, height);
    }

    private Target filter(Effect effect, Target source) {
        final String id = filter.id;
        final Looks.Look look = Looks.find(id);
        if (look != null) {
            return film(look, source, number("intensity"), id.equals("film.lomo") ? 1 : id.equals("film.noirFilm") ? 2 : 0);
        }
        switch (id) {
            case "film.custom":
                final Looks.Look custom = new Looks.Look().tone(number("exposure"), number("contrast"), number("saturation"))
                        .lift(number("liftR"), number("liftG"), number("liftB")).gain(number("gainR"), number("gainG"), number("gainB")).split(number("splitAmount"));
                custom.gamma = new float[]{number("gammaR"), number("gammaG"), number("gammaB")};
                custom.shadow = color("shadowTint");
                custom.high = color("highlightTint");
                return film(custom, source, number("intensity"), 0);
            case "tone.temperature":
                return draw(id, source, "balance", Looks.balance(number("temp"), number("tint")));
            case "tone.highlightShadow":
                return draw(id, source, "b", blur(source, Math.max(1, number("radius") * unit), false));
            case "light.bloom":
            case "light.gloom":
                return draw(id, source, "b", blur(source, number("radius") * unit, false));
            case "light.vignetteFace":
                return face == null ? source : draw("light.vignetteAt", source, "p_center", new float[]{face.midX(), face.midY()}, "side", face.side());
            case "light.spotFace":
                return face == null ? source : draw("light.spot", source, "p_position", new float[]{face.midX(), face.midY() + face.h}, "p_target", new float[]{face.midX(), face.midY()});
            case "retro.vhs":
                final float strength = number("intensity");
                return draw("retro.scanlines", film(Looks.find("film.archive"), split(source, 8 * strength, 0), 0.7f * strength, 0), "p_width", 3f, "p_sharpness", 0.6f, "p_opacity", 0.35f * strength);
            case "art.edgeWork":
                return draw(id, source, "b", blur(source, Math.max(0.8f, number("radius") * 1.5f * unit), false));
            case "art.edgesGlow":
                final Target edges = draw("edges", source);
                return number("glow") < 0.01f ? edges : draw(id, edges, "b", blur(edges, 8 * unit, false));
            case "distort.bulgeFace":
            case "distort.pinchFace":
                return face == null ? source : draw(id.equals("distort.bulgeFace") ? "distort.bulge" : "distort.pinch", source, "p_center", new float[]{face.midX(), face.midY()}, "side", face.side());
            case "distort.selfDisplace":
                return draw(id, source, "b", blur(source, 4 * unit, false));
            case "blur.gaussianFrame":
                return draw("copy", blur(source, number("radius") * unit, false));
            case "blur.box":
                return draw("copy", blur(source, number("radius") * unit, true));
            case "blur.gaussianFace":
                return face == null ? source : region(source, number("radius"), new float[]{face.x, face.y, face.w, face.h});
            case "blur.pixelFace":
                return face == null ? source : draw(id, source, "area", area(new float[]{face.x, face.y, face.w, face.h}, 0.95f));
            case "blur.disc":
                return draw(id, source, "p_ringAmount", 0f, "p_ringSize", 0f, "p_softness", 0f);
            case "blur.bokeh":
                return draw("blur.disc", source);
            case "blur.background":
                return personReady == 0 ? source : draw("person", source, "b", blur(source, number("radius") * unit, false), "m", personReady);
            case "sharp.unsharp":
                return draw(id, source, "b", blur(source, Math.max(0.6f, number("radius") * unit), false));
            case "face.bigEyes":
                return eyes(source, number("amount"));
            case "face.smallEyes":
                return eyes(source, -number("amount"));
            case "face.slimFace":
                return width(source, number("amount"));
            case "face.wideFace":
                return width(source, -number("amount"));
            case "face.longChin":
                return chin(source);
            case "face.bigNose":
                return bump(source, Face.NOSE, 0.5f, 0.5f, 0.3f, 1);
            case "face.bigMouth":
                return bump(source, Face.LIPS, 0.5f, 0.2f, 0.4f, 0.75f);
            case "face.skinSmooth":
                return smooth(source);
            case "face.skinTone":
                return face == null ? source : draw(id, source, "balance", Looks.balance(6500 - number("warmth") * 1200, 0), "roll", face.roll, "oval", new float[]{face.midX(), face.midY(), face.w * 0.5f, face.h * 0.58f});
            case "face.lipstick":
                return lipstick(source);
            case "face.swapImage":
                return swap(effect, source);
            case "face.sticker":
                return sticker(effect, source, Face.anchor(effect.anchor("face"), face, width, height), false);
            case "overlay.userImage":
                return sticker(effect, source, Face.anchor(effect.anchor("fullFrame"), face, width, height), flag("fill"));
            case "overlay.emoji":
                final float[] rect = Face.anchor(effect.anchor("face"), face, width, height);
                return rect == null ? source : emoji(source, text("emoji"), rect, number("scale"));
            case "overlay.colorFill":
                final float[] fill = color("color");
                fill[3] = 1;
                return draw("layer", source, "solid", fill, "opacity", number("opacity"), "mode", blend());
            default:
                return draw(id, source);
        }
    }

    private Target legacy(Effect effect, Target source) {
        final float intensity = effect.intensity == null ? 0.5f : (float) Math.max(0, Math.min(1, effect.intensity));
        final String anchor = effect.anchor("face");
        final float[] rect = Face.anchor(anchor, face, width, height);
        switch (effect.type) {
            case "blur":
                if (anchor.equals("fullFrame")) {
                    return draw("copy", blur(source, (intensity * 50 + 8) * unit, false));
                }
                return rect == null ? source : region(source, intensity * 50 + 8, rect);
            case "pixelate":
                if (anchor.equals("fullFrame")) {
                    return draw("art.pixelate", source, "p_center", new float[]{width / 2f, height / 2f}, "p_scale", intensity * 40 + 10);
                }
                return rect == null ? source : draw("blur.pixelFace", source, "p_scale", intensity * 40 + 10, "area", area(rect, 0.95f));
            case "sticker2d":
                final Image sticker = image(effect.asset);
                if (sticker == null || rect == null) {
                    return source;
                }
                final double[] offset = effect.offset == null || effect.offset.length < 2 ? new double[2] : effect.offset;
                final float factor = Math.max(rect[2], rect[3]) * (effect.scale == null ? 1 : effect.scale.floatValue()) / sticker.height;
                return place(source, sticker, rect[0] + rect[2] / 2 + (float) offset[0] * rect[2], rect[1] + rect[3] / 2 + (float) offset[1] * rect[3], factor, anchor.equals("fullFrame") || face == null ? 0 : face.roll, 1, 0);
            case "colorFilter":
                return preset(effect.preset == null ? "noir" : effect.preset, source);
            case "backgroundReplace":
                return background(effect, source, intensity);
            case "glitchRGB":
                return split(source, intensity * 12 + 2, 0);
            case "faceDistort":
                if (face == null) {
                    return source;
                }
                final float[] center = {face.midX(), face.midY()};
                final String kind = "pinch".equals(effect.distortKind) ? "distort.pinch" : "twirl".equals(effect.distortKind) ? "distort.twirl" : "distort.bulge";
                return draw(kind, source, "p_center", center, "p_radius", 0.6f, "side", face.side(), "p_scale", intensity, "p_angle", (float) Math.PI * intensity);
            case "emojiHead":
                return rect == null ? source : emoji(source, effect.emoji, rect, 1);
            default:
                return source;
        }
    }

    private Target preset(String name, Target source) {
        switch (name) {
            case "sepia":
                return draw("preset", source, "kind", 0f);
            case "chrome":
                return draw("preset", source, "kind", 2f);
            case "fade":
                return draw("preset", source, "kind", 3f);
            case "warm":
                return draw("preset", source, "kind", 4f);
            case "cold":
                return draw("preset", source, "kind", 5f);
            case "vhs":
                return split(draw("preset", source, "kind", 1f), 4, 0);
            default:
                return draw("preset", source, "kind", 1f);
        }
    }

    private Target background(Effect effect, Target source, float intensity) {
        if (personReady == 0) {
            return source;
        }
        Target behind = null;
        final String mode = effect.backgroundMode == null ? "blur" : effect.backgroundMode;
        if (mode.equals("color")) {
            behind = draw("solid", source, "p_color", color(Effect.color(effect.backgroundColor, Color.BLACK)));
        } else if (mode.equals("image") || mode.equals("gif")) {
            final Image image = image(effect.backgroundAsset);
            if (image == null) {
                return source;
            }
            behind = place(source, image, width / 2f, height / 2f, Math.max(width / (float) image.width, height / (float) image.height), 0, 1, 0);
        } else {
            behind = blur(source, (intensity * 30 + 6) * unit, false);
        }
        return draw("person", source, "b", behind, "m", personReady);
    }

    private Target film(Looks.Look look, Target source, float intensity, int extra) {
        return draw("film", source, "l_exposure", (float) Math.pow(2, look.exposure), "l_contrast", look.contrast, "l_saturation", look.saturation, "l_split", look.split, "p_intensity", intensity,
                "l_lift", look.lift, "l_gamma", look.gamma, "l_gain", look.gain, "l_shadow", look.shadow, "l_high", look.high,
                "l_mixR", new float[]{look.mix[0], look.mix[1], look.mix[2]}, "l_mixG", new float[]{look.mix[3], look.mix[4], look.mix[5]}, "l_mixB", new float[]{look.mix[6], look.mix[7], look.mix[8]}, "extra", (float) extra);
    }

    private Target split(Target source, float offset, float angle) {
        return draw("retro.rgbSplit", source, "p_offset", offset, "p_angle", angle);
    }

    private static float[] area(float[] rect, float inner) {
        final float radius = (float) Math.hypot(rect[2], rect[3]) / 2 * inner;
        return new float[]{rect[0] + rect[2] / 2, rect[1] + rect[3] / 2, radius, radius + Math.max(rect[2], rect[3]) * 0.18f};
    }

    private Target region(Target source, float radius, float[] rect) {
        return draw("region", source, "b", blur(source, radius * unit, false), "area", area(rect, 1));
    }

    private Target eyes(Target source, float amount) {
        if (face == null || Math.abs(amount) < 0.001f) {
            return source;
        }
        final float radius = Math.max(6, face.eyeDistance() * number("radius") * 0.5f);
        return warp(source, face.center(Face.LEFT_EYE), face.center(Face.RIGHT_EYE), radius, amount, false);
    }

    private Target width(Target source, float amount) {
        if (face == null || Math.abs(amount) < 0.001f) {
            return source;
        }
        float[] left = {face.x, face.midY() - face.h * 0.1f};
        float[] right = {face.x + face.w, face.midY() - face.h * 0.1f};
        final float[] oval = face.part(Face.OVAL);
        for (int i = 0; oval != null && i < oval.length; i += 2) {
            if (i == 0 || oval[i] < left[0]) {
                left = new float[]{oval[i], oval[i + 1]};
            }
            if (i == 0 || oval[i] > right[0]) {
                right = new float[]{oval[i], oval[i + 1]};
            }
        }
        return warp(source, left, right, Math.max(8, face.w * 0.42f), amount > 0 ? amount : -amount * 0.6f, amount > 0);
    }

    private Target bump(Target source, int part, float x, float y, float share, float factor) {
        if (face == null) {
            return source;
        }
        final float[] center = face.center(part);
        final float[] bounds = Face.bounds(face.part(part));
        final float radius = Math.max(6, (bounds == null ? face.w * share : bounds[2]) * factor * number("radius"));
        return warp(source, center == null ? new float[]{face.x + face.w * x, face.y + face.h * y} : center, null, radius, number("amount"), false);
    }

    private Target warp(Target source, float[] first, float[] second, float radius, float amount, boolean squeeze) {
        if (first == null) {
            return source;
        }
        return draw("warp", source, "one", new float[]{first[0], first[1], radius, amount}, "two", second == null ? new float[4] : new float[]{second[0], second[1], radius, amount}, "squeeze", squeeze ? 1f : 0f);
    }

    private Target chin(Target source) {
        if (face == null) {
            return source;
        }
        final float[] point = face.chin();
        return draw("face.longChin", source, "chin", point == null ? new float[]{face.midX(), face.y} : point, "roll", face.roll, "reach", face.h * number("radius") * 0.5f);
    }

    private Target smooth(Target source) {
        if (face == null || number("amount") < 0.001f) {
            return source;
        }
        final float[] eyes = new float[4];
        final float[] lips = new float[4];
        float eye = 0;
        if (flag("keepDetail")) {
            final float[] left = face.center(Face.LEFT_EYE);
            final float[] right = face.center(Face.RIGHT_EYE);
            if (left != null && right != null) {
                eye = face.eyeDistance() * 0.3f;
                System.arraycopy(left, 0, eyes, 0, 2);
                System.arraycopy(right, 0, eyes, 2, 2);
            }
            final float[] bounds = Face.bounds(face.part(Face.LIPS));
            if (bounds != null) {
                lips[0] = bounds[0] + bounds[2] / 2;
                lips[1] = bounds[1] + bounds[3] / 2;
                lips[2] = bounds[2] * 0.75f;
                lips[3] = bounds[3] * 0.9f;
            }
        }
        return draw("face.skinSmooth", source, "b", blur(source, Math.max(1.5f, face.w * 0.02f), false), "roll", face.roll, "oval", new float[]{face.midX(), face.midY(), face.w * 0.525f, face.h * 0.609f}, "eyes", eyes, "eye", eye, "lips", lips);
    }

    private Target lipstick(Target source) {
        final float[] lips = face == null ? null : face.part(Face.LIPS);
        final float[] bounds = Face.bounds(lips);
        if (bounds == null || bounds[2] < 2 || bounds[3] < 2) {
            return source;
        }
        final float[] box = {bounds[0] - bounds[2] * 0.2f, bounds[1] - bounds[3] * 0.5f, bounds[2] * 1.4f, bounds[3] * 2};
        final int side = 128;
        final Bitmap bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.BLACK);
        final Path path = new Path();
        for (int i = 0; i < lips.length; i += 2) {
            final float px = (lips[i] - box[0]) / box[2] * side;
            final float py = side - (lips[i + 1] - box[1]) / box[3] * side;
            if (i == 0) {
                path.moveTo(px, py);
            } else {
                path.lineTo(px, py);
            }
        }
        path.close();
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setMaskFilter(new BlurMaskFilter(6, BlurMaskFilter.Blur.NORMAL));
        new Canvas(bitmap).drawPath(path, paint);
        final Image image = upload("\nlips", bitmap);
        bitmap.recycle();
        return draw("face.lipstick", source, "i", image.texture, "box", box);
    }

    private Target swap(Effect effect, Target source) {
        final Image photo = image(effect.asset);
        if (photo == null || face == null) {
            return source;
        }
        final float w = (face.parts != null ? face.eyeDistance() * 2.35f : face.w) * number("scale");
        final float h = w * photo.height / photo.width;
        float x = face.midX();
        float y = face.midY();
        final float[] left = face.center(Face.LEFT_EYE);
        final float[] right = face.center(Face.RIGHT_EYE);
        if (left != null && right != null) {
            x = (left[0] + right[0]) / 2;
            y = (left[1] + right[1]) / 2 - h * 0.1f;
        }
        x += number("offsetX") * w;
        y += number("offsetY") * h;
        final float roll = flag("followRoll") ? face.roll : 0;
        final float match = number("colorMatch");
        final Object[] placed = matrix(photo, x, y, w / photo.width, roll);
        return draw("layer", source, "i", photo.texture, "placeX", placed[0], "placeY", placed[1], "solid", new float[]{0, 0, 0, -1}, "opacity", number("opacity"), "mode", blend(),
                "oval", new float[]{x, y, w * 0.46f, h * 0.52f}, "ovalRoll", roll, "feather", Math.max(0.02f, Math.min(0.9f, number("feather"))), "colorMatch", match, "b", match > 0.01f ? blur(source, Math.max(4, face.w * 0.25f), false) : source);
    }

    private Target sticker(Effect effect, Target source, float[] rect, boolean fill) {
        final Image image = image(effect.asset);
        if (image == null || rect == null) {
            return source;
        }
        final float scale = number("scale");
        final float factor = fill ? Math.max(rect[2] / image.width, rect[3] / image.height) * scale : Math.max(rect[2], rect[3]) * scale / image.height;
        final float rotation = number("rotation") + (flag("rotateWithHead") && face != null ? face.roll : 0);
        return place(source, image, rect[0] + rect[2] / 2 + number("offsetX") * rect[2], rect[1] + rect[3] / 2 + number("offsetY") * rect[3], factor, rotation, number("opacity"), blend());
    }

    private Target emoji(Target source, String text, float[] rect, float scale) {
        final String glyph = text == null || text.isEmpty() ? "🙂" : text;
        final Image image = emojiImage(glyph);
        return place(source, image, rect[0] + rect[2] / 2, rect[1] + rect[3] / 2, Math.max(rect[2], rect[3]) * scale * 1.2f / image.width, 0, 1, 0);
    }

    private Target watermark(WatermarkImage mark, Target source) {
        final String key = "\nwatermark" + mark.key;
        Image image = images.get(key);
        if (image == null) {
            image = upload(key, mark.bitmap(width, height));
        }
        return place(source, image, width / 2f, height / 2f, width / (float) image.width, 0, 1, 0);
    }

    private float blend() {
        return Math.max(0, Effect.BLENDS.indexOf(text("blendMode")));
    }

    private Target place(Target source, Image image, float x, float y, float factor, float rotation, float opacity, float mode) {
        final Object[] placed = matrix(image, x, y, factor, rotation);
        if (mode < 0.5f) {
            return draw("stamp", source, "i", image.texture, "placeX", placed[0], "placeY", placed[1], "opacity", opacity);
        }
        return draw("layer", source, "i", image.texture, "placeX", placed[0], "placeY", placed[1], "solid", new float[]{0, 0, 0, -1}, "opacity", opacity, "mode", mode);
    }

    private static Object[] matrix(Image image, float x, float y, float factor, float rotation) {
        final float cos = (float) Math.cos(rotation);
        final float sin = (float) Math.sin(rotation);
        final float kx = 1 / Math.max(0.0001f, factor * image.width);
        final float ky = 1 / Math.max(0.0001f, factor * image.height);
        return new Object[]{
                new float[]{cos * kx, sin * kx, 0.5f - (cos * x + sin * y) * kx},
                new float[]{sin * ky, -cos * ky, 0.5f + (cos * y - sin * x) * ky}
        };
    }

    private Target blur(Target source, float sigma, boolean box) {
        Target image = source;
        final float limit = box ? 10 : 3.6f;
        while (sigma > limit && Math.min(image.width, image.height) > 32) {
            final int w = Math.max(16, image.width / 2);
            final int h = Math.max(16, image.height / 2);
            image = drawTo("shrink", image, w, h, "cell", new float[]{1f / w, 1f / h});
            sigma /= 2;
        }
        sigma = Math.max(0.3f, Math.min(sigma, box ? 12 : 4));
        final float flat = box ? 1 : 0;
        final Target across = drawTo("gauss", image, image.width, image.height, "cell", new float[]{1f / image.width, 0}, "sigma", sigma, "flat_", flat);
        return drawTo("gauss", across, image.width, image.height, "cell", new float[]{0, 1f / image.height}, "sigma", sigma, "flat_", flat);
    }

    private Target draw(String name, Target source, Object... values) {
        return drawTo(name, source, width, height, values);
    }

    private Target drawTo(String name, Target source, int w, int h, Object... values) {
        final Program program = program(name);
        if (program == null) {
            return source;
        }
        final Target target = take(w, h);
        start(program, source.texture, target.buffer, w, h);
        if (filter != null) {
            for (Filter.Param param : filter.params) {
                setParam(program, param);
            }
        }
        int unit = 1;
        for (int i = 0; i < values.length; i += 2) {
            final int location = program.at((String) values[i]);
            final Object value = values[i + 1];
            if (location < 0) {
                continue;
            }
            if (value instanceof Float) {
                GLES20.glUniform1f(location, (Float) value);
            } else if (value instanceof float[]) {
                vector(location, (float[]) value, values[i].equals("l_shadow") || values[i].equals("l_high") ? 3 : ((float[]) value).length);
            } else {
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit);
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, value instanceof Target ? ((Target) value).texture : (Integer) value);
                GLES20.glUniform1i(location, unit++);
            }
        }
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        return target;
    }

    private void setParam(Program program, Filter.Param param) {
        final int location = program.at("p_" + param.id);
        if (location < 0) {
            return;
        }
        switch (param.kind) {
            case "slider":
            case "toggle":
                GLES20.glUniform1f(location, number(param.id));
                break;
            case "color":
                vector(location, color(param.id), 4);
                break;
            case "point":
                final Object point = value(param.id);
                final double[] position = point instanceof double[] && ((double[]) point).length == 2 ? (double[]) point : new double[]{0.5, 0.5};
                GLES20.glUniform2f(location, (float) position[0] * width, (float) position[1] * height);
                break;
            case "curve5":
            case "curveRGB":
                final double[] def = (double[]) param.def;
                final Object raw = value(param.id);
                final double[] curve = raw instanceof double[] && ((double[]) raw).length == def.length ? (double[]) raw : def;
                final float[] numbers = new float[curve.length];
                for (int i = 0; i < numbers.length; i++) {
                    numbers[i] = (float) Math.max(0, Math.min(1, curve[i]));
                }
                GLES20.glUniform1fv(location, numbers.length, numbers, 0);
                break;
        }
    }

    private static void vector(int location, float[] value, int size) {
        if (size == 2) {
            GLES20.glUniform2fv(location, 1, value, 0);
        } else if (size == 3) {
            GLES20.glUniform3fv(location, 1, value, 0);
        } else {
            GLES20.glUniform4fv(location, 1, value, 0);
        }
    }

    private void start(Program program, int texture, int framebuffer, int w, int h) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer);
        GLES20.glViewport(0, 0, w, h);
        GLES20.glUseProgram(program.id);
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, quad);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture);
        GLES20.glUniform1i(program.at("s"), 0);
        GLES20.glUniform2f(program.at("frame"), width, height);
        GLES20.glUniform1f(program.at("u"), unit);
        GLES20.glUniform1f(program.at("clock"), (float) (time % 600));
        GLES20.glUniform1f(program.at("side"), shortSide());
        GLES20.glUniform1i(program.at("b"), 1);
        GLES20.glUniform1i(program.at("m"), 2);
        GLES20.glUniform1i(program.at("i"), 3);
        GLES20.glUniform4f(program.at("oval"), 0, 0, 0, 0);
        GLES20.glUniform1f(program.at("colorMatch"), 0);
        GLES20.glUniform1f(program.at("extra"), 0);
    }

    private Program program(String name) {
        Program program = programs.get(name);
        if (program != null || broken.contains(name)) {
            return program;
        }
        final String body = sections().get(name);
        final int id = body == null ? 0 : link(VERTEX, sections().get("common") + body + TAIL);
        if (id == 0) {
            broken.add(name);
            return null;
        }
        program = new Program();
        program.id = id;
        programs.put(name, program);
        return program;
    }

    static int link(String vertex, String fragment) {
        final int first = compile(GLES20.GL_VERTEX_SHADER, vertex);
        final int second = compile(GLES20.GL_FRAGMENT_SHADER, fragment);
        if (first == 0 || second == 0) {
            return 0;
        }
        final int id = GLES20.glCreateProgram();
        GLES20.glAttachShader(id, first);
        GLES20.glAttachShader(id, second);
        GLES20.glBindAttribLocation(id, 0, "p");
        GLES20.glLinkProgram(id);
        GLES20.glDeleteShader(first);
        GLES20.glDeleteShader(second);
        final int[] status = new int[1];
        GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, status, 0);
        if (status[0] == 0) {
            FileLog.e("PureGram shader: " + GLES20.glGetProgramInfoLog(id));
            GLES20.glDeleteProgram(id);
            return 0;
        }
        return id;
    }

    private static int compile(int type, String source) {
        final int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, source);
        GLES20.glCompileShader(shader);
        final int[] status = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0);
        if (status[0] == 0) {
            FileLog.e("PureGram shader: " + GLES20.glGetShaderInfoLog(shader));
            GLES20.glDeleteShader(shader);
            return 0;
        }
        return shader;
    }

    private Target take(int w, int h) {
        for (int i = 0; i < free.size(); i++) {
            final Target target = free.get(i);
            if (target.width == w && target.height == h) {
                free.remove(i);
                used.add(target);
                return target;
            }
        }
        final Target target = create(w, h);
        used.add(target);
        return target;
    }

    static Target create(int w, int h) {
        final Target target = new Target();
        target.width = w;
        target.height = h;
        target.texture = texture();
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        final int[] id = new int[1];
        GLES20.glGenFramebuffers(1, id, 0);
        target.buffer = id[0];
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.buffer);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, target.texture, 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        return target;
    }

    static void delete(Target target) {
        GLES20.glDeleteFramebuffers(1, new int[]{target.buffer}, 0);
        GLES20.glDeleteTextures(1, new int[]{target.texture}, 0);
    }

    static int texture() {
        final int[] id = new int[1];
        GLES20.glGenTextures(1, id, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0]);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        return id[0];
    }

    private Image upload(String key, Bitmap bitmap) {
        Image image = images.get(key);
        if (image == null) {
            image = new Image();
            image.texture = texture();
            images.put(key, image);
        }
        image.width = bitmap.getWidth();
        image.height = bitmap.getHeight();
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, image.texture);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
        return image;
    }

    private Image image(String name) {
        if (name == null || name.isEmpty() || mask.directory == null) {
            return null;
        }
        if (images.containsKey(name)) {
            return images.get(name);
        }
        final Bitmap bitmap = MaskStore.decode(new File(mask.directory, "assets/" + MaskStore.safeName(name)), 1280);
        if (bitmap == null) {
            images.put(name, null);
            return null;
        }
        final Image image = upload(name, bitmap);
        bitmap.recycle();
        return image;
    }

    private Image emojiImage(String text) {
        final String key = "\nemoji" + text;
        final Image ready = images.get(key);
        if (ready != null) {
            return ready;
        }
        final Bitmap bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(420);
        paint.setTextAlign(Paint.Align.CENTER);
        final Paint.FontMetrics metrics = paint.getFontMetrics();
        canvas.drawText(text, 256, 256 - (metrics.ascent + metrics.descent) / 2, paint);
        final Image image = upload(key, bitmap);
        bitmap.recycle();
        return image;
    }

    private void dropImages() {
        for (Image image : images.values()) {
            if (image != null) {
                GLES20.glDeleteTextures(1, new int[]{image.texture}, 0);
            }
        }
        images.clear();
    }
}
