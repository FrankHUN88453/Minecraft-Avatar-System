package dev.vrcavatars.net;

import dev.vrcavatars.VrcAvatars;
import dev.vrcavatars.client.VrcClient;
import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.VavFile;
import dev.vrcavatars.core.net.AvatarCrypt;
import dev.vrcavatars.core.net.AvatarTransfer;
import dev.vrcavatars.core.net.SendWindow;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.stream.Stream;

/** Client side: announces the own avatar, uploads it when asked, and downloads those of others into an encrypted cache. */
public final class ClientAvatars {
    /** Another player's avatar on its way. Used on the game thread, except for the two volatile results. */
    public static final class Remote {
        public final String hash;
        public final int size;
        private final byte[] key;
        private AvatarTransfer.Receiver receiver;
        private boolean started;
        public volatile AvatarModel model;
        public volatile boolean failed;

        Remote(String hash, int size, byte[] key) {
            this.hash = hash;
            this.size = size;
            this.key = key;
        }

        public int received() {
            return receiver == null ? 0 : receiver.received();
        }

        /** Everything has arrived and is being unpacked. */
        public boolean unpacking() {
            return started && receiver == null;
        }
    }

    private static Network.Hello server;
    private static final Map<String, Remote> remotes = new HashMap<>();
    private static byte[] mine;
    private static String mineHash = "";
    private static int nextPart = -1;
    private static double budget;
    private static final SendWindow window = new SendWindow();
    private static boolean dirty;
    private static int ticks, generation;

    public static void init() {
        VrcClient.onAvatar = ClientAvatars::announce;
        VrcClient.onValues = () -> dirty = true;
    }

    private static Path folder() {
        return VrcClient.library().folder.resolve(".cache").resolve("others");
    }

    // ---- own avatar ----

    static void hello(Network.Hello h) {
        server = h;
        announce();
    }

    /** Percent of the running upload, or -1. */
    public static int uploading() {
        return mine == null || nextPart < 0 ? -1 : Math.min(100, nextPart * 100 / Math.max(1, AvatarTransfer.parts(mine.length)));
    }

    private static byte[] secret() throws IOException {
        Path f = Minecraft.getInstance().gameDirectory.toPath().resolve("config/vrcavatars/secret.key");
        if (Files.exists(f)) {
            try {
                byte[] b = HexFormat.of().parseHex(Files.readString(f).trim());
                if (b.length == AvatarCrypt.KEY) return b;
            } catch (IllegalArgumentException ignored) {
                // damaged: make a new one below
            }
        }
        byte[] b = new byte[AvatarCrypt.KEY];
        new SecureRandom().nextBytes(b);
        Files.createDirectories(f.getParent());
        Files.writeString(f, HexFormat.of().formatHex(b));
        return b;
    }

    /** Tells the server what is worn now, or that nothing is shared. */
    static void announce() {
        int now = ++generation;
        mine = null;
        mineHash = "";
        nextPart = -1;
        if (server == null) return;
        String hash = VrcClient.selected();
        if (!VrcClient.settings().share || hash.isEmpty() || !VrcClient.library().has(hash)) {
            Network.CHANNEL.sendToServer(new Network.Wear("", 0, new byte[0], Map.of()));
            return;
        }
        Util.backgroundExecutor().execute(() -> {
            try {
                byte[] key = AvatarCrypt.key(secret(), hash), data = AvatarCrypt.encrypt(VrcClient.library().bytes(hash), key);
                String h = VavFile.hash(data);
                Minecraft.getInstance().execute(() -> {
                    if (now != generation || server == null) return;
                    if (data.length > server.maxBytes()) {
                        refused("vrcavatars.net.too_large");
                        return;
                    }
                    mine = data;
                    mineHash = h;
                    dirty = false;
                    Network.CHANNEL.sendToServer(new Network.Wear(h, data.length, key, VrcClient.values(hash)));
                });
            } catch (IOException e) {
                VrcAvatars.LOG.warn("Own avatar could not be prepared for sharing", e);
            }
        });
    }

    static void upload(String hash) {
        if (mine == null || !mineHash.equals(hash)) return;
        nextPart = 0;
        budget = 0;
    }

    static void got() {
        window.confirmed(System.currentTimeMillis());
    }

