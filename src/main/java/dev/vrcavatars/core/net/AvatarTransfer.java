package dev.vrcavatars.core.net;

import dev.vrcavatars.core.model.VavFile;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Cuts files into packets and puts them together again. */
public final class AvatarTransfer {
    /** Fits into the 32 KiB a client may send in one packet. */
    public static final int PART = 30_000;
    public static final int MAX_VALUES = 1024, MAX_KEY = 160;

    public static int parts(int size) {
        return (size + PART - 1) / PART;
    }

    public static byte[] part(byte[] data, int index) {
        return Arrays.copyOfRange(data, index * PART, Math.min(data.length, (index + 1) * PART));
    }

    public static boolean validHash(String h) {
        return h != null && h.length() == 64 && h.chars().allMatch(c -> c >= '0' && c <= '9' || c >= 'a' && c <= 'f');
    }

    /** Values from someone else's computer: bounded in number and size, and finite. */
    public static Map<String, Float> clean(Map<String, Float> in) {
        Map<String, Float> out = new HashMap<>();
        for (Map.Entry<String, Float> e : in.entrySet()) {
            if (out.size() >= MAX_VALUES) break;
            if (e.getKey() == null || e.getKey().length() > MAX_KEY || e.getValue() == null || !Float.isFinite(e.getValue()) || Math.abs(e.getValue()) > 1e6f) continue;
            out.put(e.getKey(), e.getValue());
        }
        return out;
    }

    public static final class Receiver {
        public final String hash;
        private final byte[] data;
        private int next;

        public Receiver(String hash, int size, int max) throws IOException {
            if (!validHash(hash) || size <= 0 || size > max) throw new IOException("Refused transfer of " + size + " bytes");
            this.hash = hash;
            data = new byte[size];
        }

        /** Parts must arrive in order; returns true when the file is complete. */
        public boolean accept(int index, byte[] part) throws IOException {
            if (index != next || next >= parts(data.length)) throw new IOException("Unexpected part " + index);
            int from = index * PART;
            if (part.length != Math.min(PART, data.length - from)) throw new IOException("Part of wrong size");
            System.arraycopy(part, 0, data, from, part.length);
            return ++next == parts(data.length);
        }

        /** Parts that have arrived so far. */
        public int count() {
            return next;
        }

        /** An already received part, for passing it on before the rest is there. */
        public byte[] get(int index) {
            if (index >= next) throw new IndexOutOfBoundsException(index);
            return part(data, index);
        }

        public int received() {
            return Math.min(data.length, next * PART);
        }

        public int size() {
            return data.length;
        }

        /** The complete file, checked against its announced hash. Expensive: not for the game thread. */
        public byte[] finish() throws IOException {
            if (next != parts(data.length) || !VavFile.hash(data).equals(hash)) throw new IOException("Transfer damaged");
            return data;
        }
    }

    private AvatarTransfer() {
    }
}
