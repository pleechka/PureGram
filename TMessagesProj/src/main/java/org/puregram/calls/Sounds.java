package org.puregram.calls;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;
import org.puregram.core.Files;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.UUID;

final class Sounds {

    static final int RATE = 48000;
    private static final int MAX_SAMPLES = RATE * 60;

    static final class Item {
        String id;
        String title;
        File file;

        long duration() {
            return file.length() / 2 * 1000 / RATE;
        }
    }

    private Sounds() {
    }

    private static File directory() {
        return Files.directory("sounds");
    }

    private static File index() {
        return new File(directory(), "index.json");
    }

    static synchronized ArrayList<Item> all() {
        final ArrayList<Item> result = new ArrayList<>();
        final JSONArray array = Files.readArray(index());
        for (int i = 0; i < array.length(); i++) {
            final JSONObject object = array.optJSONObject(i);
            if (object == null) {
                continue;
            }
            final Item item = new Item();
            item.id = object.optString("id");
            item.title = object.optString("title");
            item.file = new File(directory(), new File(item.id).getName() + ".pcm");
            if (item.file.exists()) {
                result.add(item);
            }
        }
        return result;
    }

    private static synchronized void save(ArrayList<Item> items) {
        final JSONArray array = new JSONArray();
        for (Item item : items) {
            try {
                array.put(new JSONObject().put("id", item.id).put("title", item.title));
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
        Files.write(index(), array.toString());
    }

    static synchronized void rename(Item item, String title) {
        final ArrayList<Item> items = all();
        for (Item other : items) {
            if (other.id.equals(item.id)) {
                other.title = title;
            }
        }
        save(items);
    }

    static synchronized void delete(Item item) {
        final ArrayList<Item> left = new ArrayList<>();
        for (Item other : all()) {
            if (!other.id.equals(item.id)) {
                left.add(other);
            }
        }
        save(left);
        item.file.delete();
    }

    static short[] load(Item item) {
        final byte[] data = Files.read(item.file);
        if (data == null || data.length < 2) {
            return null;
        }
        final short[] result = new short[data.length / 2];
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(result);
        return result;
    }

    static boolean add(Uri uri, String title) {
        final short[] samples;
        try {
            samples = decode(uri);
        } catch (Throwable e) {
            FileLog.e(e);
            return false;
        }
        if (samples == null || samples.length < RATE / 20) {
            return false;
        }
        final ByteBuffer data = ByteBuffer.allocate(samples.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        data.asShortBuffer().put(samples);
        final Item item = new Item();
        item.id = UUID.randomUUID().toString();
        item.title = title;
        item.file = new File(directory(), item.id + ".pcm");
        if (!Files.write(item.file, data.array())) {
            return false;
        }
        synchronized (Sounds.class) {
            final ArrayList<Item> items = all();
            items.add(item);
            save(items);
        }
        return true;
    }

    private static final class Collector {
        short[] samples = new short[RATE * 4];
        int count;
        private double phase;
        private float previous;

        boolean add(float value, int rate) {
            final double step = (double) rate / RATE;
            while (phase < 1) {
                if (count == MAX_SAMPLES) {
                    return false;
                }
                if (count == samples.length) {
                    samples = java.util.Arrays.copyOf(samples, Math.min(MAX_SAMPLES, samples.length * 2));
                }
                final float sample = previous + (value - previous) * (float) phase;
                samples[count++] = (short) (Math.max(-1, Math.min(1, sample)) * 32767);
                phase += step;
            }
            phase -= 1;
            previous = value;
            return true;
        }
    }

    static short[] decode(Uri uri) throws Exception {
        final MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(ApplicationLoader.applicationContext, uri, null);
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                final MediaFormat track = extractor.getTrackFormat(i);
                final String mime = track.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    extractor.selectTrack(i);
                    format = track;
                    break;
                }
            }
            if (format == null) {
                return null;
            }
            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();
            final Collector collector = new Collector();
            final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            boolean floats = false;
            boolean inputEnded = false;
            int idle = 0;
            while (true) {
                if (!inputEnded) {
                    final int index = codec.dequeueInputBuffer(10_000);
                    if (index >= 0) {
                        final int size = extractor.readSampleData(codec.getInputBuffer(index), 0);
                        if (size < 0) {
                            codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputEnded = true;
                        } else {
                            codec.queueInputBuffer(index, 0, size, extractor.getSampleTime(), 0);
                            extractor.advance();
                        }
                    }
                }
                final int index = codec.dequeueOutputBuffer(info, 10_000);
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    final MediaFormat output = codec.getOutputFormat();
                    rate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    channels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    floats = output.containsKey(MediaFormat.KEY_PCM_ENCODING) && output.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT;
                } else if (index >= 0) {
                    idle = 0;
                    final ByteBuffer data = codec.getOutputBuffer(index);
                    data.position(info.offset);
                    data.limit(info.offset + info.size);
                    data.order(ByteOrder.nativeOrder());
                    boolean more = true;
                    if (floats) {
                        final FloatBuffer values = data.asFloatBuffer();
                        while (more && values.remaining() >= channels) {
                            float sum = 0;
                            for (int c = 0; c < channels; c++) {
                                sum += values.get();
                            }
                            more = collector.add(sum / channels, rate);
                        }
                    } else {
                        final ShortBuffer values = data.asShortBuffer();
                        while (more && values.remaining() >= channels) {
                            float sum = 0;
                            for (int c = 0; c < channels; c++) {
                                sum += values.get();
                            }
                            more = collector.add(sum / channels / 32768f, rate);
                        }
                    }
                    codec.releaseOutputBuffer(index, false);
                    if (!more || (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break;
                    }
                } else if (inputEnded && ++idle > 200) {
                    break;
                }
            }
            return java.util.Arrays.copyOf(collector.samples, collector.count);
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (Exception ignore) {
                }
                codec.release();
            }
            extractor.release();
        }
    }
}
