package dev.vrcavatars.core.voice;

/** Prepares microphone sound: removes rumble, applies the volume and decides when somebody is speaking. */
public final class MicFilter {
    /** Packets that are still sent after the voice got quieter than the threshold. */
    private static final int HOLD = 9;
    private double low;
    private int left;
    private short[] before;
    public float level = -100;

    /** Cleans the frame in place and measures it. */
    public void process(short[] pcm, float gain) {
        for (int i = 0; i < pcm.length; i++) {
            low += (pcm[i] - low) * 0.021;
            double v = (pcm[i] - low) * gain / 32768;
            // loud parts are rounded off instead of cut
            if (Math.abs(v) > 0.7) v = Math.signum(v) * (0.7 + 0.3 * Math.tanh((Math.abs(v) - 0.7) / 0.3));
            pcm[i] = (short) Math.round(v * 32767);
        }
        level = LipSync.loudness(pcm);
    }

    /** Whether this frame belongs to speech. */
    public boolean speaking(float threshold) {
        if (level >= threshold) left = HOLD;
        else if (left > 0) left--;
        return left > 0;
    }

    /** Remembers a frame that was not sent, so that the beginning of a word is not lost. */
    public short[] swap(short[] now) {
        short[] b = before;
        before = now;
        return b;
    }
}
