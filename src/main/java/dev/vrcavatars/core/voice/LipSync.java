package dev.vrcavatars.core.voice;

/** Guesses the mouth shape from sound: loudness opens the mouth, the first two resonances of the voice tell which vowel it is. */
public final class LipSync {
    /** VRChat's order: sil pp ff th dd kk ch ss nn rr aa e ih oh ou. */
    public static final int COUNT = 15, SS = 7, AA = 10, E = 11, IH = 12, OH = 13, OU = 14;
    private static final double[][] VOWEL = {{780, 1300}, {520, 1850}, {310, 2300}, {500, 900}, {330, 720}};
    private static final int ORDER = 12, STEP = 25;

    /** Loudness in decibels; 0 is the loudest possible, silence is -100. */
    public static float loudness(short[] pcm) {
        double sum = 0, mean = 0;
        for (short s : pcm) mean += s;
        mean /= pcm.length;
        for (short s : pcm) sum += (s - mean) * (s - mean);
        return (float) Math.max(-100, 10 * Math.log10(sum / pcm.length / (32768.0 * 32768.0) + 1e-10));
    }

    /** Weights 0..1 per mouth shape; all zero while nothing is said. */
    public static float[] shapes(short[] pcm) {
        float[] out = new float[COUNT];
        float open = Math.min(1, (loudness(pcm) + 48) / 26);
        if (open <= 0.03f) return out;
        // hissing sounds change sign much more often than vowels
        int crossings = 0;
        for (int i = 1; i < pcm.length; i++) if (pcm[i] >= 0 != pcm[i - 1] >= 0) crossings++;
        float hiss = Math.min(1, Math.max(0, (crossings * (VoiceCodec.RATE / 2f) / pcm.length - 2600) / 1400));
        out[SS] = hiss * Math.min(1, open * 1.5f);
        double[] f = formants(pcm);
        double total = 0;
        double[] w = new double[VOWEL.length];
        for (int v = 0; v < w.length; v++) {
            double a = Math.log(f[0] / VOWEL[v][0]) / 0.28, b = Math.log(f[1] / VOWEL[v][1]) / 0.24;
            total += w[v] = Math.exp(-(a * a + b * b)) + 1e-6;
        }
        for (int v = 0; v < w.length; v++) out[AA + v] = (float) (w[v] / total) * open * (1 - hiss);
        return out;
    }

    /** The two lowest resonances in Hz, from a linear prediction of the signal at half the rate. */
    static double[] formants(short[] pcm) {
        int n = pcm.length / 2;
        double[] x = new double[n];
        double before = 0;
        for (int i = 0; i < n; i++) {
            double s = (pcm[2 * i] + pcm[2 * i + 1]) / 2.0;
            x[i] = (s - 0.94 * before) * (0.54 - 0.46 * Math.cos(2 * Math.PI * i / (n - 1)));
            before = s;
        }
        double[] r = new double[ORDER + 1];
        for (int k = 0; k <= ORDER; k++) for (int i = k; i < n; i++) r[k] += x[i] * x[i - k];
        r[0] = r[0] * 1.0001 + 1;
        double[] a = new double[ORDER + 1];
        a[0] = 1;
        double error = r[0];
        for (int i = 1; i <= ORDER; i++) {
            double k = r[i];
            for (int j = 1; j < i; j++) k += a[j] * r[i - j];
            k = -k / error;
            double[] c = a.clone();
            for (int j = 1; j < i; j++) a[j] = c[j] + k * c[i - j];
            a[i] = k;
            error *= 1 - k * k;
        }
        double rate = VoiceCodec.RATE / 2.0, p2 = 0, p1 = 0, first = 0, second = 0;
        for (int hz = 175; hz <= 3200 && second == 0; hz += STEP) {
            double re = 0, im = 0, t = 2 * Math.PI * hz / rate;
            for (int k = 0; k <= ORDER; k++) {
                re += a[k] * Math.cos(t * k);
                im -= a[k] * Math.sin(t * k);
            }
            double p = 1 / (re * re + im * im + 1e-12);
            if (p1 > p2 && p1 >= p) {
                if (first == 0) first = hz - STEP;
                else second = hz - STEP;
            }
            p2 = p1;
            p1 = p;
        }
        if (first == 0) first = 450;
        // one broad peak: two resonances close together, as in "oh"
        if (second == 0) second = first < 700 ? first * 1.9 : 1300;
        else if (first > 850) {
            second = first;
            first = first * 0.6;
        }
        return new double[]{first, second};
    }

    private LipSync() {
    }
}
