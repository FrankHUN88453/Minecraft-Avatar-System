package dev.vrcavatars.core.unity;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * Read-only view of a .unitypackage (a gzipped tar of {@code guid/asset}, {@code guid/asset.meta}, {@code guid/pathname}).
 * Small text assets are kept from the first pass; large ones (textures, models) are streamed again on demand.
 * Paths inside the package are only ever used as labels, never as disk paths.
 */
public final class UnityPackage {
    public record Entry(String path, long size) {
        public String extension() {
            int dot = path.lastIndexOf('.');
            return dot < 0 ? "" : path.substring(dot + 1).toLowerCase(Locale.ROOT);
        }

        public String fileName() {
            return path.substring(path.lastIndexOf('/') + 1);
        }

        public String baseName() {
            String n = fileName();
            int dot = n.lastIndexOf('.');
            return dot < 0 ? n : n.substring(0, dot);
        }
    }

    private static final int KEEP_LIMIT = 6 << 20;
    private static final int MAX_ASSET = 768 << 20;
    private static final int MAX_META = 8 << 20;
    private static final Set<String> BINARY = Set.of("png", "jpg", "jpeg", "tga", "psd", "tif", "tiff", "exr", "hdr", "fbx", "blend",
            "dll", "wav", "mp3", "ogg", "shader", "cginc", "cs", "mp4");

    private final Path file;
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private final Map<String, byte[]> kept = new HashMap<>();
    private final Map<String, byte[]> metas = new HashMap<>();

    private UnityPackage(Path file) {
        this.file = file;
    }

    private interface Visitor {
        /** Returns false to stop early. */
        boolean visit(String guid, String part, long size, InputStream data) throws IOException;
    }

    public static UnityPackage open(Path file) throws IOException {
        UnityPackage p = new UnityPackage(file);
        Map<String, String> names = new LinkedHashMap<>();
        Map<String, Long> sizes = new HashMap<>();
        p.scan((guid, part, size, in) -> {
            switch (part) {
                case "pathname" -> names.put(guid, new String(readFully(in, size, 1 << 16), StandardCharsets.UTF_8).split("[\r\n]", 2)[0]);
                case "asset.meta" -> {
                    if (size <= MAX_META) p.metas.put(guid, readFully(in, size, MAX_META));
                }
                case "asset" -> {
                    sizes.put(guid, size);
                    if (size <= KEEP_LIMIT) p.kept.put(guid, readFully(in, size, KEEP_LIMIT));
                }
                default -> { }
            }
            return true;
        });
        names.forEach((guid, path) -> {
            Entry e = new Entry(path, sizes.getOrDefault(guid, -1L));
            p.entries.put(guid, e);
            if (BINARY.contains(e.extension())) p.kept.remove(guid);
        });
        if (p.entries.isEmpty()) throw new IOException("Not a Unity package: " + file.getFileName());
        return p;
    }

    public Map<String, Entry> entries() {
        return Collections.unmodifiableMap(entries);
    }

    public Path file() {
        return file;
    }

    /** Asset bytes, or null when the package has no such asset. */
    public byte[] read(String guid) throws IOException {
        byte[] k = kept.get(guid);
        return k != null ? k : readMany(Set.of(guid)).get(guid);
    }

    public byte[] readMeta(String guid) {
        return metas.get(guid);
    }

    public interface AssetConsumer {
        void accept(String guid, byte[] data) throws IOException;
    }

    /** Reads several assets in a single pass over the archive, handing them over one at a time. */
    public void forEach(Collection<String> guids, AssetConsumer to) throws IOException {
        Set<String> missing = new HashSet<>();
        for (String g : new HashSet<>(guids)) {
            byte[] k = kept.get(g);
            if (k != null) to.accept(g, k);
            else if (entries.containsKey(g) && entries.get(g).size() >= 0) missing.add(g);
        }
        if (missing.isEmpty()) return;
        scan((guid, part, size, in) -> {
            if (part.equals("asset") && missing.remove(guid)) to.accept(guid, readFully(in, size, MAX_ASSET));
            return !missing.isEmpty();
        });
    }

    public Map<String, byte[]> readMany(Collection<String> guids) throws IOException {
        Map<String, byte[]> out = new HashMap<>();
        forEach(guids, out::put);
        return out;
    }

    private void scan(Visitor v) throws IOException {
        try (InputStream in = new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file), 1 << 16), 1 << 16)) {
            byte[] h = new byte[512];
            String longName = null;
            while (true) {
                int n = in.readNBytes(h, 0, 512);
                if (n == 0) return;
                if (n < 512) throw new EOFException("Truncated package");
                if (h[0] == 0) return;
                long size = octal(h, 124, 12);
                char type = (char) h[156];
                String name = longName != null ? longName : cstr(h, 0, 100);
                longName = null;
                Bounded data = new Bounded(in, size);
                boolean go = true;
                if (type == 'L') {
                    longName = new String(readFully(data, size, 1 << 16), StandardCharsets.UTF_8).replace("\0", "");
                } else if (type == '0' || type == 0) {
                    while (name.startsWith("./")) name = name.substring(2);
                    int slash = name.indexOf('/');
                    if (slash > 0) go = v.visit(name.substring(0, slash), name.substring(slash + 1), size, data);
                }
                if (!go) return;
                data.drain();
                in.skipNBytes((512 - size % 512) % 512);
            }
        }
    }

    private static String cstr(byte[] b, int off, int len) {
        int e = off;
        while (e < off + len && b[e] != 0) e++;
        return new String(b, off, e - off, StandardCharsets.UTF_8);
    }

    private static long octal(byte[] b, int off, int len) throws IOException {
        long v = 0;
        for (int i = off; i < off + len; i++) {
            if (b[i] >= '0' && b[i] <= '7') v = v * 8 + (b[i] - '0');
            else if (b[i] != ' ' && b[i] != 0) throw new IOException("Damaged package header");
        }
        return v;
    }

    private static byte[] readFully(InputStream in, long size, int max) throws IOException {
        if (size > max) throw new IOException("Asset too large: " + size);
        byte[] b = in.readNBytes((int) size);
        if (b.length != size) throw new EOFException("Truncated package");
        return b;
    }

    private static final class Bounded extends InputStream {
        private final InputStream in;
        private long left;

        Bounded(InputStream in, long left) {
            this.in = in;
            this.left = left;
        }

        @Override
        public int read() throws IOException {
            if (left <= 0) return -1;
            int r = in.read();
            if (r >= 0) left--;
            return r;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (left <= 0) return -1;
            int r = in.read(b, off, (int) Math.min(len, left));
            if (r > 0) left -= r;
            return r;
        }

        void drain() throws IOException {
            in.skipNBytes(left);
            left = 0;
        }
    }
}
