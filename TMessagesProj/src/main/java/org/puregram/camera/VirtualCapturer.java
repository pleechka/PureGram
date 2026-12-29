package org.puregram.camera;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Movie;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.ExifInterface;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.SystemClock;
import android.view.Surface;

import org.puregram.core.Files;
import org.telegram.messenger.FileLog;
import org.webrtc.CameraVideoCapturer;
import org.webrtc.CapturerObserver;
import org.webrtc.SurfaceTextureHelper;

public final class VirtualCapturer implements CameraVideoCapturer {

    private static final int SIDE = 1280;

    private final VirtualCamera.Item item;
    private final CameraEventsHandler events;
    private final Runnable frame = this::drawFrame;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private SurfaceTextureHelper helper;
    private CapturerObserver observer;
    private Handler handler;
    private Surface surface;
    private MediaPlayer player;
    private Bitmap picture;
    private Movie movie;
    private int width = 720;
    private int height = 1280;
    private boolean front = true;
    private static volatile boolean showing;
    private volatile boolean capturing;
    private boolean reported;

    private VirtualCapturer(VirtualCamera.Item item, CameraEventsHandler events, boolean front) {
        this.item = item;
        this.events = events;
        this.front = front;
    }

    public static VirtualCapturer create(CameraEventsHandler events, boolean front) {
        final VirtualCamera.Item item = VirtualCamera.selected();
        return item == null ? null : new VirtualCapturer(item, events, front);
    }

    public static boolean isShowing() {
        return showing;
    }

    @Override
    public void initialize(SurfaceTextureHelper helper, Context context, CapturerObserver observer) {
        this.helper = helper;
        this.observer = observer;
        handler = helper.getHandler();
    }

    @Override
    public void startCapture(int width, int height, int framerate) {
        handler.post(() -> {
            if (capturing) {
                return;
            }
            capturing = showing = true;
            helper.startListening(frame -> {
                if (!capturing) {
                    return;
                }
                if (!reported) {
                    reported = true;
                    events.onFirstFrameAvailable();
                }
                observer.onFrameCaptured(frame);
            });
            surface = new Surface(helper.getSurfaceTexture());
            try {
                open();
                observer.onCapturerStarted(true);
            } catch (Throwable e) {
                FileLog.e(e);
                observer.onCapturerStarted(false);
            }
        });
    }

    private void size(int width, int height) {
        final float factor = Math.min(1, SIDE / (float) Math.max(width, height));
        this.width = Math.max(16, Math.round(width * factor) & ~3);
        this.height = Math.max(16, Math.round(height * factor) & ~3);
        helper.setTextureSize(this.width, this.height);
    }

    private void open() throws Exception {
        if (item.kind.equals("video")) {
            size(width, height);
            player = new MediaPlayer();
            player.setDataSource(item.file.getPath());
            player.setSurface(surface);
            player.setVolume(0, 0);
            player.setLooping(CameraSettings.virtualLoop.get());
            player.setOnVideoSizeChangedListener((p, w, h) -> handler.post(() -> {
                if (capturing && w > 0 && h > 0) {
                    width = w;
                    height = h;
                    helper.setTextureSize(w, h);
                }
            }));
            player.prepare();
            player.start();
            return;
        }
        if (item.kind.equals("gif")) {
            final byte[] data = Files.read(item.file);
            movie = data == null ? null : Movie.decodeByteArray(data, 0, data.length);
            if (movie != null && movie.width() > 0 && movie.duration() > 0) {
                size(movie.width(), movie.height());
                drawFrame();
                return;
            }
            movie = null;
        }
        picture = MaskStore.decode(item.file, SIDE);
        if (picture == null) {
            throw new IllegalStateException("Virtual camera picture is unreadable");
        }
        final int orientation = new ExifInterface(item.file.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
        final int degrees = orientation == 6 ? 90 : orientation == 3 ? 180 : orientation == 8 ? 270 : 0;
        if (degrees != 0) {
            final android.graphics.Matrix matrix = new android.graphics.Matrix();
            matrix.setRotate(degrees);
            picture = Bitmap.createBitmap(picture, 0, 0, picture.getWidth(), picture.getHeight(), matrix, true);
        }
        size(picture.getWidth(), picture.getHeight());
        drawFrame();
    }

    private void drawFrame() {
        if (!capturing) {
            return;
        }
        handler.postDelayed(frame, movie == null ? 100 : 50);
        Canvas canvas = null;
        try {
            canvas = surface.lockCanvas(null);
            canvas.drawColor(Color.BLACK);
            if (movie != null) {
                movie.setTime((int) (SystemClock.uptimeMillis() % movie.duration()));
                canvas.save();
                canvas.scale(canvas.getWidth() / (float) movie.width(), canvas.getHeight() / (float) movie.height());
                movie.draw(canvas, 0, 0);
                canvas.restore();
            } else {
                canvas.drawBitmap(picture, null, new Rect(0, 0, canvas.getWidth(), canvas.getHeight()), paint);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        } finally {
            if (canvas != null) {
                surface.unlockCanvasAndPost(canvas);
            }
        }
    }

    @Override
    public void stopCapture() {
        final boolean active = capturing;
        org.webrtc.ThreadUtils.invokeAtFrontUninterruptibly(handler, () -> {
            if (!capturing) {
                return;
            }
            capturing = showing = false;
            handler.removeCallbacks(frame);
            if (player != null) {
                player.release();
                player = null;
            }
            helper.stopListening();
            if (surface != null) {
                surface.release();
                surface = null;
            }
            picture = null;
            movie = null;
        });
        if (active) {
            observer.onCapturerStopped();
        }
    }

    @Override
    public void changeCaptureFormat(int width, int height, int framerate) {
    }

    @Override
    public boolean isCapturing() {
        return capturing;
    }

    @Override
    public void dispose() {
        stopCapture();
    }

    @Override
    public boolean isScreencast() {
        return false;
    }

    @Override
    public void switchCamera(CameraSwitchHandler handler) {
        front = !front;
        handler.onCameraSwitchDone(front);
    }

    @Override
    public void switchCamera(CameraSwitchHandler handler, String cameraName) {
        switchCamera(handler);
    }
}
