package dev.vrcavatars.core;

import dev.vrcavatars.core.voice.*;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class VoiceTest {
    /** A buzzing voice through two or three resonances, like a vowel. */
    static short[] vowel(double pitch, double f1, double f2, double loud) {
        int n = VoiceCodec.FRAME * 3;
        double[] x = new double[n];
        double phase = 0;
        for (int i = 0; i < n; i++) {
            phase += pitch / VoiceCodec.RATE;
            if (phase >= 1) {
                phase--;
                x[i] = 1;
            }
        }
        double tilt = 0;
        for (int i = 0; i < n; i++) x[i] = tilt = tilt * 0.94 + x[i];
        for (double[] f : new double[][]{{f1, 80}, {f2, 110}, {2900, 180}}) {
            double r = Math.exp(-Math.PI * f[1] / VoiceCodec.RATE), c = 2 * r * Math.cos(2 * Math.PI * f[0] / VoiceCodec.RATE), y1 = 0, y2 = 0;
            for (int i = 0; i < n; i++) {
                double y = x[i] * (1 - c + r * r) + c * y1 - r * r * y2;
                y2 = y1;
                x[i] = y1 = y;
            }
        }
        double max = 0;
        for (int i = n - VoiceCodec.FRAME; i < n; i++) max = Math.max(max, Math.abs(x[i]));
        short[] out = new short[VoiceCodec.FRAME];
        for (int i = 0; i < out.length; i++) out[i] = (short) (x[n - out.length + i] / max * loud * 32000);
        return out;
    }

    private static int best(float[] w) {
        int b = 0;
        for (int i = 1; i < w.length; i++) if (w[i] > w[b]) b = i;
        return b;
    }

    @Test void codecKeepsSpeech() {
        VoiceCodec c = new VoiceCodec();
        for (int k = 0; k < 5; k++) {
            short[] in = vowel(130, 700, 1200, 0.5);
            byte[] b = c.encode(in);
            assertEquals(VoiceCodec.BYTES, b.length);
            short[] out = VoiceCodec.decode(b);
            double signal = 0, noise = 0;
            for (int i = 0; i < in.length; i++) {
                signal += in[i] * (double) in[i];
                noise += Math.pow(in[i] - out[i], 2);
            }
            double db = 10 * Math.log10(signal / noise);
            if (k > 0) assertTrue(db > 20, "noise distance " + db);
        }
    }

    @Test void damagedPacketsAreHarmless() {
        Random r = new Random(3);
        assertNull(VoiceCodec.decode(new byte[0]));
        assertNull(VoiceCodec.decode(new byte[VoiceCodec.BYTES + 1]));
        for (int i = 0; i < 2000; i++) {
            byte[] b = new byte[VoiceCodec.BYTES];
            r.nextBytes(b);
            short[] s = VoiceCodec.decode(b);
            if (s != null) for (float w : LipSync.shapes(s)) assertTrue(w >= 0 && w <= 1);
        }
    }

    @Test void vowelsMoveTheRightShape() {
        int[] want = {LipSync.AA, LipSync.E, LipSync.IH, LipSync.OH, LipSync.OU};
        double[][] f = {{780, 1350}, {530, 1850}, {300, 2300}, {500, 900}, {320, 750}};
        int right = 0, all = 0;
        for (double pitch : new double[]{100, 130, 180, 220}) for (int v = 0; v < want.length; v++) {
            float[] w = LipSync.shapes(vowel(pitch, f[v][0], f[v][1], 0.5));
            all++;
            if (best(w) == want[v]) right++;
            else System.out.println("pitch " + pitch + " vowel " + v + " taken for " + best(w));
            assertTrue(w[best(w)] > 0.3f);
        }
        System.out.println("vowels recognised: " + right + " of " + all);
        assertTrue(right >= 16, right + " of " + all);
    }

    @Test void silenceAndHiss() {
        for (float w : LipSync.shapes(new short[VoiceCodec.FRAME])) assertEquals(0, w);
        Random r = new Random(1);
        short[] s = new short[VoiceCodec.FRAME];
        double last = 0;
        for (int i = 0; i < s.length; i++) {
            double n = r.nextGaussian() * 4000;
            s[i] = (short) (n - last);
            last = n;
        }
        assertEquals(LipSync.SS, best(LipSync.shapes(s)));
    }

    @Test void gateOpensForSpeechOnly() {
        MicFilter f = new MicFilter();
        short[] quiet = vowel(120, 500, 900, 0.003), loud = vowel(120, 500, 900, 0.4);
        for (int i = 0; i < 20; i++) {
            f.process(quiet.clone(), 1);
            assertFalse(f.speaking(-40), "level " + f.level);
        }
        f.process(loud.clone(), 1);
        assertTrue(f.speaking(-40), "level " + f.level);
        int more = 0;
        for (int i = 0; i < 30; i++) {
            f.process(quiet.clone(), 1);
            if (f.speaking(-40)) more++;
        }
        assertTrue(more > 3 && more < 15, "stays open for " + more);
        short[] high = loud.clone();
        f.process(high, 3);
        for (short s : high) assertTrue(Math.abs(s) <= 32767);
    }
}
