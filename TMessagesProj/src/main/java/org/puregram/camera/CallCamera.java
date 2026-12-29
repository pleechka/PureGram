package org.puregram.camera;

import android.graphics.Matrix;
import android.opengl.GLES20;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.voip.VoIPService;
import org.webrtc.CapturerObserver;
import org.webrtc.RendererCommon;
import org.webrtc.SurfaceTextureHelper;
import org.webrtc.TextureBufferImpl;
import org.webrtc.ThreadUtils;
import org.webrtc.VideoFrame;
import org.webrtc.YuvConverter;

import java.util.ArrayList;
import java.util.List;

public final class CallCamera implements CapturerObserver {

    private static volatile boolean showing;

    private final CapturerObserver target;
    private final SurfaceTextureHelper helper;
    private final int account;
    private final List<MaskChain.Target> free = new ArrayList<>();
    private volatile boolean front;
    private MaskChain chain;
    private YuvConverter converter;
    private int session;

    public CallCamera(CapturerObserver target, SurfaceTextureHelper helper, boolean front) {
        this.target = target;
        this.helper = helper;
        this.front = front;
        final VoIPService service = VoIPService.getSharedInstance();
        account = service == null ? Masks.account() : service.getAccount();
    }

    public void setFront(boolean front) {
        this.front = front;
    }

    public static boolean isShowing() {
        return showing;
    }

    @Override
    public void onCapturerStarted(boolean success) {
        target.onCapturerStarted(success);
    }

    @Override
    public void onCapturerStopped() {
        try {
            ThreadUtils.invokeAtFrontUninterruptibly(helper.getHandler(), this::release);
        } catch (Throwable e) {
            FileLog.e(e);
        }
        target.onCapturerStopped();
    }

    private void release() {
        session++;
        showing = false;
        if (chain != null) {
            chain.release();
            chain = null;
        }
        if (converter != null) {
            converter.release();
            converter = null;
        }
        for (MaskChain.Target item : free) {
            MaskChain.delete(item);
        }
        free.clear();
    }

    @Override
    public void onFrameCaptured(VideoFrame frame) {
        final Mask mask = front ? Masks.current(account, true) : null;
        showing = mask != null;
        if (mask == null || !(frame.getBuffer() instanceof VideoFrame.TextureBuffer)) {
            if (mask == null || !Masks.isAnonymous(account)) {
                target.onFrameCaptured(frame);
            }
            return;
        }
        VideoFrame result = null;
        try {
            result = draw(mask, frame, (VideoFrame.TextureBuffer) frame.getBuffer());
        } catch (Throwable e) {
            FileLog.e(e);
        }
        if (result != null) {
            target.onFrameCaptured(result);
            result.release();
        } else if (!Masks.isAnonymous(account)) {
            target.onFrameCaptured(frame);
        }
    }

    private VideoFrame draw(Mask mask, VideoFrame frame, VideoFrame.TextureBuffer buffer) {
        if (chain == null) {
            chain = new MaskChain();
            converter = new YuvConverter();
        }
        final int rotation = frame.getRotation();
        final Matrix matrix = new Matrix();
        matrix.preTranslate(0.5f, 0.5f);
        matrix.preRotate(rotation);
        matrix.preTranslate(-0.5f, -0.5f);
        final Matrix full = new Matrix(buffer.getTransformMatrix());
        full.preConcat(matrix);
        final int width = buffer.getWidth();
        final int height = buffer.getHeight();
        final boolean turned = rotation % 180 != 0;
        chain.begin(turned ? height : width, turned ? width : height);
        chain.load(buffer.getTextureId(), buffer.getType() == VideoFrame.TextureBuffer.Type.OES, RendererCommon.convertMatrixFromAndroidGraphicsMatrix(full));
        final int texture = chain.render(mask, null, Masks.isAnonymous(account), frame.getTimestampNs() / 1e9);
        final MaskChain.Target output = take(width, height);
        chain.turn(texture, output.buffer, width, height, rotation);
        GLES20.glFinish();
        final int current = session;
        final TextureBufferImpl result = new TextureBufferImpl(width, height, VideoFrame.TextureBuffer.Type.RGB, output.texture, new Matrix(), helper.getHandler(), converter, () -> helper.getHandler().post(() -> {
            if (session == current && free.size() < 4) {
                free.add(output);
            } else {
                MaskChain.delete(output);
            }
        }));
        return new VideoFrame(result, rotation, frame.getTimestampNs());
    }

    private MaskChain.Target take(int width, int height) {
        while (!free.isEmpty()) {
            final MaskChain.Target item = free.remove(free.size() - 1);
            if (item.width == width && item.height == height) {
                return item;
            }
            MaskChain.delete(item);
        }
        return MaskChain.create(width, height);
    }
}
