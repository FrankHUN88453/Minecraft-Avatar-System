package dev.vrcavatars.client.voice;

import com.mojang.blaze3d.platform.InputConstants;
import dev.vrcavatars.VrcAvatars;
import dev.vrcavatars.client.ClientSettings;
import dev.vrcavatars.client.VrcClient;
import dev.vrcavatars.core.voice.LipSync;
import dev.vrcavatars.core.voice.VoiceCodec;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Talking to players nearby. The game thread describes the situation here; {@link VoiceThread} does everything with sound. Nothing is recorded. */
public final class Voice {
    public static final KeyMapping MUTE = new KeyMapping("key.vrcavatars.microphone", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.vrcavatars");

    /** One moment of the game as the sound thread needs it. Positions are relative to the listener. */
    record Scene(boolean listen, boolean capture, boolean send, boolean test, boolean menu, float distance, String microphone, String output, float gain, float threshold, float volume,
                 Vector3f forward, Vector3f up, Map<UUID, Vector3f> players, Map<UUID, Float> volumes) {
        static final Scene OFF = new Scene(false, false, false, false, false, 32, "", "", 1, -40, 0, new Vector3f(0, 0, -1), new Vector3f(0, 1, 0), Map.of(), Map.of());
    }

    static volatile Scene scene = Scene.OFF;
    /** Sends one packet; an empty one ends a sentence. Called from the sound thread. */
    public static volatile Consumer<byte[]> sender = b -> { };
    private static VoiceThread thread;
    /** Hearing distance the server told us, or 0 when it has no voice chat. */
    private static volatile float distance;
    private static long menuSeen;
    private static boolean test;

    public static void init() {
        thread = new VoiceThread();
        thread.start();
    }

    public static void keys(RegisterKeyMappingsEvent e) {
        e.register(MUTE);
    }

    public static void server(boolean on, float range) {
        distance = on ? Math.max(1, Math.min(256, range)) : 0;
    }

    public static void heard(UUID player, byte[] data) {
        if (distance > 0) thread.heard(player, data);
    }

    /** Mouth shapes of a player at this moment, or null while they are silent. */
    public static float[] mouth(UUID player) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.getUUID().equals(player)) return thread.own;
        return thread.mouths.get(player);
    }

    /** One's own mouth, for the preview in the menu. */
    public static float[] mouth() {
        return thread.own;
    }

    public static float level() {
        return thread.level;
    }

    public static int gaps() {
        return thread.gaps;
    }

    public static boolean broken() {
        return thread.micBroken;
    }

    public static java.util.List<String> microphones() {
        return VoiceThread.microphones();
    }

    /** Called while the avatar menu is visible: the level is shown and the preview moves its mouth. Nothing is sent for that. */
    public static void menuOpen() {
        menuSeen = System.currentTimeMillis();
    }

    public static boolean testing() {
        return test;
    }

    public static void test(boolean on) {
        test = on;
    }

    /** Switches the microphone off or on; two notes tell which, falling or rising. */
    public static void mute(boolean off) {
        VrcClient.settings().micMuted = off;
        var sounds = Minecraft.getInstance().getSoundManager();
        sounds.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BIT.value(), off ? 1.2f : 0.8f, 0.35f));
        sounds.playDelayed(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BIT.value(), off ? 0.8f : 1.2f, 0.35f), 2);
    }

    private static Vector3f relative(Vec3 p, Vec3 ear) {
        return new Vector3f((float) (p.x - ear.x), (float) (p.y - ear.y), (float) (p.z - ear.z));
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientSettings s = VrcClient.settings();
        while (MUTE.consumeClick()) if (mc.screen == null) {
            mute(!s.micMuted);
            VrcClient.save();
        }
        boolean menu = System.currentTimeMillis() - menuSeen < 300;
        if (!menu) test = false;
        boolean here = s.voice && mc.player != null && mc.level != null && distance > 0;
        if (!here && !(menu && s.voice)) {
            scene = Scene.OFF;
            return;
        }
        Map<UUID, Vector3f> at = new HashMap<>();
        Map<UUID, Float> volumes = new HashMap<>();
        Vector3f forward = new Vector3f(0, 0, -1), up = new Vector3f(0, 1, 0);
        if (here) {
            Camera c = mc.gameRenderer.getMainCamera();
            forward.set(c.getLookVector());
            up.set(c.getUpVector());
            Vec3 ear = mc.player.getEyePosition();
            for (Player p : mc.level.players()) if (p != mc.player) {
                at.put(p.getUUID(), relative(p.getEyePosition(), ear));
                volumes.put(p.getUUID(), s.voiceVolumes.getOrDefault(p.getUUID().toString(), 1f));
            }
        }
        boolean send = here && !test && !s.micMuted;
        float volume = s.voiceVolume * mc.options.getSoundSourceVolume(SoundSource.MASTER) * mc.options.getSoundSourceVolume(SoundSource.VOICE);
        scene = new Scene(here, here && !s.micMuted || menu, send, test, menu, Math.max(4, distance), s.microphone, mc.options.soundDevice().get(), s.micGain, s.micThreshold, volume,
                forward, up, Map.copyOf(at), Map.copyOf(volumes));
    }

    @SubscribeEvent
    public static void onLeave(ClientPlayerNetworkEvent.LoggingOut e) {
        distance = 0;
        scene = Scene.OFF;
    }

    @SubscribeEvent
    public static void onStop(GameShuttingDownEvent e) {
        thread.finish();
    }

    /** Marks whoever is speaking. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onNameTag(RenderNameTagEvent e) {
        if (e.getEntity() instanceof Player p && thread.mouths.containsKey(p.getUUID())) e.setContent(e.getContent().copy().append(Component.literal(" \u00a7b\u2022))")));
    }

    private static final String[] MICROPHONE = {
            "....###....",
            "...#####...",
            "...#####...",
            "...#####...",
            "...#####...",
            "...#####...",
            ".#.#####.#.",
            ".#.#####.#.",
            ".#..###..#.",
            "..#.....#..",
            "...#####...",
            ".....#.....",
            ".....#.....",
            "...#####..."};
    /** 80 percent opaque. */
    private static final int SEEN = 0xcc000000, WHITE = SEEN | 0xffffff, RED = SEEN | 0xff4545;

    /** Fills a rectangle given by two corners. */
    public interface Painter {
        void fill(int x0, int y0, int x1, int y1, int color);
    }

    /** Microphone beside the hotbar: appears while others can hear me; red and crossed out as long as it is muted. */
    @SubscribeEvent
    public static void onHud(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || dev.vrcavatars.client.vr.ArmHotbar.shown()) return;
        var g = e.getGuiGraphics();
        int w = e.getWindow().getGuiScaledWidth(), x = w / 2 + 91 + 8, y = e.getWindow().getGuiScaledHeight() - 18;
        // the game itself may show the second hand's slot and the attack strength there
        if (mc.player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT) {
            if (!mc.player.getOffhandItem().isEmpty()) x += 29;
        } else if (mc.options.attackIndicator().get() == net.minecraft.client.AttackIndicatorStatus.HOTBAR) x += 20;
        if (icon(x, y, g::fill)) {
            Component t = Component.translatable("vrcavatars.voice.no_mic");
            boolean beside = x + 16 + mc.font.width(t) < w - 2;
            g.drawString(mc.font, t, beside ? x + 16 : w - 2 - mc.font.width(t), beside ? y + 3 : y - 12, RED);
        }
    }

    /** Draws the microphone, 11 by 14, if there is something to tell; true if the microphone does not work. */
    public static boolean icon(int x, int y, Painter to) {
        ClientSettings s = VrcClient.settings();
        if (!s.voice || distance <= 0) return false;
        boolean off = s.micMuted, broken = !off && thread.micBroken;
        if (!thread.talking && !off && !broken) return false;
        for (int r = 0; r < 14; r++) for (int c = -1; c < 12; c++) {
            // the stroke runs from corner to corner, with a gap on both sides so that it stays readable
            int d = off || broken ? c - (r * 12 / 13 - 1) : 9;
            if (d == 0 || d == 1) to.fill(x + c, y + r, x + c + 1, y + r + 1, RED);
            else if (d != -1 && d != 2 && c >= 0 && c < 11 && MICROPHONE[r].charAt(c) == '#') to.fill(x + c, y + r, x + c + 1, y + r + 1, off || broken ? RED : WHITE);
        }
        return broken;
    }

    static final int FRAME = VoiceCodec.FRAME, SHAPES = LipSync.COUNT;

    /** Development only: sound used instead of the microphone, and a look at what arrives. */
    public static volatile java.util.function.Supplier<short[]> fakeMicrophone;
    public static volatile java.util.function.BiConsumer<UUID, short[]> tap;

    static void warn(String what, Throwable t) {
        VrcAvatars.LOG.warn("Voice chat: {}", what, t);
    }

    private Voice() {
    }
}
