package dev.vrcavatars.core;

import dev.vrcavatars.core.unity.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class UnityPackageTest {
    @TempDir Path dir;

    static byte[] tar(Map<String, byte[]> files) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (var e : files.entrySet()) {
            byte[] h = new byte[512];
            byte[] n = e.getKey().getBytes(StandardCharsets.UTF_8);
            System.arraycopy(n, 0, h, 0, n.length);
            byte[] sz = String.format("%011o", e.getValue().length).getBytes();
            System.arraycopy(sz, 0, h, 124, sz.length);
            h[156] = '0';
            o.write(h);
            o.write(e.getValue());
            o.write(new byte[(512 - e.getValue().length % 512) % 512]);
        }
        o.write(new byte[1024]);
        return o.toByteArray();
    }

    Path pack(Map<String, byte[]> files) throws IOException {
        Path p = dir.resolve("a.unitypackage");
        try (OutputStream o = new GZIPOutputStream(Files.newOutputStream(p))) { o.write(tar(files)); }
        return p;
    }

    @Test void listsAndReads() throws IOException {
        Map<String, byte[]> f = new LinkedHashMap<>();
        f.put("aa/asset", "hello".getBytes());
        f.put("aa/pathname", "Assets/x.mat\n00".getBytes());
        f.put("./bb/asset", new byte[700]);
        f.put("./bb/pathname", "../../evil.png".getBytes());
        UnityPackage p = UnityPackage.open(pack(f));
        assertEquals("Assets/x.mat", p.entries().get("aa").path());
        assertEquals("../../evil.png", p.entries().get("bb").path());
        assertEquals("hello", new String(p.read("aa")));
        assertEquals(700, p.read("bb").length);
        assertNull(p.read("cc"));
    }

    @Test void truncatedIsIoException() throws IOException {
        byte[] t = tar(Map.of("aa/asset", new byte[4000]));
        Path p = dir.resolve("t.unitypackage");
        try (OutputStream o = new GZIPOutputStream(Files.newOutputStream(p))) { o.write(t, 0, 2000); }
        assertThrows(IOException.class, () -> UnityPackage.open(p));
        Files.writeString(p, "not gzip at all");
        assertThrows(IOException.class, () -> UnityPackage.open(p));
    }

    @Test void yaml() {
        String y = """
                %YAML 1.1
                %TAG !u! tag:unity3d.com,2011:
                --- !u!114 &-42 stripped
                MonoBehaviour:
                  m_Name: some long
                    name
                  ref: {fileID: -7, guid: abc,
                    type: 2}
                  empty:
                  arr: []
                  list:
                  - a: 1
                    b: {x: 0.5, y: -2}
                  - a: 2
                    sub:
                    - q
                  'odd key': 'it''s: ok'
                  uni: "\\u3042b"
                --- !u!1 &5
                GameObject:
                  m_IsActive: 1
                """;
        List<UnityObject> l = UnityYaml.parse(y.getBytes(StandardCharsets.UTF_8));
        assertEquals(2, l.size());
        UnityObject o = l.get(0);
        assertEquals(-42, o.fileId());
        assertTrue(o.stripped());
        assertEquals("some long name", UnityYaml.str(o.data(), "m_Name"));
        assertEquals(-7, UnityYaml.id(o.data().get("ref")));
        assertEquals("2", UnityYaml.str(o.data(), "ref", "type"));
        List<Object> li = UnityYaml.list(o.data().get("list"));
        assertEquals(2, li.size());
        assertEquals(-2f, UnityYaml.num(li.get(0), 0, "b", "y"));
        assertEquals("q", UnityYaml.list(UnityYaml.path(li.get(1), "sub")).get(0));
        assertEquals("it's: ok", UnityYaml.str(o.data(), "odd key"));
        assertEquals("\u3042b", UnityYaml.str(o.data(), "uni"));
        assertEquals("1", UnityYaml.str(l.get(1).data(), "m_IsActive"));
    }

    @Test void archer() throws IOException {
        UnityPackage p = UnityPackage.open(TestAvatars.archer());
        assertEquals(459, p.entries().size());
    }
}
