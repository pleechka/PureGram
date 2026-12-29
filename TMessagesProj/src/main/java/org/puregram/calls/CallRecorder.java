package org.puregram.calls;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.voip.VideoCapturerDevice;
import org.webrtc.EglBase;
import org.webrtc.GlRectDrawer;
import org.webrtc.GlTextureFrameBuffer;
import org.webrtc.VideoFrame;
import org.webrtc.VideoFrameDrawer;
import org.webrtc.VideoSink;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;

final class CallRecorder {

    private static final int RATE = 48000;
    private static final int WIDTH = 720;
    private static final int HEIGHT = 1280;
    private static final int INSET_WIDTH = 180;
    private static final int INSET_HEIGHT = 320;
    private static final int INSET_MARGIN = 16;
    private static final long FRAME_NS = 1_000_000_000L / 24;
    private static final float[] IDENTITY = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

    private static final class Sample {
        final boolean video;
        final ByteBuffer data;
        final MediaCodec.BufferInfo info;

        Sample(boolean video, ByteBuffer source, MediaCodec.BufferInfo info) {
            this.video = video;
            data = ByteBuffer.allocate(info.size);
            source.position(info.offset);
            source.limit(info.offset + info.size);
            data.put(source);
            data.flip();
            this.info = new MediaCodec.BufferInfo();
            this.info.set(0, info.size, info.presentationTimeUs, info.flags);
        }
    }

    private final class Input implements VideoSink {
        private long last;

        @Override
        public void onFrame(VideoFrame frame) {
            synchronized (this) {
                final long now = System.nanoTime();
                if (now - last < FRAME_NS * 9 / 10) {
                    return;
                }
                last = now;
            }
            frame.retain();
            if (!handler.post(() -> take(this, frame))) {
                frame.release();
            }
        }
    }

    final VideoSink local = new Input();
    final VideoSink remote = new Input();

    private final int account;
    private final long peerId;
    private final String title;
    private final HandlerThread thread = new HandlerThread("PureCallRecorder");
    private final Handler handler;
    private boolean wantsVideo;

    private boolean video;
    private File file;
    private long date;
    private MediaMuxer muxer;
    private boolean muxing;
    private int audioTrack = -1;
    private int videoTrack = -1;
    private MediaCodec audio;
    private MediaCodec picture;
    private Surface surface;
    private long samples;
    private long started;
    private long lastFrame;
    private final ArrayList<Sample> pending = new ArrayList<>();
    private final short[] buffer = new short[RATE / 2];

