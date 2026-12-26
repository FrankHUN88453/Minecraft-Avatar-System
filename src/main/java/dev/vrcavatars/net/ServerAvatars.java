package dev.vrcavatars.net;

import dev.vrcavatars.VrcAvatars;
import dev.vrcavatars.core.model.VavFile;
import dev.vrcavatars.core.net.AvatarCrypt;
import dev.vrcavatars.core.net.AvatarTransfer;
import dev.vrcavatars.core.net.SendWindow;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Server side: knows who wears what, keeps the encrypted files and passes them on. A file is only requested from its owner once somebody
 * needs it. All state is touched on the server thread only; disk and checks run in the background.
 */
public final class ServerAvatars {
    private static final class State {
        Network.Wear wear;
        Map<String, Float> pending;
        /** Files this player is waiting for, first one being sent. */
        final Deque<String> queue = new ArrayDeque<>();
        int next;
        double budget;
        AvatarTransfer.Receiver upload;
        long asked;
        final SendWindow window = new SendWindow();
    }

    private static final Map<UUID, State> players = new HashMap<>();
    /** Files being read from disk or ready to be sent. */
    private static final Map<String, byte[]> ready = new HashMap<>();
    private static final Set<String> loading = new HashSet<>();
    /** Uploads by file, until they are stored. */
    private static final Map<String, AvatarTransfer.Receiver> uploads = new HashMap<>();
    private static MinecraftServer current;

    private static Path file(MinecraftServer s, String hash) {
        return s.getWorldPath(LevelResource.ROOT).resolve("vrcavatars").resolve(hash + ".vrca");
    }

    private static State state(ServerPlayer p) {
        current = p.server;
        return players.computeIfAbsent(p.getUUID(), k -> new State());
    }

