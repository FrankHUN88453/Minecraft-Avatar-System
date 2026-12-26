package dev.vrcavatars.core.voice;

/** Speech as IMA ADPCM: a quarter of the size, and every packet can be decoded on its own. */
public final class VoiceCodec {
    public static final int RATE = 24000;
    /** Samples per packet, 40 ms. */
    public static final int FRAME = 960;
    /** Bytes per packet: first sample, step index, then two samples per byte. */
    public static final int BYTES = 3 + FRAME / 2;

    private static final int[] INDEX = {-1, -1, -1, -1, 2, 4, 6, 8};
    private static final int[] STEP = {7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107, 118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337,
            371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894, 6484, 7132, 7845, 8630, 9493,
            10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767};

    /** Step index carried from one packet of a sender to the next. */
    private int index;

    public byte[] encode(short[] pcm) {
        if (pcm.length != FRAME) throw new IllegalArgumentException("frame of " + pcm.length);
        byte[] b = new byte[BYTES];
        int value = pcm[0];
        b[0] = (byte) (value >> 8);
        b[1] = (byte) value;
        b[2] = (byte) index;
        for (int i = 0; i < FRAME; i++) {
            int step = STEP[index], diff = pcm[i] - value, code = 0;
            if (diff < 0) {
                code = 8;
                diff = -diff;
            }
            if (diff >= step) {
                code |= 4;
                diff -= step;
            }
            if (diff >= step >> 1) {
                code |= 2;
                diff -= step >> 1;
            }
            if (diff >= step >> 2) code |= 1;
            value = next(value, step, code);
            index = step(index, code);
            b[3 + i / 2] |= (byte) (i % 2 == 0 ? code : code << 4);
        }
        return b;
    }

    /** Decodes one packet, or returns null when it cannot be one. */
    public static short[] decode(byte[] b) {
        if (b.length != BYTES || b[2] < 0 || b[2] >= STEP.length) return null;
        int value = b[0] << 8 | b[1] & 255, index = b[2];
        short[] out = new short[FRAME];
        for (int i = 0; i < FRAME; i++) {
            int code = (i % 2 == 0 ? b[3 + i / 2] : b[3 + i / 2] >> 4) & 15;
            value = next(value, STEP[index], code);
            index = step(index, code);
            out[i] = (short) value;
        }
        return out;
    }

    private static int next(int value, int step, int code) {
        int d = step >> 3;
        if ((code & 4) != 0) d += step;
        if ((code & 2) != 0) d += step >> 1;
        if ((code & 1) != 0) d += step >> 2;
        return Math.max(-32768, Math.min(32767, (code & 8) != 0 ? value - d : value + d));
    }

    private static int step(int index, int code) {
        return Math.max(0, Math.min(STEP.length - 1, index + INDEX[code & 7]));
    }
}
