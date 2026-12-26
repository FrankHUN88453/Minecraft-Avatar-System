package dev.vrcavatars.client.dev;

import dev.vrcavatars.VrcAvatars;
import dev.vrcavatars.client.VrcClient;
import dev.vrcavatars.client.render.DownloadBar;
import dev.vrcavatars.net.ClientAvatars;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/** Development only: two games on one computer. -Dvrcavatars.multitest=host or guest. */
public final class MultiTest {
    private static final int PORT = 25599, VIA = Integer.getInteger("vrcavatars.multiport", PORT);
    private final boolean host = "host".equals(System.getProperty("vrcavatars.multitest"));
    private final Minecraft mc = Minecraft.getInstance();
    private boolean seen;
    private int waited, step, wait, total, shots;
    private long since;

    public static void start() {
        MultiTest t = new MultiTest();
        MinecraftForge.EVENT_BUS.addListener(t::tick);
    }

    private void log(String s, Object... a) {
        VrcAvatars.LOG.info("SELFTEST " + (host ? "host " : "guest ") + s, a);
    }

    private void shot(String n) {
        Screenshot.grab(mc.gameDirectory, String.format("%02d_%s.png", ++shots, n), mc.getMainRenderTarget(), c -> { });
    }

    private VrcClient.Worn other() {
        return VrcClient.others().values().stream().findFirst().orElse(null);
    }

