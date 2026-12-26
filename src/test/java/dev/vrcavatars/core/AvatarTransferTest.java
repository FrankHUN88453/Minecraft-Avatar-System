package dev.vrcavatars.core;

import dev.vrcavatars.core.model.VavFile;
import dev.vrcavatars.core.net.*;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class AvatarTransferTest {
    static byte[] file(int n) {
        byte[] b = new byte[n];
        new Random(1).nextBytes(b);
        return b;
    }

    @Test void reassembles() throws IOException {
        for (int n : new int[]{1, AvatarTransfer.PART, AvatarTransfer.PART + 1, 1_000_003}) {
            byte[] f = file(n);
            var r = new AvatarTransfer.Receiver(VavFile.hash(f), n, n);
            for (int i = 0; i < AvatarTransfer.parts(n); i++) {
                byte[] p = AvatarTransfer.part(f, i);
                assertTrue(p.length <= 30000);
                assertEquals(i == AvatarTransfer.parts(n) - 1, r.accept(i, p));
                assertArrayEquals(p, r.get(i), "can be passed on at once");
                int later = i + 1;
                assertThrows(IndexOutOfBoundsException.class, () -> r.get(later));
            }
            assertEquals(n, r.received());
            assertArrayEquals(f, r.finish());
        }
    }

    @Test void refusesBadTransfers() throws IOException {
        byte[] f = file(70_000);
        String h = VavFile.hash(f);
        assertThrows(IOException.class, () -> new AvatarTransfer.Receiver(h, 70_000, 69_999), "over the limit");
        assertThrows(IOException.class, () -> new AvatarTransfer.Receiver("../../evil", 10, 100));
        assertThrows(IOException.class, () -> new AvatarTransfer.Receiver(h, -1, 100));
        var r = new AvatarTransfer.Receiver(h, 70_000, 70_000);
        assertThrows(IOException.class, () -> r.accept(1, AvatarTransfer.part(f, 1)), "out of order");
        r.accept(0, AvatarTransfer.part(f, 0));
        assertThrows(IOException.class, () -> r.accept(0, AvatarTransfer.part(f, 0)), "twice");
        assertThrows(IOException.class, () -> r.accept(1, new byte[5]), "short part");
        assertThrows(IOException.class, r::finish, "incomplete");
        r.accept(1, new byte[30_000]);
        r.accept(2, AvatarTransfer.part(f, 2));
        assertThrows(IOException.class, r::finish, "wrong content");
        assertThrows(IOException.class, () -> r.accept(3, new byte[0]));
    }

    @Test void onlyTheKeyOpensAnAvatar() throws IOException {
        byte[] plain = VavFile.write(VavFileTest.tiny()), secret = file(32);
        byte[] key = AvatarCrypt.key(secret, VavFile.hash(plain)), sealed = AvatarCrypt.encrypt(plain, key);
        assertArrayEquals(plain, AvatarCrypt.decrypt(sealed, key));
        assertArrayEquals(sealed, AvatarCrypt.encrypt(plain, key), "same avatar, same file: no second upload");
        assertThrows(IOException.class, () -> VavFile.read(sealed, 1 << 20), "unreadable without the key");
        assertThrows(IOException.class, () -> AvatarCrypt.decrypt(sealed, file(32)));
        assertThrows(IOException.class, () -> AvatarCrypt.decrypt(sealed, new byte[3]));
        assertFalse(Arrays.equals(key, AvatarCrypt.key(secret, "another avatar")));
        sealed[sealed.length / 2] ^= 1;
        assertThrows(IOException.class, () -> AvatarCrypt.decrypt(sealed, key), "changed on the way");
    }

    /** A line that carries {@code perSecond} bytes; returns the longest time anything had to wait in it. */
    static long worstQueue(int perSecond, int latency, int parts, long[] took) {
        SendWindow w = new SendWindow();
        java.util.ArrayDeque<Long> acks = new java.util.ArrayDeque<>();
        long free = 0, worst = 0, now = 0;
        for (int left = parts; left > 0 || !acks.isEmpty(); now += 50) {
            while (!acks.isEmpty() && acks.peek() <= now) {
                acks.poll();
                w.confirmed(now);
            }
            while (left > 0 && w.open()) {
                free = Math.max(free, now) + AvatarTransfer.PART * 1000L / perSecond;
                worst = Math.max(worst, free - now);
                acks.add(free + 2L * latency);
                w.sent(now);
                left--;
            }
        }
        took[0] = now;
        return worst;
    }

    @Test void neverFloodsTheConnection() {
        long[] took = new long[1];
        for (int kb : new int[]{40, 100, 300, 1000, 5000}) {
            long wait = worstQueue(kb * 1024, 60, 650, took);
            System.out.printf("%d KB/s: longest wait %d ms, 19 MB in %d s%n", kb, wait, took[0] / 1000);
            assertTrue(wait < 3000, "other packets wait " + wait + " ms at " + kb + " KB/s");
            // and the line is still used well
            assertTrue(took[0] < 650L * AvatarTransfer.PART * 1000 / (kb * 1024) * 1.4 + 25_000, "slow: " + took[0]);
        }
    }

    @Test void valuesAreBounded() {
        Map<String, Float> m = new HashMap<>();
        m.put("ok", 1f);
        m.put("nan", Float.NaN);
        m.put("x".repeat(500), 1f);
        assertEquals(Map.of("ok", 1f), AvatarTransfer.clean(m));
        for (int i = 0; i < 5000; i++) m.put("k" + i, 0f);
        assertTrue(AvatarTransfer.clean(m).size() <= AvatarTransfer.MAX_VALUES);
    }
}