    private EglBase egl;
    private GlRectDrawer drawer;
    private VideoFrameDrawer frames;
    private GlTextureFrameBuffer remoteImage;
    private GlTextureFrameBuffer localImage;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            drain(false);
            handler.postDelayed(this, 250);
        }
    };

    CallRecorder(int account, long peerId, String title) {
        this.account = account;
        this.peerId = peerId;
        this.title = title;
        thread.start();
        handler = new Handler(thread.getLooper());
    }

    void start(boolean withVideo) {
        wantsVideo = withVideo;
        handler.post(() -> {
            open(withVideo);
            handler.post(tick);
        });
    }

    boolean toVideo() {
        if (wantsVideo) {
            return false;
        }
        wantsVideo = true;
        handler.post(() -> {
            drain(false);
            close();
            open(true);
        });
        return true;
    }

    void finish() {
        handler.post(() -> {
            handler.removeCallbacks(tick);
            drain(true);
            close();
            CallAudio.nativeStopRecording();
            releaseGl();
            thread.quitSafely();
        });
    }

    private void open(boolean withVideo) {
        video = withVideo;
        samples = 0;
        lastFrame = 0;
        started = System.nanoTime();
        date = System.currentTimeMillis();
        audioTrack = -1;
        videoTrack = -1;
        muxing = false;
        pending.clear();
        try {
            file = Recordings.newFile(account, date, withVideo);
            muxer = new MediaMuxer(file.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            final MediaFormat sound = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 1);
            sound.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            sound.setInteger(MediaFormat.KEY_BIT_RATE, 64000);
            sound.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
            audio = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            audio.configure(sound, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            audio.start();
            if (withVideo) {
                final MediaFormat format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT);
                format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
                format.setInteger(MediaFormat.KEY_BIT_RATE, 1_500_000);
                format.setInteger(MediaFormat.KEY_FRAME_RATE, 24);
                format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
                picture = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
                picture.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                surface = picture.createInputSurface();
                picture.start();
                final EglBase shared = VideoCapturerDevice.getEglBase();
                egl = EglBase.create(shared == null ? null : shared.getEglBaseContext(), EglBase.CONFIG_RECORDABLE);
                egl.createSurface(surface);
                egl.makeCurrent();
                drawer = new GlRectDrawer();
                frames = new VideoFrameDrawer();
                compose();
            }
        } catch (Throwable e) {
            FileLog.e(e);
            abandon();
        }
    }

    private void take(Input input, VideoFrame frame) {
        try {
            if (egl == null || picture == null) {
                return;
            }
            GlTextureFrameBuffer image = input == remote ? remoteImage : localImage;
            if (image == null) {
                image = new GlTextureFrameBuffer(GLES20.GL_RGBA);
                if (input == remote) {
                    remoteImage = image;
                } else {
                    localImage = image;
                }
            }
            final int width = frame.getRotatedWidth();
            final int height = frame.getRotatedHeight();
            image.setSize(width, height);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, image.getFrameBufferId());
            frames.drawFrame(frame, drawer, null, 0, 0, width, height);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            if (input == remote || remoteImage == null) {
                compose();
            }
        } catch (Throwable e) {
            FileLog.e(e);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        } finally {
            frame.release();
        }
    }

    private void draw(GlTextureFrameBuffer image, int x, int y, int width, int height) {
        final float scale = Math.min(width / (float) image.getWidth(), height / (float) image.getHeight());
        final int w = Math.round(image.getWidth() * scale);
        final int h = Math.round(image.getHeight() * scale);
        drawer.drawRgb(image.getTextureId(), IDENTITY, w, h, x + (width - w) / 2, y + (height - h) / 2, w, h);
    }

    private void compose() {
        final long now = System.nanoTime();
        GLES20.glClearColor(0, 0, 0, 1);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        if (remoteImage != null) {
            draw(remoteImage, 0, 0, WIDTH, HEIGHT);
            if (localImage != null) {
                draw(localImage, WIDTH - INSET_MARGIN - INSET_WIDTH, HEIGHT - INSET_MARGIN - INSET_HEIGHT, INSET_WIDTH, INSET_HEIGHT);
            }
        } else if (localImage != null) {
            draw(localImage, 0, 0, WIDTH, HEIGHT);
        }
        egl.swapBuffers(now - started);
        lastFrame = now;
        drainCodec(picture, true, false);
    }

    private void drain(boolean last) {
        int count;
        do {
            count = CallAudio.nativeReadRecording(buffer, last);
            if (count > 0 && audio != null) {
                try {
                    encode(count);
                } catch (Throwable e) {
                    FileLog.e(e);
                    abandon();
                }
            }
        } while (count == buffer.length);
        if (picture != null && egl != null && System.nanoTime() - lastFrame > 1_000_000_000L) {
            try {
                compose();
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
    }

    private void encode(int count) {
        int offset = 0;
        int attempts = 0;
        while (offset < count) {
            final int index = audio.dequeueInputBuffer(20_000);
            if (index < 0) {
                drainCodec(audio, false, false);
                if (++attempts > 100) {
                    throw new IllegalStateException("audio encoder is stuck");
                }
                continue;
            }
            final ByteBuffer input = audio.getInputBuffer(index);
            input.clear();
            final int size = Math.min(input.remaining() / 2, count - offset);
            input.order(ByteOrder.nativeOrder()).asShortBuffer().put(buffer, offset, size);
            audio.queueInputBuffer(index, 0, size * 2, samples * 1_000_000L / RATE, 0);
            samples += size;
            offset += size;
            drainCodec(audio, false, false);
        }
    }

    private void drainCodec(MediaCodec codec, boolean isVideo, boolean toEnd) {
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        int empty = 0;
        while (true) {
            final int index = codec.dequeueOutputBuffer(info, toEnd ? 20_000 : 0);
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!toEnd || ++empty > 50) {
                    return;
                }
            } else if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                final int track = muxer.addTrack(codec.getOutputFormat());
                if (isVideo) {
                    videoTrack = track;
                } else {
                    audioTrack = track;
                }
                if (audioTrack >= 0 && (!video || videoTrack >= 0)) {
                    muxer.start();
                    muxing = true;
                    for (Sample sample : pending) {
                        muxer.writeSampleData(sample.video ? videoTrack : audioTrack, sample.data, sample.info);
                    }
                    pending.clear();
                }
            } else if (index >= 0) {
                final ByteBuffer data = codec.getOutputBuffer(index);
                if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    if (muxing) {
                        data.position(info.offset);
                        data.limit(info.offset + info.size);
                        muxer.writeSampleData(isVideo ? videoTrack : audioTrack, data, info);
                    } else {
                        pending.add(new Sample(isVideo, data, info));
                    }
                }
                codec.releaseOutputBuffer(index, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    return;
                }
            }
        }
    }

    private void close() {
        if (muxer == null) {
            return;
        }
        final long duration = samples * 1000 / RATE;
        boolean saved = false;
        try {
            final int index = audio.dequeueInputBuffer(500_000);
            if (index >= 0) {
                audio.queueInputBuffer(index, 0, 0, samples * 1_000_000L / RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                drainCodec(audio, false, true);
            }
            if (picture != null) {
                picture.signalEndOfInputStream();
                drainCodec(picture, true, true);
            }
            if (muxing) {
                muxer.stop();
                saved = true;
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        final File result = file;
        release();
        if (saved && duration >= 500) {
            Recordings.add(account, result, date, peerId, title, video, duration);
        } else {
            result.delete();
        }
    }

    private void abandon() {
        final File result = file;
        release();
        if (result != null) {
            result.delete();
        }
    }

    private void release() {
        for (MediaCodec codec : new MediaCodec[]{audio, picture}) {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (Throwable ignore) {
                }
                codec.release();
            }
        }
        audio = null;
        picture = null;
        releaseGl();
        if (surface != null) {
            surface.release();
            surface = null;
        }
        if (muxer != null) {
            try {
                muxer.release();
            } catch (Throwable e) {
                FileLog.e(e);
            }
            muxer = null;
        }
        file = null;
        pending.clear();
    }

    private void releaseGl() {
        if (egl == null) {
            return;
        }
        try {
            if (frames != null) {
                frames.release();
            }
            if (drawer != null) {
                drawer.release();
            }
            if (remoteImage != null) {
                remoteImage.release();
            }
            if (localImage != null) {
                localImage.release();
            }
            egl.release();
        } catch (Throwable e) {
            FileLog.e(e);
        }
        egl = null;
        frames = null;
        drawer = null;
        remoteImage = null;
        localImage = null;
    }
}
