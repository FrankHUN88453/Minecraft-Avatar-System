package dev.vrcavatars.client.voice;

import dev.vrcavatars.VrcAvatars;
import dev.vrcavatars.core.voice.LipSync;
import dev.vrcavatars.core.voice.MicFilter;
import dev.vrcavatars.core.voice.VoiceCodec;
import org.joml.Vector3f;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALC11;
import org.lwjgl.openal.ALCCapabilities;
import org.lwjgl.openal.ALUtil;
import org.lwjgl.openal.EXTDisconnect;
import org.lwjgl.openal.EXTThreadLocalContext;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Microphone and loudspeaker. Has an OpenAL context of its own, so the game's sounds are not touched. */
final class VoiceThread extends Thread {
    private static final UUID SELF = new UUID(0, 0);
    /** Packets collected before a voice starts, and how many may pile up before the oldest are skipped. */
    private static final int START = 3, LATE = 11;

    private record Packet(UUID player, byte[] data) {
    }

    private record Queued(int buffer, float[] mouth) {
    }

    private static final class Speaker {
        int source;
        VoiceCodec codec;
        final ArrayDeque<short[]> waiting = new ArrayDeque<>();
        final ArrayDeque<Queued> queue = new ArrayDeque<>();
        boolean ended;
        long last;
    }

    private final ConcurrentLinkedQueue<Packet> incoming = new ConcurrentLinkedQueue<>();
    /** Players whose voice is not played, and until when their mouth moves. */
    private final Map<UUID, Long> silent = new HashMap<>();
    private final Map<UUID, Speaker> speakers = new HashMap<>();
    final Map<UUID, float[]> mouths = new ConcurrentHashMap<>();
    volatile float[] own;
    volatile float level = -100;
    volatile boolean micBroken, talking;
    /** How often a voice ran dry in the middle of a sentence. */
    volatile int gaps;
    private volatile boolean stop;

    private long microphone, device, context;
    private String microphoneName, deviceName;
    private long retryMic, retryOut, checked;
    private final MicFilter filter = new MicFilter();
    private final VoiceCodec codec = new VoiceCodec();
    private final short[] frame = new short[VoiceCodec.FRAME];
    private long fakeNext;

    VoiceThread() {
        super("avatar-voice");
        setDaemon(true);
        setPriority(Thread.MAX_PRIORITY - 2);
    }

    void heard(UUID player, byte[] data) {
        // a sleeping computer must not collect hours of speech
        if (incoming.size() < 2000) incoming.add(new Packet(player, data));
    }

    void finish() {
        stop = true;
        try {
            join(1000);
        } catch (InterruptedException e) {
            interrupt();
        }
    }