    private static boolean open() {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", PORT), 100);
            return true;
        } catch (java.io.IOException e) {
            return false;
        }
    }

    private void join() {
        ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString("127.0.0.1:" + VIA), new ServerData("t", "127.0.0.1:" + VIA, false), false);
    }

    private void next(int ticks) {
        step++;
        wait = ticks;
    }

    private static final boolean VR = Boolean.getBoolean("vrcavatars.vrhost");

    /** The host plays with a simulated headset; the guest has no VR mod at all and only watches. */
    private void vr() {
        if (host) {
            if (talk == 200) dev.vrcavatars.client.vr.VrMode.simulate();
            if (talk == 230) {
                mc.player.connection.sendCommand("item replace entity Host weapon.mainhand with bow");
                mc.player.connection.sendCommand("item replace entity Host hotbar.8 with arrow 16");
                mc.player.connection.sendCommand("tp Guest 2.6 -60 -1.2 60 10");
            }
            if (talk == 260) {
                mc.setScreen(null);
                dev.vrcavatars.client.vr.VrMode.simulatedHand(true, -0.25f, 1.3f, -0.45f, new org.joml.Quaternionf());
                dev.vrcavatars.client.vr.VrMode.simulatedHand(false, 0.25f, 1.2f, -0.45f, new org.joml.Quaternionf());
            }
            if (talk == 340) {
                dev.vrcavatars.client.vr.VrMode.simulatedHand(true, -0.05f, 1.5f, -0.6f, new org.joml.Quaternionf());
                dev.vrcavatars.client.vr.VrMode.simulatedHand(false, 0.1f, 1.5f, -0.05f, new org.joml.Quaternionf());
                dev.vrcavatars.client.vr.VrMode.simulatedPull(1);
            }
            if (talk == 400) dev.vrcavatars.client.vr.VrMode.enable(false);
        }
        if (talk == 320 || talk == 385 || talk == 430) {
            var p = mc.level.players().stream().filter(x -> host == (x == mc.player)).findFirst().orElse(null);
            var v = p == null ? null : dev.vrcavatars.client.vr.VrMode.pose(p, 1);
            log("vr: this side has the VR mod {}; host's left {} right {} bow {} in the left hand {} pull {} arrow {}", dev.vrcavatars.client.vr.VrMode.present(), v == null ? null : v.left, v == null ? null : v.right, v == null ? null : v.bow, v == null ? null : v.bowLeft, v == null ? null : v.pull, v == null ? null : net.minecraft.world.item.Item.byId(v.arrow));
            if (!host) shot("vr");
        }
    }

    private int talk = -1, lastHeard;
    private float open;
    private final java.util.concurrent.atomic.AtomicInteger heard = new java.util.concurrent.atomic.AtomicInteger();

    /** Both players talk with a synthetic voice; one of them walks out of range and comes back. */
    private void talk() {
        if (talk < 0) return;
        if (talk == 0) {
            VrcClient.settings().voice = true;
            VrcClient.settings().micMuted = false;
            VrcClient.settings().voiceVolume = 0;
            try {
                byte[] b = Files.readAllBytes(Path.of(System.getProperty("vrcavatars.speech")));
                int[] at = {44};
                dev.vrcavatars.client.voice.Voice.tap = (u, f) -> heard.incrementAndGet();
                dev.vrcavatars.client.voice.Voice.fakeMicrophone = () -> {
                    short[] f = new short[960];
                    if (at[0] + 1920 > b.length) at[0] = 44;
                    java.nio.ByteBuffer.wrap(b, at[0], 1920).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(f);
                    at[0] += 1920;
                    return f;
                };
            } catch (java.io.IOException x) {
                log("no speech {}", x.toString());
            }
        }
        talk++;
        VrcClient.Worn w = other();
        if (w != null && w.avatar != null) open = Math.max(open, w.avatar.instance.mouthOpen());
        if (talk % 20 == 0 && mc.level != null && mc.player != null) {
            var o = mc.level.players().stream().filter(p -> p != mc.player).findFirst().orElse(null);
            int n = heard.get();
            log("voice: distance {}, packets {}, mouth {}, gaps {}", o == null ? -1 : Math.round(o.distanceTo(mc.player)), n - lastHeard, open, dev.vrcavatars.client.voice.Voice.gaps());
            lastHeard = n;
            open = 0;
        }
        if (VR) vr();
        if (talk == 52 || talk == 57 || talk == 63 || talk == 71) shot("talk");
        if (host && talk == 80) mc.player.connection.sendCommand("tp Guest 0.5 -60 43.9 180 0");
        if (host && talk == 180) {
            VrcClient.settings().voice = false;
            log("voices switched off here");
        }
        if (host && talk == 230) VrcClient.settings().voice = true;
        if (host && talk == 150) mc.player.connection.sendCommand("tp Guest 0.5 -60 3.9 180 0");
    }

    private void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        talk();
        if (total == 0) Aside.move();
        if (++total > 20 * 420) {
            log("TIMED OUT in step {}", step);
            mc.stop();
            return;
        }
        if (!host && step > 2 && step < 8 && mc.screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen) {
            log("DISCONNECTED in step {} after {} s", step, (System.currentTimeMillis() - since) / 1000);
            mc.stop();
            step = 99;
            return;
        }
        VrcClient.Worn on = other();
        if (on != null && !on.downloading() && !on.settled()) {
            if (!seen && on.avatar != null) {
                log("loading");
                shot("loading");
                seen = true;
            }
        }
        if (wait-- > 0) return;
        wait = 0;
        switch (step) {
            case 0 -> {
                if (!(mc.screen instanceof TitleScreen) || mc.getOverlay() != null || VrcClient.library().sources().stream().anyMatch(s -> s.avatars == null)) return;
                VrcClient.settings().share = true;
                VrcClient.settings().firstPersonArms = true;
                mc.options.pauseOnLostFocus = false;
                VrcClient.select(VrcClient.library().sources().get(0).avatars.get(0).hash());
                VrcClient.reset(VrcClient.selected());
                if (host) {
                    mc.createWorldOpenFlows().createFreshLevel("multi" + System.currentTimeMillis(), new LevelSettings("multi", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                            new WorldOptions(1, false, false), r -> r.registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());
                }
                next(40);
            }
            case 1 -> {
                if (host) {
                    if (mc.player == null || mc.screen != null) return;
                    var s = mc.getSingleplayerServer();
                    s.setUsesAuthentication(false);
                    log("published {}", s.publishServer(GameType.CREATIVE, true, PORT));
                    next(1);
                } else if (open()) {
                    join();
                    next(1);
                } else wait = 20;
            }
            case 2 -> {
                if (mc.player == null || mc.level == null || mc.level.players().size() < 2) return;
                if (host) {
                    for (String c : new String[]{"time set 6000", "gamerule doDaylightCycle false", "gamerule doMobSpawning false", "tp Host 0.5 -60 0.5 0 0", "tp Guest 0.5 -60 3.9 180 0"}) mc.player.connection.sendCommand(c);
                }
                mc.setScreen(null);
                since = System.currentTimeMillis();
                next(30);
            }
            case 3 -> {
                VrcClient.Worn w = other();
                if (w == null) return;
                log("sees {} of {}", DownloadBar.amount(w.remote), w.hash.substring(0, 8));
                shot("start");
                next(100);
            }
            case 4 -> {
                VrcClient.Worn w = other();
                if (w == null) return;
                log("sees {} upload {}", DownloadBar.amount(w.remote), ClientAvatars.uploading());
                shot("half");
                next(90);
            }
            case 5 -> {
                VrcClient.Worn w = other();
                if (w != null && waited == 0 && w.avatar == null) {
                    log("sees {} upload {}", DownloadBar.amount(w.remote), ClientAvatars.uploading());
                    shot("later");
                    waited = 1;
                }
                if (w == null || !w.shown) return;
                log("has the other avatar after {} ms", System.currentTimeMillis() - since);
                waited = 0;
                talk = 0;
                next(VR ? 450 : 230);
            }
            case 6 -> {
                shot("both");
                files();
                VrcClient.set(VrcClient.selected(), "VRCEmote", host ? 253 : 5);
                if (host) VrcClient.set(VrcClient.selected(), "Jacket", 1);
                next(60);
            }
            case 7 -> {
                if (other() == null) return;
                if (waited == 0) {
                    log("other wears values {}", other().values);
                    shot("changed");
                }
                if (host) next(20 * 30);
                else if (total > 0 && ++waited < 20 * 12) return;
                else {
                    mc.level.disconnect();
                    mc.clearLevel(new TitleScreen());
                    log("left; still known: {}", VrcClient.others().size());
                    next(60);
                }
            }
            case 8 -> {
                if (host) {
                    log("others now {}", VrcClient.others().size());
                    shot("end");
                    next(20 * 5);
                } else {
                    join();
                    next(1);
                }
            }
            case 9 -> {
                if (host) {
                    mc.stop();
                    return;
                }
                VrcClient.Worn w = other();
                if (w == null || !w.shown) return;
                log("after rejoining the avatar came from the cache: received {} bytes, values {}", w.remote.received(), w.values);
                next(30);
            }
            case 10 -> {
                shot("rejoined");
                log("cache {}", DownloadBar.size(ClientAvatars.cacheSize()));
                ClientAvatars.clearCache();
                log("cache after clearing {}", DownloadBar.size(ClientAvatars.cacheSize()));
                next(10);
            }
            default -> mc.stop();
        }
    }

    private void files() {
        try (Stream<Path> s = Files.list(VrcClient.library().folder.resolve(".cache/others"))) {
            for (Path f : (Iterable<Path>) s::iterator) {
                byte[] b = Files.readAllBytes(f);
                boolean plain;
                try {
                    dev.vrcavatars.core.model.VavFile.read(b, 1L << 30);
                    plain = true;
                } catch (java.io.IOException x) {
                    plain = false;
                }
                log("stored {} {} readable without key: {}", f.getFileName().toString().substring(0, 12), DownloadBar.size(b.length), plain);
            }
        } catch (java.io.IOException x) {
            log("no files {}", x.toString());
        }
    }
}