    static void refused(String reason) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && reason.startsWith("vrcavatars.net.")) mc.player.displayClientMessage(Component.translatable(reason), false);
    }

    // ---- others ----

    static void worn(Network.Worn m) {
        if (m.hash().isEmpty()) {
            VrcClient.forget(m.player());
            return;
        }
        if (!AvatarTransfer.validHash(m.hash()) || m.key().length != AvatarCrypt.KEY || m.size() <= 0 || m.size() > (64 << 20) + 64) return;
        Remote r = remotes.get(m.hash());
        if (r == null || (r.failed && !java.util.Arrays.equals(r.key, m.key()))) remotes.put(m.hash(), r = new Remote(m.hash(), m.size(), m.key()));
        VrcClient.other(m.player(), r, m.values());
    }

    static void values(Network.PlayerValues m) {
        VrcClient.otherValues(m.player(), m.values());
    }

    /** Makes sure the avatar is on its way; called while its wearer is around and not hidden. */
    public static void ensure(Remote r) {
        if (r.started || r.model != null || r.failed || server == null) return;
        r.started = true;
        Path f = folder().resolve(r.hash + ".vrca");
        if (!Files.exists(f)) {
            request(r);
            return;
        }
        Util.backgroundExecutor().execute(() -> {
            try {
                byte[] d = Files.readAllBytes(f);
                if (!VavFile.hash(d).equals(r.hash)) throw new IOException("cached copy damaged");
                Files.setLastModifiedTime(f, FileTime.fromMillis(System.currentTimeMillis()));
                byte[] plain = AvatarCrypt.decrypt(d, r.key);
                r.model = VavFile.read(plain, VavFile.MAX_DECODED);
            } catch (IOException | RuntimeException e) {
                try {
                    Files.deleteIfExists(f);
                } catch (IOException ignored) {
                    // the download will overwrite it
                }
                Minecraft.getInstance().execute(() -> request(r));
            }
        });
    }

    private static void request(Remote r) {
        if (server == null) return;
        try {
            r.receiver = new AvatarTransfer.Receiver(r.hash, r.size, (64 << 20) + 64);
            Network.CHANNEL.sendToServer(new Network.Want(r.hash));
        } catch (IOException e) {
            r.failed = true;
        }
    }

    static void part(Network.Part m) {
        if (m.index() >= 0) Network.CHANNEL.sendToServer(new Network.Got(m.hash(), m.index()));
        Remote r = remotes.get(m.hash());
        if (r == null || r.receiver == null) return;
        if (m.index() < 0) {
            // the owner stopped halfway; ask again while the avatar is still worn by someone
            r.receiver = null;
            r.started = false;
            return;
        }
        try {
            if (!r.receiver.accept(m.index(), m.data())) return;
        } catch (IOException e) {
            VrcAvatars.LOG.warn("Avatar download failed: {}", e.getMessage());
            r.receiver = null;
            r.failed = true;
            return;
        }
        AvatarTransfer.Receiver done = r.receiver;
        r.receiver = null;
        Util.backgroundExecutor().execute(() -> {
            try {
                byte[] d = done.finish();
                byte[] plain = AvatarCrypt.decrypt(d, r.key);
                AvatarModel model = VavFile.read(plain, VavFile.MAX_DECODED);
                Files.createDirectories(folder());
                Path tmp = folder().resolve(r.hash + ".tmp");
                Files.write(tmp, d);
                Files.move(tmp, folder().resolve(r.hash + ".vrca"), StandardCopyOption.REPLACE_EXISTING);
                r.model = model;
            } catch (IOException | RuntimeException e) {
                VrcAvatars.LOG.warn("Downloaded avatar is unusable", e);
                r.failed = true;
            }
        });
    }

    /** Bytes used by downloaded avatars. */
    public static long cacheSize() {
        try (Stream<Path> s = Files.list(folder())) {
            return s.mapToLong(f -> f.toFile().length()).sum();
        } catch (IOException e) {
            return 0;
        }
    }

    /** Deletes the downloaded avatars. Those on screen stay until their wearers leave. */
    public static void clearCache() {
        try (Stream<Path> s = Files.list(folder())) {
            for (Path f : (Iterable<Path>) s::iterator) Files.deleteIfExists(f);
        } catch (IOException e) {
            VrcAvatars.LOG.warn("Avatar cache could not be emptied completely", e);
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || server == null || Minecraft.getInstance().getConnection() == null) return;
        ticks++;
        if (dirty && ticks % 2 == 0 && !mineHash.isEmpty()) {
            dirty = false;
            Network.CHANNEL.sendToServer(new Network.MyValues(VrcClient.values(VrcClient.selected())));
        }
        if (mine != null && nextPart >= 0) {
            double rate = server.uploadPerSecond() / 20.0;
            budget = Math.min(budget + rate, Math.max(rate, AvatarTransfer.PART) * 2);
            long now = System.currentTimeMillis();
            if (window.stuck(now)) window.reset();
            while (budget >= AvatarTransfer.PART && nextPart >= 0 && window.open()) {
                byte[] p = AvatarTransfer.part(mine, nextPart);
                budget -= p.length;
                Network.CHANNEL.sendToServer(new Network.Part(mineHash, nextPart, p));
                window.sent(now);
                if (++nextPart >= AvatarTransfer.parts(mine.length)) nextPart = -1;
            }
        }
        if (ticks % 200 == 0) {
            java.util.Set<String> used = new java.util.HashSet<>();
            VrcClient.others().values().forEach(w -> used.add(w.hash));
            remotes.keySet().removeIf(h -> !used.contains(h));
        }
    }

    @SubscribeEvent
    public static void onLeave(ClientPlayerNetworkEvent.LoggingOut e) {
        server = null;
        mine = null;
        mineHash = "";
        nextPart = -1;
        window.reset();
        generation++;
        // the keys go with them
        remotes.clear();
        VrcClient.forgetAll();
    }

    private ClientAvatars() {
    }
}
