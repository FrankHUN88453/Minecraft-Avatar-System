package dev.vrcavatars.core.unity;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/** Reproduces the ids Unity gives to objects inside imported models (xxHash64 of a descriptive string). */
public final class UnityIds {
    private static final long P1 = 0x9E3779B185EBCA87L, P2 = 0xC2B2AE3D27D4EB4FL, P3 = 0x165667B19E3779F9L, P4 = 0x85EBCA77C2B2AE63L, P5 = 0x27D4EB2F165667C5L;
    public static final long ROOT_TRANSFORM = -8679921383154817045L;

    public static long of(String type, String name) {
        return xx(("Type:" + type + "->" + name + "0").getBytes(StandardCharsets.UTF_8));
    }

    private static long round(long a, long i) {
        return Long.rotateLeft(a + i * P2, 31) * P1;
    }

    static long xx(byte[] d) {
        ByteBuffer b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
        long h;
        if (d.length >= 32) {
            long v1 = P1 + P2, v2 = P2, v3 = 0, v4 = -P1;
            while (b.remaining() >= 32) {
                v1 = round(v1, b.getLong());
                v2 = round(v2, b.getLong());
                v3 = round(v3, b.getLong());
                v4 = round(v4, b.getLong());
            }
            h = Long.rotateLeft(v1, 1) + Long.rotateLeft(v2, 7) + Long.rotateLeft(v3, 12) + Long.rotateLeft(v4, 18);
            for (long v : new long[]{v1, v2, v3, v4}) h = (h ^ round(0, v)) * P1 + P4;
        } else h = P5;
        h += d.length;
        while (b.remaining() >= 8) h = Long.rotateLeft(h ^ round(0, b.getLong()), 27) * P1 + P4;
        if (b.remaining() >= 4) h = Long.rotateLeft(h ^ (b.getInt() & 0xffffffffL) * P1, 23) * P2 + P3;
        while (b.hasRemaining()) h = Long.rotateLeft(h ^ (b.get() & 0xffL) * P5, 11) * P1;
        h = (h ^ h >>> 33) * P2;
        h = (h ^ h >>> 29) * P3;
        return h ^ h >>> 32;
    }

    private UnityIds() {
    }
}
