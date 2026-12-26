package dev.vrcavatars.client;

import dev.vrcavatars.client.gui.PictureFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;

class ClientSettingsTest {
    @TempDir Path dir;

    @Test void everythingSurvivesARestart() throws IOException {
        Path f = dir.resolve("config/settings.json");
        ClientSettings a = new ClientSettings();
        a.selected = "prefab:1";
        a.of("prefab:1").put("Jacket", 1f);
        a.of("prefab:2").put("Jacket", 0.25f);
        RadialMenu root = new RadialMenu("", "", RadialMenu.Type.MENU), sub = new RadialMenu("Saját őű", "file:kép.png", RadialMenu.Type.MENU), item = new RadialMenu("Kabát", "item:minecraft:stone", RadialMenu.Type.SET);
        item.control = "Jacket";
        item.value = 1;
        sub.items.add(item);
        root.items.add(sub);
        a.menus.put("prefab:1", root);
        a.save(f);
        ClientSettings b = ClientSettings.load(f);
        assertEquals("prefab:1", b.selected);
        assertEquals(1f, b.of("prefab:1").get("Jacket"));
        assertEquals(0.25f, b.of("prefab:2").get("Jacket"));
        RadialMenu s = b.menus.get("prefab:1").items.get(0);
        assertEquals("Saját őű", s.label);
        assertEquals("file:kép.png", s.icon);
        assertEquals(RadialMenu.Type.SET, s.items.get(0).type);
        assertEquals("Jacket", s.items.get(0).control);
        assertFalse(b.share, "sharing is opt-in");
    }

    @Test void damagedFileIsKeptAndDefaultsUsed() throws IOException {
        Path f = dir.resolve("settings.json");
        Files.writeString(f, "{ \"selected\": [oops");
        assertEquals("", ClientSettings.load(f).selected);
        assertTrue(Files.exists(dir.resolve("settings.json.bak")));
        Files.writeString(f, "{\"values\":{\"a\":null},\"menus\":{\"a\":{\"type\":\"NOPE\",\"items\":[null,{}]}},\"hidden\":null}");
        ClientSettings s = ClientSettings.load(f);
        assertNotNull(s.hidden);
        assertEquals(RadialMenu.Type.MENU, s.menus.get("a").type);
        assertEquals(1, s.menus.get("a").items.size());
    }

    @Test void picturesBecomeSmallSquareIcons() throws IOException {
        Path p = dir.resolve("Nagy kép.jpg");
        ImageIO.write(new BufferedImage(3000, 1000, BufferedImage.TYPE_INT_RGB), "jpg", p.toFile());
        String a = PictureFile.store(p, dir.resolve("icons")), b = PictureFile.store(p, dir.resolve("icons"));
        assertEquals("Nagy kép.png", a);
        assertNotEquals(a, b);
        BufferedImage im = ImageIO.read(dir.resolve("icons").resolve(a).toFile());
        assertEquals(128, im.getWidth());
        assertEquals(128, im.getHeight());
        Path bad = dir.resolve("x.png");
        Files.writeString(bad, "no picture");
        assertThrows(IOException.class, () -> PictureFile.store(bad, dir.resolve("icons")));
    }
}