    @SubscribeEvent
    public static void onJoin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !Network.has(p) || !ServerConfig.ENABLED.get()) return;
        players.remove(p.getUUID());
        state(p);
        Network.to(p, new Network.Hello(ServerConfig.maxBytes(), ServerConfig.UPLOAD_KIB.get() * 1024));
        players.forEach((id, s) -> {
            if (s.wear != null && !id.equals(p.getUUID())) Network.to(p, worn(id, s.wear));
        });
    }

    @SubscribeEvent
    public static void onLeave(PlayerEvent.PlayerLoggedOutEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        State s = players.remove(p.getUUID());
        if (s != null) drop(s);
        if (s != null && s.wear != null) others(p, none(p.getUUID()));
    }

    @SubscribeEvent
    public static void onStop(ServerStoppedEvent e) {
        players.clear();
        ready.clear();
        loading.clear();
        uploads.clear();
        current = null;
    }

    private static Network.Worn worn(UUID id, Network.Wear w) {
        return new Network.Worn(id, w.hash(), w.size(), w.key(), w.values());
    }

    private static Network.Worn none(UUID id) {
        return new Network.Worn(id, "", 0, new byte[0], Map.of());
    }

    private static void others(ServerPlayer from, Object m) {
        for (ServerPlayer p : from.server.getPlayerList().getPlayers()) if (p != from) Network.to(p, m);
    }

    /** Gives up a running upload. Whoever was receiving it starts over with the next copy, or keeps the vanilla look. */
    private static void drop(State s) {
        if (s.upload == null) return;
        String h = s.upload.hash;
        uploads.remove(h, s.upload);
        s.upload = null;
        s.asked = 0;
        for (Map.Entry<UUID, State> x : players.entrySet()) if (h.equals(x.getValue().queue.peek()) && x.getValue().next > 0) {
            x.getValue().queue.poll();
            x.getValue().next = 0;
            ServerPlayer p = current == null ? null : current.getPlayerList().getPlayer(x.getKey());
            if (p != null) Network.to(p, new Network.Part(h, -1, new byte[0]));
        }
    }

    static void wear(ServerPlayer p, Network.Wear w) {
        if (!ServerConfig.ENABLED.get()) return;
        State s = state(p);
        drop(s);
        s.pending = null;
        if (w.hash().isEmpty()) {
            if (s.wear != null) others(p, none(p.getUUID()));
            s.wear = null;
            return;
        }
        if (!AvatarTransfer.validHash(w.hash()) || w.key().length != AvatarCrypt.KEY || w.size() <= 0) return;
        if (w.size() > ServerConfig.maxBytes()) {
            Network.to(p, new Network.Refused("vrcavatars.net.too_large"));
            return;
        }
        s.wear = w;
        others(p, worn(p.getUUID(), w));
    }

    static void values(ServerPlayer p, Map<String, Float> v) {
        State s = players.get(p.getUUID());
        if (s != null && s.wear != null) s.pending = v;
    }

    static void want(ServerPlayer p, String hash) {
        // only files somebody here is wearing
        if (!ServerConfig.ENABLED.get() || players.values().stream().noneMatch(s -> s.wear != null && s.wear.hash().equals(hash))) return;
        State s = state(p);
        if (!s.queue.contains(hash) && s.queue.size() < 256) s.queue.add(hash);
    }

    static void got(ServerPlayer p) {
        State s = players.get(p.getUUID());
        if (s != null) s.window.confirmed(System.currentTimeMillis());
    }

    static void part(ServerPlayer p, Network.Part m) {
        // confirmed even when it is no longer wanted: the sender only counts what is under way
        Network.to(p, new Network.Got(m.hash(), m.index()));
        State s = players.get(p.getUUID());
        if (s == null || s.upload == null || !s.upload.hash.equals(m.hash()) || s.wear == null) return;
        try {
            if (!s.upload.accept(m.index(), m.data())) return;
        } catch (IOException e) {
            VrcAvatars.LOG.warn("Avatar upload of {} failed: {}", p.getGameProfile().getName(), e.getMessage());
            uploads.remove(s.upload.hash, s.upload);
            s.upload = null;
            return;
        }
        AvatarTransfer.Receiver r = s.upload;
        byte[] key = s.wear.key();
        s.upload = null;
        loading.add(r.hash);
        MinecraftServer server = p.server;
        Path to = file(server, r.hash);
        long limit = (long) ServerConfig.STORAGE_MIB.get() << 20;
        Util.ioPool().execute(() -> {
            byte[] data = null;
            try {
                data = r.finish();
                // nobody should receive a file that would break their game
                VavFile.read(AvatarCrypt.decrypt(data, key), VavFile.MAX_DECODED);
                Files.createDirectories(to.getParent());
                Path tmp = to.resolveSibling(r.hash + ".tmp");
                Files.write(tmp, data);
                Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING);
                trim(to.getParent(), limit, to);
            } catch (IOException | RuntimeException e) {
                VrcAvatars.LOG.warn("Avatar of {} was rejected", p.getGameProfile().getName(), e);
                data = null;
            }
            byte[] good = data;
            server.execute(() -> {
                loading.remove(r.hash);
                uploads.remove(r.hash, r);
                if (good != null) ready.put(r.hash, good);
                else {
                    State now = players.get(p.getUUID());
                    if (now != null && now.wear != null && now.wear.hash().equals(r.hash)) {
                        now.wear = null;
                        others(p, none(p.getUUID()));
                        Network.to(p, new Network.Refused("vrcavatars.net.rejected"));
                    }
                }
            });
        });
    }

    /** Deletes the files unused for longest until the rest fits. */
    static void trim(Path dir, long limit, Path keep) throws IOException {
        List<Path> files;
        try (Stream<Path> l = Files.list(dir)) {
            files = new ArrayList<>(l.filter(f -> f.toString().endsWith(".vrca")).toList());
        }
        long total = 0;
        for (Path f : files) total += Files.size(f);
        files.sort(Comparator.comparingLong(f -> f.toFile().lastModified()));
        for (Path f : files) {
            if (total <= limit) return;
            if (f.equals(keep)) continue;
            total -= Files.size(f);
            Files.deleteIfExists(f);
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || players.isEmpty() || current == null || !ServerConfig.ENABLED.get()) return;
        MinecraftServer server = current;
        int tick = server.getTickCount();
        Set<String> needed = new HashSet<>();
        for (Map.Entry<UUID, State> x : players.entrySet()) {
            ServerPlayer p = server.getPlayerList().getPlayer(x.getKey());
            State s = x.getValue();
            if (p == null) continue;
            if (s.pending != null && tick % 2 == 0) {
                Network.Wear w = s.wear;
                s.wear = new Network.Wear(w.hash(), w.size(), w.key(), s.pending);
                others(p, new Network.PlayerValues(x.getKey(), s.pending));
                s.pending = null;
            }
            send(server, p, s);
            needed.addAll(s.queue);
        }
        ready.keySet().removeIf(h -> !needed.contains(h));
    }

    private static void send(MinecraftServer server, ServerPlayer p, State s) {
        long now = System.currentTimeMillis();
        if (s.window.stuck(now)) s.window.reset();
        double rate = ServerConfig.DOWNLOAD_KIB.get() * 1024 / 20.0;
        s.budget = Math.min(s.budget + rate, Math.max(rate, AvatarTransfer.PART) * 2);
        while (!s.queue.isEmpty()) {
            String h = s.queue.peek();
            byte[] data = ready.get(h);
            // parts are passed on while the owner is still uploading; receivers check the whole file themselves
            AvatarTransfer.Receiver running = data == null ? uploads.get(h) : null;
            if (data == null && (running == null || s.next >= running.count())) {
                if (running == null) fetch(server, h);
                // another file may already be there
                if (s.next == 0 && s.queue.size() > 1 && s.queue.stream().anyMatch(ready::containsKey)) {
                    s.queue.add(s.queue.poll());
                    continue;
                }
                return;
            }
            if (s.budget < AvatarTransfer.PART || !s.window.open()) return;
            byte[] part = data != null ? AvatarTransfer.part(data, s.next) : running.get(s.next);
            int total = AvatarTransfer.parts(data != null ? data.length : running.size());
            s.budget -= part.length;
            Network.to(p, new Network.Part(h, s.next, part));
            s.window.sent(now);
            if (++s.next >= total) {
                s.queue.poll();
                s.next = 0;
            }
        }
    }

    /** Gets a file into memory: from disk, or else from someone wearing it. */
    private static void fetch(MinecraftServer server, String h) {
        if (loading.contains(h)) return;
        Path f = file(server, h);
        if (Files.exists(f)) {
            loading.add(h);
            Util.ioPool().execute(() -> {
                byte[] d = null;
                try {
                    d = Files.readAllBytes(f);
                    if (VavFile.hash(d).equals(h)) Files.setLastModifiedTime(f, FileTime.fromMillis(System.currentTimeMillis()));
                    else {
                        d = null;
                        Files.deleteIfExists(f);
                    }
                } catch (IOException e) {
                    VrcAvatars.LOG.warn("Stored avatar unreadable", e);
                    try {
                        Files.deleteIfExists(f);
                    } catch (IOException ignored) {
                        // it will be uploaded again and replaced
                    }
                }
                byte[] data = d;
                server.execute(() -> {
                    loading.remove(h);
                    if (data != null) ready.put(h, data);
                });
            });
            return;
        }
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, State>> it = players.entrySet().stream().filter(x -> x.getValue().wear != null && x.getValue().wear.hash().equals(h)).iterator();
        ServerPlayer from = null;
        State best = null;
        while (it.hasNext()) {
            Map.Entry<UUID, State> x = it.next();
            // an upload is running; give it time as long as parts keep coming
            if (x.getValue().upload != null && now - x.getValue().asked < 600_000) return;
            ServerPlayer p = server.getPlayerList().getPlayer(x.getKey());
            if (p != null && now - x.getValue().asked > 5_000) {
                from = p;
                best = x.getValue();
            }
        }
        if (from == null) return;
        try {
            best.upload = new AvatarTransfer.Receiver(h, best.wear.size(), ServerConfig.maxBytes());
            best.asked = now;
            uploads.put(h, best.upload);
            Network.to(from, new Network.Ask(h));
        } catch (IOException e) {
            best.wear = null;
        }
    }

    private ServerAvatars() {
    }
}