    static List<String> microphones() {
        try {
            List<String> l = ALUtil.getStringList(0, ALC11.ALC_CAPTURE_DEVICE_SPECIFIER);
            return l == null ? List.of() : l;
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    @Override
    public void run() {
        boolean told = false;
        while (!stop) {
            Voice.Scene s = Voice.scene;
            try {
                capture(s);
                play(s);
                Thread.sleep(s == Voice.Scene.OFF && device == 0 && microphone == 0 ? 50 : 5);
            } catch (InterruptedException e) {
                break;
            } catch (Throwable t) {
                if (!told) Voice.warn("stopped for a moment", t);
                told = true;
                closeMicrophone();
                closeOutput();
                retryMic = retryOut = System.currentTimeMillis() + 3000;
            }
        }
        closeMicrophone();
        closeOutput();
    }

    // ---- microphone ----

    private void closeMicrophone() {
        if (microphone != 0) {
            ALC11.alcCaptureStop(microphone);
            ALC11.alcCaptureCloseDevice(microphone);
        }
        microphone = 0;
        level = -100;
        quiet();
    }

    private void quiet() {
        if (talking) Voice.sender.accept(new byte[0]);
        talking = false;
        own = null;
    }

    private void capture(Voice.Scene s) {
        var fake = Voice.fakeMicrophone;
        if (fake != null) {
            long now = System.nanoTime();
            if (fakeNext == 0 || now - fakeNext > 1_000_000_000L) fakeNext = now;
            if (now < fakeNext) return;
            fakeNext += VoiceCodec.FRAME * 1_000_000_000L / VoiceCodec.RATE;
            short[] f = fake.get();
            if (f != null) frame(s, f);
            return;
        }
        long now = System.currentTimeMillis();
        if (microphone != 0 && (!s.capture() || !s.microphone().equals(microphoneName))) closeMicrophone();
        if (!s.capture()) {
            micBroken = false;
            return;
        }
        if (microphone == 0) {
            if (now < retryMic && s.microphone().equals(microphoneName)) return;
            microphoneName = s.microphone();
            microphone = ALC11.alcCaptureOpenDevice(microphoneName.isEmpty() ? null : microphoneName, VoiceCodec.RATE, AL10.AL_FORMAT_MONO16, VoiceCodec.RATE / 2);
            // unplugged since it was chosen: better the usual one than none
            if (microphone == 0 && !microphoneName.isEmpty()) microphone = ALC11.alcCaptureOpenDevice((ByteBuffer) null, VoiceCodec.RATE, AL10.AL_FORMAT_MONO16, VoiceCodec.RATE / 2);
            micBroken = microphone == 0;
            retryMic = now + 3000;
            if (microphone == 0) return;
            ALC11.alcCaptureStart(microphone);
        }
        while (ALC10.alcGetInteger(microphone, ALC11.ALC_CAPTURE_SAMPLES) >= VoiceCodec.FRAME) {
            ALC11.alcCaptureSamples(microphone, frame, VoiceCodec.FRAME);
            retryMic = now + 3000;
            frame(s, frame.clone());
        }
        // no sound at all for three seconds: the device is gone
        if (now > retryMic) {
            closeMicrophone();
            microphoneName = null;
        }
    }

    private void frame(Voice.Scene s, short[] f) {
        filter.process(f, s.gain());
        level = filter.level;
        boolean speech = filter.speaking(s.threshold());
        if (s.menu()) own = LipSync.shapes(f);
        if (s.test()) local(f);
        boolean now = s.send() && speech;
        short[] before = filter.swap(now ? null : f);
        if (now) {
            // the start of a word is quieter than the threshold; send the moment before as well
            if (!talking && before != null) Voice.sender.accept(codec.encode(before));
            Voice.sender.accept(codec.encode(f));
            own = LipSync.shapes(f);
            talking = true;
        } else {
            if (talking) quiet();
            if (!s.menu()) own = null;
        }
    }

    /** Lets the player hear the own microphone. */
    private void local(short[] f) {
        Speaker p = speakers.computeIfAbsent(SELF, k -> new Speaker());
        p.waiting.add(f);
        p.last = System.currentTimeMillis();
    }

    // ---- loudspeaker ----

    private void closeOutput() {
        speakers.clear();
        mouths.clear();
        if (context != 0) {
            EXTThreadLocalContext.alcSetThreadContext(0);
            ALC10.alcDestroyContext(context);
        }
        if (device != 0) ALC10.alcCloseDevice(device);
        context = device = 0;
    }

    private boolean openOutput(String name) {
        long now = System.currentTimeMillis();
        if (device != 0 && now - checked > 1000) {
            checked = now;
            if (ALC10.alcIsExtensionPresent(device, "ALC_EXT_disconnect") && ALC10.alcGetInteger(device, EXTDisconnect.ALC_CONNECTED) == 0) closeOutput();
        }
        if (device != 0 && !name.equals(deviceName)) closeOutput();
        if (device != 0) return true;
        if (now < retryOut && name.equals(deviceName)) return false;
        retryOut = now + 3000;
        deviceName = name;
        device = ALC10.alcOpenDevice(name.isEmpty() ? null : name);
        if (device == 0) device = ALC10.alcOpenDevice((ByteBuffer) null);
        if (device == 0) return false;
        ALCCapabilities caps = ALC.createCapabilities(device);
        if (!caps.ALC_EXT_thread_local_context) {
            VrcAvatars.LOG.warn("Voice chat: this sound driver cannot play voices");
            closeOutput();
            retryOut = Long.MAX_VALUE;
            return false;
        }
        context = ALC10.alcCreateContext(device, (IntBuffer) null);
        if (context == 0 || !EXTThreadLocalContext.alcSetThreadContext(context)) {
            closeOutput();
            return false;
        }
        AL.createCapabilities(caps);
        AL10.alDistanceModel(AL11.AL_LINEAR_DISTANCE_CLAMPED);
        return true;
    }

    private void play(Voice.Scene s) {
        long now = System.currentTimeMillis();
        for (Packet p; (p = incoming.poll()) != null; ) {
            if (!s.listen()) {
                // voices are switched off here, but the others still move their mouths
                short[] f = VoiceCodec.decode(p.data);
                if (f == null) silent.remove(p.player);
                else {
                    silent.put(p.player, now + 150);
                    mouths.put(p.player, LipSync.shapes(f));
                }
                continue;
            }
            Speaker k = speakers.computeIfAbsent(p.player, x -> new Speaker());
            k.last = now;
            if (p.data.length == 0) {
                k.ended = true;
                continue;
            }
            short[] pcm = VoiceCodec.decode(p.data);
            if (pcm == null) continue;
            k.ended = false;
            k.waiting.add(pcm);
            var tap = Voice.tap;
            if (tap != null) tap.accept(p.player, pcm);
        }
        if (s.listen()) silent.clear();
        else mouths.keySet().removeIf(id -> silent.getOrDefault(id, 0L) < now);
        if (speakers.isEmpty()) {
            if (device != 0 && !s.listen() && !s.test()) closeOutput();
            return;
        }
        if (!openOutput(s.output())) {
            speakers.clear();
            mouths.clear();
            return;
        }
        AL10.alListenerfv(AL10.AL_ORIENTATION, new float[]{s.forward().x, s.forward().y, s.forward().z, s.up().x, s.up().y, s.up().z});
        for (Iterator<Map.Entry<UUID, Speaker>> i = speakers.entrySet().iterator(); i.hasNext(); ) {
            Map.Entry<UUID, Speaker> e = i.next();
            if (speak(s, e.getKey(), e.getValue(), now)) continue;
            Speaker k = e.getValue();
            mouths.remove(e.getKey());
            if (k.source != 0) {
                AL10.alSourceStop(k.source);
                recycle(k);
                AL10.alDeleteSources(k.source);
            }
            i.remove();
        }
        AL10.alGetError();
    }

    /** Takes back the buffers that have been played. */
    private static void recycle(Speaker k) {
        for (int n = AL10.alGetSourcei(k.source, AL10.AL_BUFFERS_PROCESSED); n > 0 && !k.queue.isEmpty(); n--) {
            AL10.alSourceUnqueueBuffers(k.source);
            AL10.alDeleteBuffers(k.queue.poll().buffer);
        }
    }

    /** Returns false once the speaker can be forgotten. */
    private boolean speak(Voice.Scene s, UUID id, Speaker k, long now) {
        boolean self = id == SELF;
        Vector3f at = self ? new Vector3f() : s.players().get(id);
        if (now - k.last > 8000 || (self ? !s.test() : !s.listen())) return false;
        if (k.source == 0) {
            k.source = AL10.alGenSources();
            AL10.alSourcef(k.source, AL10.AL_REFERENCE_DISTANCE, 2.5f);
            AL10.alSourcef(k.source, AL10.AL_MAX_GAIN, 4);
        }
        AL10.alSourcef(k.source, AL10.AL_MAX_DISTANCE, s.distance());
        // nobody there to speak: the player is too far away or in another dimension
        AL10.alSourcef(k.source, AL10.AL_GAIN, at == null ? 0 : s.volume() * (self ? 1 : s.volumes().getOrDefault(id, 1f)));
        if (at != null) AL10.alSource3f(k.source, AL10.AL_POSITION, at.x, at.y, at.z);

        recycle(k);
        int state = AL10.alGetSourcei(k.source, AL10.AL_SOURCE_STATE);
        if (state == AL10.AL_STOPPED) {
            // buffers added to a stopped source would count as played
            if (!k.ended) gaps++;
            AL10.alSourceRewind(k.source);
            state = AL10.AL_INITIAL;
        }
        // after a hiccup of the connection, catch up instead of staying behind
        if (k.waiting.size() + k.queue.size() > LATE) while (k.waiting.size() > START) k.waiting.poll();
        for (short[] pcm; (pcm = k.waiting.poll()) != null; ) {
            int b = AL10.alGenBuffers();
            AL10.alBufferData(b, AL10.AL_FORMAT_MONO16, pcm, VoiceCodec.RATE);
            AL10.alSourceQueueBuffers(k.source, b);
            k.queue.add(new Queued(b, LipSync.shapes(pcm)));
        }
        if (state != AL10.AL_PLAYING && !k.queue.isEmpty() && (k.queue.size() >= START || k.ended || now - k.last > 150)) {
            AL10.alSourcePlay(k.source);
            state = AL10.AL_PLAYING;
        }
        if (state == AL10.AL_PLAYING && !k.queue.isEmpty()) mouths.put(id, k.queue.peek().mouth);
        else mouths.remove(id);
        return true;
    }
}
