package org.puregram.camera;

import static org.puregram.core.PureStrings.get;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.net.Uri;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.Matrix;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.Settings;
import android.util.Size;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.webrtc.EglBase;
import org.webrtc.GlRectDrawer;

import java.util.Collections;

final class MaskPreview extends FrameLayout implements TextureView.SurfaceTextureListener {

    interface Listener {
        void onStats(int fps, boolean simplified);
    }

    private static final int PERMISSION = 3471;
    private static final float[] IDENTITY = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    private static boolean wanted;
    private static boolean asked;
    private static HandlerThread last;

    private final TextureView view;
    private final TextView label;
    private final int height;
    private final Listener listener;
    private volatile Mask mask;
    private boolean resumed;
    private boolean drawn;
    private Renderer renderer;

    MaskPreview(Context context, int height, Listener listener) {
        super(context);
        this.height = height;
        this.listener = listener;
        view = new TextureView(context);
        view.setSurfaceTextureListener(this);
        view.setAlpha(0);
        addView(view, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        label = new TextView(context);
        label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        label.setTextColor(0xFFFFFFFF);
        label.setGravity(Gravity.CENTER);
        label.setPadding(dp(20), dp(11), dp(20), dp(11));
        label.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(21), 0x33FFFFFF, 0x59FFFFFF));
        label.setOnClickListener(v -> tap());
        addView(label, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 24, 0, 24, 0));
        setBackgroundColor(0xFF10131A);
        show(get("cameraMasks.preview.show"));
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(dp(height), MeasureSpec.EXACTLY));
    }

    void setMask(Mask value) {
        mask = value;
    }

    boolean isRunning() {
        return renderer != null && drawn;
    }

    Bitmap snapshot() {
        return isRunning() && view.getWidth() > 0 ? view.getBitmap(400, Math.max(1, 400 * view.getHeight() / view.getWidth())) : null;
    }

    void resume() {
        resumed = true;
        start();
    }

    void pause() {
        resumed = false;
        stop(false);
    }

    private void show(String text) {
        label.setText(text);
        label.setVisibility(text == null ? GONE : VISIBLE);
    }

    private boolean allowed() {
        return getContext().checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void tap() {
        wanted = true;
        if (allowed()) {
            start();
            return;
        }
        final Activity activity = AndroidUtilities.findActivity(getContext());
        if (activity == null) {
            return;
        }
        show(get("cameraMasks.preview.cameraDenied"));
        if (asked && !activity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.getPackageName(), null)));
        } else {
            asked = true;
            activity.requestPermissions(new String[]{Manifest.permission.CAMERA}, PERMISSION);
        }
    }

    private void start() {
        if (renderer != null || !resumed || !wanted || !view.isAvailable() || view.getWidth() == 0 || !allowed()) {
            return;
        }
        drawn = false;
        show(null);
        final Renderer value = new Renderer(view.getSurfaceTexture(), view.getWidth(), view.getHeight());
        renderer = value;
        value.handler.post(value::open);
    }

    private boolean stop(boolean destroyed) {
        final Renderer value = renderer;
        if (value == null) {
            return true;
        }
        renderer = null;
        drawn = false;
        view.setAlpha(0);
        show(get("cameraMasks.preview.show"));
        value.stopping = true;
        value.handler.post(() -> value.close(destroyed));
        return false;
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
        start();
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
        stop(false);
        start();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
        return stop(true);
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture surface) {
        if (renderer != null && !drawn) {
            drawn = true;
            view.animate().alpha(1).setDuration(180).start();
        }
    }

    private final class Renderer {
        private final HandlerThread before = last;
        private final HandlerThread thread = new HandlerThread("MaskPreview");
        private final Handler handler;
        private final SurfaceTexture target;
        private final int width;
        private final int height;
        private final float[] crop = new float[16];
        private final float[] matrix = new float[16];
        private final float[] place = new float[16];
        private volatile boolean stopping;
        private EglBase egl;
        private MaskChain chain;
        private GlRectDrawer drawer;
        private int texture;
        private SurfaceTexture input;
        private Surface surface;
        private CameraDevice camera;
        private long reported;

        Renderer(SurfaceTexture target, int width, int height) {
            this.target = target;
            this.width = width;
            this.height = height;
            last = thread;
            thread.start();
            handler = new Handler(thread.getLooper());
        }

        @SuppressLint("MissingPermission")
        void open() {
            try {
                if (before != null) {
                    before.join(3000);
                }
                if (stopping) {
                    return;
                }
                egl = EglBase.create(null, EglBase.CONFIG_PLAIN);
                egl.createSurface(target);
                egl.makeCurrent();
                chain = new MaskChain();
                drawer = new GlRectDrawer();
                final int[] ids = new int[1];
                GLES20.glGenTextures(1, ids, 0);
                texture = ids[0];
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture);
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
                input = new SurfaceTexture(texture);

                final CameraManager manager = (CameraManager) getContext().getSystemService(Context.CAMERA_SERVICE);
                String id = null;
                for (String item : manager.getCameraIdList()) {
                    final Integer facing = manager.getCameraCharacteristics(item).get(CameraCharacteristics.LENS_FACING);
                    if (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT) {
                        id = item;
                        break;
                    }
                    id = id == null ? item : id;
                }
                if (id == null) {
                    fail(null);
                    return;
                }
                final CameraCharacteristics info = manager.getCameraCharacteristics(id);
                final Size size = size(info);
                final Integer orientation = info.get(CameraCharacteristics.SENSOR_ORIENTATION);
                frame(size, orientation == null ? 90 : orientation);
                input.setDefaultBufferSize(size.getWidth(), size.getHeight());
                input.setOnFrameAvailableListener(s -> draw(), handler);
                surface = new Surface(input);
                manager.openCamera(id, new CameraDevice.StateCallback() {
                    @Override
                    public void onOpened(CameraDevice device) {
                        if (egl == null || stopping) {
                            device.close();
                            return;
                        }
                        camera = device;
                        run(device);
                    }

                    @Override
                    public void onDisconnected(CameraDevice device) {
                        device.close();
                        fail(null);
                    }

                    @Override
                    public void onError(CameraDevice device, int error) {
                        device.close();
                        fail(null);
                    }
                }, handler);
            } catch (Throwable e) {
                fail(e);
            }
        }

        private Size size(CameraCharacteristics info) {
            final StreamConfigurationMap map = info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            final Size[] sizes = map == null ? null : map.getOutputSizes(SurfaceTexture.class);
            Size best = null;
            for (int i = 0; sizes != null && i < sizes.length; i++) {
                final Size size = sizes[i];
                if (Math.max(size.getWidth(), size.getHeight()) <= 1280 && (best == null || size.getWidth() * size.getHeight() > best.getWidth() * best.getHeight())) {
                    best = size;
                }
            }
            return best == null ? new Size(640, 480) : best;
        }

        private void frame(Size size, int orientation) {
            final int rotation = ((WindowManager) getContext().getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRotation();
            float ratio = size.getWidth() / (float) size.getHeight();
            if (orientation % 180 != 0 != (rotation % 2 != 0)) {
                ratio = 1 / ratio;
            }
            final float own = width / (float) height;
            Matrix.setIdentityM(crop, 0);
            Matrix.translateM(crop, 0, 0.5f, 0.5f, 0);
            Matrix.rotateM(crop, 0, -90 * rotation, 0, 0, 1);
            Matrix.scaleM(crop, 0, own > ratio ? 1 : own / ratio, own > ratio ? ratio / own : 1, 1);
            Matrix.translateM(crop, 0, -0.5f, -0.5f, 0);
        }

        private void run(CameraDevice device) {
            try {
                device.createCaptureSession(Collections.singletonList(surface), new CameraCaptureSession.StateCallback() {
                    @Override
                    public void onConfigured(CameraCaptureSession session) {
                        try {
                            final CaptureRequest.Builder builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                            builder.addTarget(surface);
                            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                            session.setRepeatingRequest(builder.build(), null, handler);
                        } catch (Throwable e) {
                            fail(e);
                        }
                    }

                    @Override
                    public void onConfigureFailed(CameraCaptureSession session) {
                        fail(null);
                    }
                }, handler);
            } catch (Throwable e) {
                fail(e);
            }
        }

        private void draw() {
            if (egl == null || stopping) {
                return;
            }
            try {
                input.updateTexImage();
                input.getTransformMatrix(matrix);
                Matrix.multiplyMM(place, 0, matrix, 0, crop, 0);
                final float factor = Math.min(1, 640f / Math.min(width, height));
                chain.begin(Math.max(16, Math.round(width * factor)), Math.max(16, Math.round(height * factor)));
                chain.load(texture, true, place);
                final long now = System.nanoTime();
                final int image = chain.render(mask, null, false, now / 1e9);
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
                GLES20.glDisable(GLES20.GL_BLEND);
                drawer.drawRgb(image, IDENTITY, width, height, 0, 0, width, height);
                egl.swapBuffers();
                if (now - reported > 1_000_000_000L) {
                    reported = now;
                    final int fps = chain.fps();
                    final boolean simplified = chain.simplified();
                    AndroidUtilities.runOnUIThread(() -> {
                        if (renderer == this) {
                            listener.onStats(fps, simplified);
                        }
                    });
                }
            } catch (Throwable e) {
                fail(e);
            }
        }

        private void fail(Throwable e) {
            if (e != null) {
                FileLog.e(e);
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (renderer == this) {
                    stop(false);
                    show(get("cameraMasks.preview.unavailable"));
                }
            });
        }

        void close(boolean destroyed) {
            try {
                if (camera != null) {
                    camera.close();
                    camera = null;
                }
                if (surface != null) {
                    surface.release();
                }
                if (input != null) {
                    input.setOnFrameAvailableListener(null);
                    input.release();
                }
                if (egl != null) {
                    if (chain != null) {
                        chain.release();
                    }
                    if (drawer != null) {
                        drawer.release();
                    }
                    GLES20.glDeleteTextures(1, new int[]{texture}, 0);
                    egl.release();
                    egl = null;
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
            if (destroyed) {
                target.release();
            }
            thread.quitSafely();
        }
    }
}
