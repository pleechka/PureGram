package org.puregram.voice;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

public final class Leveler {

    private static final float TARGET = 0.891f * 32768;
    private static final float SILENCE = 0.001f * 32768;
    private static final float MAXIMUM = 4;

    private float peak;
    private float gain = 1;

    public void process(ByteBuffer buffer, int offset, int length) {
        final ByteBuffer copy = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        copy.limit(offset + length);
        copy.position(offset);
        final ShortBuffer samples = copy.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
        final int count = samples.remaining();
        float block = 0;
        for (int i = 0; i < count; i++) {
            block = Math.max(block, Math.abs((float) samples.get(i)));
        }
        peak = Math.max(block, peak * 0.9995f);
        float target = peak < SILENCE * 8 ? gain : Math.min(MAXIMUM, Math.max(1, TARGET / peak));
        final float ceiling = block > 0 ? 32767 / block : MAXIMUM;
        final float start = Math.min(gain, ceiling);
        final float end = Math.min(ceiling, target < start ? target : start + (target - start) * 0.05f);
        for (int i = 0; i < count; i++) {
            final float value = samples.get(i) * (start + (end - start) * i / count);
            samples.put(i, (short) Math.max(-32768, Math.min(32767, value)));
        }
        gain = end;
    }
}
