package dev.vrcavatars.client;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import dev.vrcavatars.VrcAvatars;
import dev.vrcavatars.core.convert.AvatarConverter;
import dev.vrcavatars.core.convert.UnsupportedAvatarException;
import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.VavFile;
import dev.vrcavatars.core.unity.UnityPackage;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/** The {@code avatars} folder and the converted copies kept beside it. */
public final class AvatarLibrary {
    /** Raise when conversion output changes, so cached avatars are rebuilt. */
    private static final int VERSION = 6;
    private static final int SIZE_LIMIT = 24 << 20;

    public static final class Source {
        public final Path file;
        private final String key;
        /** Avatars inside; null until converted. */
        public volatile List<Known> avatars;
        public volatile boolean busy;
        public volatile String step = "";
        public volatile float progress;
        /** Translation key of what went wrong, or null. */
        public volatile String error;

        Source(Path file, String key) {
            this.file = file;
            this.key = key;
        }

        public String title() {
            String n = file.getFileName().toString();
            return n.substring(0, n.length() - ".unitypackage".length());
        }
    }

    /** {@code id} names the avatar inside its Unity package, so it survives rebuilding, renaming and mod updates; {@code hash} is the converted file. */
    public record Known(String name, String hash, String id) {
    }

    public final Path folder;
    private final Path cache;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "avatar-library");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });
    private volatile List<Source> sources = List.of();
    private final Map<String, List<Known>> index = new ConcurrentHashMap<>();
    /** Hashes known to exist, to avoid asking the disk every frame. */
    private final java.util.Set<String> present = ConcurrentHashMap.newKeySet();
    private final Map<String, CompletableFuture<AvatarModel>> loaded = new HashMap<>();

    public AvatarLibrary(Path folder) {
        this.folder = folder;
        cache = folder.resolve(".cache");
        try {
            Files.createDirectories(cache);
            Path i = cache.resolve("index.json");
            if (Files.exists(i)) {
                Map<String, List<Known>> m = new Gson().fromJson(Files.readString(i), new TypeToken<Map<String, List<Known>>>() { }.getType());
                if (m != null) index.putAll(m);
            }
        } catch (IOException | JsonParseException e) {
            VrcAvatars.LOG.warn("Avatar cache index could not be read, starting over", e);
        }
        scan();
    }

    public List<Source> sources() {
        return sources;
    }

    /** Looks at the folder again. */
    public void scan() {
        List<Source> found = new ArrayList<>();
        try (Stream<Path> s = Files.walk(folder, 3)) {
            for (Path p : (Iterable<Path>) s.sorted()::iterator) {
                if (p.startsWith(cache) || !p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".unitypackage") || !Files.isRegularFile(p)) continue;
                String key = VERSION + "|" + p.getFileName() + "|" + Files.size(p) + "|" + Files.getLastModifiedTime(p).toMillis();
                Source old = sources.stream().filter(o -> o.key.equals(key)).findFirst().orElse(null);
                Source n = old != null ? old : new Source(p, key);
                if (n.avatars == null) {
                    List<Known> k = index.get(key);
                    if (k != null && !k.isEmpty() && k.stream().allMatch(a -> a.id != null && a.hash != null && a.hash.matches("[0-9a-f]{64}") && Files.exists(file(a.hash)))) n.avatars = k;
                }
                found.add(n);
            }
        } catch (IOException | java.io.UncheckedIOException e) {
            VrcAvatars.LOG.warn("Could not list {}", folder, e);
        }
        sources = List.copyOf(found);
    }

    /** Looks at the folder and reads every package that is new, in the background. */
    public void refresh() {
        scan();
        sources.forEach(this::convert);
    }

    /** The package being read right now, or null. */
    public Source current() {
        for (Source s : sources) if (s.busy) return s;
        return null;
    }

    /** Converted file for an avatar id, or empty. */
    public String hash(String id) {
        for (Source s : sources) if (s.avatars != null) for (Known k : s.avatars) if (k.id.equals(id)) return k.hash;
        return "";
    }

    /** Avatar id for a converted file; falls back to the hash itself. */
    public String id(String hash) {
        for (Source s : sources) if (s.avatars != null) for (Known k : s.avatars) if (k.hash.equals(hash)) return k.id;
        return hash;
    }

    private Path file(String hash) {
        return cache.resolve(hash + ".vav");
    }

    /** Reads a package and stores its avatars. Safe to call repeatedly. */
    public void convert(Source s) {
        synchronized (s) {
            if (s.busy || s.avatars != null) return;
            s.busy = true;
            s.error = null;
            s.progress = 0;
            s.step = "vrcavatars.step.waiting";
        }
        worker.execute(() -> {
            try {
                s.step = "vrcavatars.step.opening";
                UnityPackage pkg = UnityPackage.open(s.file);
                List<AvatarConverter.Candidate> c = AvatarConverter.candidates(pkg);
                if (c.isEmpty()) throw new UnsupportedAvatarException("vrcavatars.error.no_avatar", s.title());
                List<Known> out = new ArrayList<>();
                IOException failure = null;
                for (int i = 0; i < c.size(); i++) {
                    int n = i;
                    try {
                        byte[] data = null;
                        for (int size = 1024; size >= 256 && (data == null || data.length > SIZE_LIMIT); size /= 2)
                            data = VavFile.write(AvatarConverter.convert(pkg, c.get(i), (step, done) -> {
                                s.step = step;
                                s.progress = (n + done) / c.size();
                            }, size));
                        if (data.length > SIZE_LIMIT) throw new UnsupportedAvatarException("vrcavatars.error.too_large", s.title());
                        String hash = VavFile.hash(data);
                        store(hash, data);
                        out.add(new Known(c.get(i).name(), hash, c.get(i).prefabGuid() + ":" + c.get(i).descriptorId()));
                    } catch (IOException e) {
                        VrcAvatars.LOG.warn("Avatar {} in {} could not be converted", c.get(i).name(), s.file.getFileName(), e);
                        failure = e;
                    }
                }
                if (out.isEmpty() && failure != null) throw failure;
                index.put(s.key, out);
                Files.writeString(cache.resolve("index.json"), new Gson().toJson(index));
                s.avatars = List.copyOf(out);
            } catch (UnsupportedAvatarException e) {
                s.error = e.key;
            } catch (OutOfMemoryError e) {
                s.error = "vrcavatars.error.memory";
            } catch (Throwable e) {
                VrcAvatars.LOG.error("Could not read {}", s.file.getFileName(), e);
                s.error = "vrcavatars.error.damaged";
            } finally {
                s.busy = false;
            }
        });
    }

    public void store(String hash, byte[] data) throws IOException {
        Path tmp = cache.resolve(hash + ".tmp");
        Files.write(tmp, data);
        Files.move(tmp, file(hash), StandardCopyOption.REPLACE_EXISTING);
    }

    public boolean has(String hash) {
        if (present.contains(hash)) return true;
        boolean b = hash.matches("[0-9a-f]{64}") && Files.exists(file(hash));
        if (b) present.add(hash);
        return b;
    }

    public byte[] bytes(String hash) throws IOException {
        return Files.readAllBytes(file(hash));
    }

    /** Loads a converted avatar; the result is shared. Call from the main thread. */
    public CompletableFuture<AvatarModel> load(String hash) {
        CompletableFuture<AvatarModel> f = loaded.get(hash);
        if (f != null && !f.isCompletedExceptionally()) return f;
        f = CompletableFuture.supplyAsync(() -> {
            try {
                byte[] b = bytes(hash);
                if (!VavFile.hash(b).equals(hash)) {
                    Files.deleteIfExists(file(hash));
                    present.remove(hash);
                    throw new IOException("cached avatar is damaged");
                }
                return VavFile.read(b, VavFile.MAX_DECODED);
            } catch (IOException e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        }, net.minecraft.Util.backgroundExecutor());
        loaded.put(hash, f);
        return f;
    }

    /** Forgets models nobody shows any more. */
    public void keepOnly(java.util.Set<String> hashes) {
        loaded.keySet().removeIf(h -> !hashes.contains(h) && loaded.get(h).isDone());
    }
}
