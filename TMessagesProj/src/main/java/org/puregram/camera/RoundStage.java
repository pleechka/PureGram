package org.puregram.camera;

public final class RoundStage {

    public final int size;
    private final int account = Masks.account();
    private final WatermarkImage watermark = WatermarkImage.round();
    private MaskChain chain;

    public RoundStage(int outputSize) {
        size = Math.max(640, outputSize);
    }

    public int begin() {
        if (watermark == null && Masks.current(account, false) == null) {
            return 0;
        }
        if (chain == null) {
            chain = new MaskChain();
        }
        return chain.begin(size, size);
    }

    public int finish(long time) {
        return chain.render(Masks.current(account, false), watermark, Masks.isAnonymous(account), time / 1e9);
    }

    public void reset() {
        if (chain != null) {
            chain.reset();
        }
    }

    public void release() {
        if (chain != null) {
            chain.release();
            chain = null;
        }
    }
}
