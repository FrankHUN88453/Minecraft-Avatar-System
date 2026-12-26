package dev.vrcavatars.core;

import dev.vrcavatars.core.anim.*;
import dev.vrcavatars.core.convert.*;
import dev.vrcavatars.core.model.*;
import dev.vrcavatars.core.model.AvatarModel.*;
import dev.vrcavatars.core.unity.UnityPackage;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ConverterTest {
    private static AvatarModel archer;

    static synchronized AvatarModel archer() throws IOException {
        if (archer == null) archer = AvatarConverter.convert(UnityPackage.open(TestAvatars.archer()), (s, d) -> { }).get(0);
        return archer;
    }

    static Control control(AvatarModel m, String id) {
        return m.controls.stream().filter(c -> c.id.equals(id)).findFirst().orElseThrow(() -> new AssertionError("no control " + id));
    }

    static int part(AvatarModel m, String n) {
        for (int i = 0; i < m.parts.size(); i++) if (m.parts.get(i).name.equals(n)) return i;
        throw new AssertionError("no part " + n);
    }

    @Test void filter() {
        for (String s : List.of("DPS", "TVF-KnaughtyBoi", "_TPS_Orifice", "SPS plug", "Penetrator")) assertTrue(ContentFilter.object(s), s);
        for (String s : List.of("Jacket", "Steps", "Cockpit", "Maps", "Sheathed Katana")) assertFalse(ContentFilter.object(s), s);
        assertTrue(ContentFilter.menu("Kinks"));
        assertFalse(ContentFilter.clip("Assets/GoGo/Twerk/twerk_1.anim"));
        assertTrue(ContentFilter.cover("No Nipples"));
        assertTrue(ContentFilter.lowerGarment("Pants"));
        assertFalse(ContentFilter.lowerGarment("Pants_Straps"));
    }

    @Test void archerModel() throws IOException {
        long t = System.nanoTime();
        AvatarModel m = archer();
        System.out.printf("converted in %.1fs: %d nodes %d parts %d materials %d textures (%d KB) %d clips %d springs %d constraints, height %.2f%n", (System.nanoTime() - t) / 1e9, m.nodes.size(), m.parts.size(),
                m.materials.size(), m.textures.size(), m.textures.stream().mapToInt(x -> x.png().length).sum() / 1024, m.clips.size(), m.springs.size(), m.constraints.size(), m.height);
        for (Control c : m.controls) System.out.println(c.category + " " + c.kind + " " + c.id + " '" + c.label + "' def=" + c.def + " " + c.options.stream().map(o -> o.label() + "=" + o.value() + Arrays.toString(o.clips())).toList());
        System.out.println("parts " + m.parts.stream().map(p -> p.name + "/" + p.shapes.size()).toList());

        for (AvatarModel.Node n : m.nodes) assertFalse(ContentFilter.object(n.name), n.name);
        for (Clip c : m.clips) assertFalse(ContentFilter.clip(c.name), c.name);
        for (Part p : m.parts) for (Shape s : p.shapes) assertFalse(ContentFilter.shape(s.name) || ContentFilter.cover(s.name), s.name);
        for (Control c : m.controls) assertFalse(ContentFilter.menu(c.id + " " + c.label), c.id);

        Look on = Look.of(m, Map.of("Jacket", 0f)), off = Look.of(m, Map.of("Jacket", 1f));
        int jacket = part(m, "Jacket"), body = part(m, "Body");
        assertTrue(on.visible(m, jacket) != off.visible(m, jacket));
        int sh = m.parts.get(body).shape("Jacket On");
        assertEquals(1, Math.abs(on.shapes[body][sh] - off.shapes[body][sh]), 1e-3);

        Control bottoms = control(m, "Bottoms");
        assertEquals(Kind.CHOICE, bottoms.kind);
        for (Option o : bottoms.options) {
            Look l = Look.of(m, Map.of("Bottoms", o.value()));
            assertTrue(Arrays.stream(m.covers.get(0)).anyMatch(g -> l.visible(m, g)), o.label());
        }
        Look forced = Look.of(m, Map.of("part:Pants", 0f, "part:Jockstrap_jinatonic", 0f));
        assertTrue(Arrays.stream(m.covers.get(0)).anyMatch(g -> forced.visible(m, g)));

        Look hue = Look.of(m, Map.of("JacketHue", 0.5f / m.clips.get(control(m, "JacketHue").options.get(0).clips()[0]).length));
        assertEquals(0.272f, hue.props[jacket][MatProp.HUE], 0.01f);
        Look tail = Look.of(m, Map.of("TailS", 1f)), tail0 = Look.of(m, Map.of());
        assertTrue(tail.visible(m, part(m, "Tail")) != tail0.visible(m, part(m, "Tail")));
        assertTrue(tail.visible(m, part(m, "Tail Cyber")) != tail0.visible(m, part(m, "Tail Cyber")));
        assertTrue(m.height > 1.4 && m.height < 2.8, "height " + m.height);
    }

    static void mouth(AvatarModel m, String file) throws IOException {
        Mouth q = m.mouth;
        assertTrue(q.part >= 0 && q.speaks());
        Part p = m.parts.get(q.part);
        System.out.println(m.name + " speaks with " + p.name + ": " + Arrays.stream(q.visemes).mapToObj(v -> v < 0 ? "-" : p.shapes.get(v).name).toList());
        for (int v = dev.vrcavatars.core.voice.LipSync.AA; v < 15; v++) assertTrue(q.visemes[v] >= 0, "viseme " + v);
        HumanPose h = new HumanPose();
        List<BufferedImage> l = new ArrayList<>();
        for (int v : new int[]{0, 10, 11, 12, 13, 14}) l.add(Preview.render(m, v == 0 ? Map.of() : Map.of("shape:" + p.name + ":" + p.shapes.get(q.visemes[v]).name, 1f), h, 0, null, 0.3f, 1000, 1800).getSubimage(300, 0, 420, 420));
        new File("build/preview").mkdirs();
        ImageIO.write(Preview.row(l), "png", new File("build/preview/" + file));
    }

    @Test void archerMouth() throws IOException {
        mouth(archer(), "archer_mouth.png");
    }

    @Test void bonesFollowReferencesNotNames() throws IOException {
        AvatarModel m = archer();
        // the model calls this bone "Tail", like the mesh; Unity renamed it, so matching by name would hit the mesh object
        Part tail = m.parts.get(part(m, "Tail"));
        int hips = m.human[HumanBone.HIPS.ordinal()];
        for (int b : tail.bones) {
            assertNotEquals(tail.node, b, "bound to the mesh object");
            int n = b;
            while (n >= 0 && n != hips) n = m.nodes.get(n).parent;
            assertEquals(hips, n, m.nodes.get(b).name + " is part of the body");
        }
    }

    static String tree(List<MenuItem> l, String in) {
        StringBuilder b = new StringBuilder();
        for (MenuItem i : l) b.append(in).append(i.label().isEmpty() ? "(icon)" : i.label()).append(i.control().isEmpty() ? "" : "  -> " + i.control() + (i.set() ? "=" + i.value() : "")).append('\n').append(i.control().isEmpty() ? tree(i.items(), in + "    ") : "");
        return b.toString();
    }

    @Test void gogoLocoIsTheAvatarsOwnMenu() throws IOException {
        AvatarModel m = archer();
        System.out.println(tree(m.menu, "  "));
        assertEquals(List.of("Clothing", "Accs", "Body Options", "Colour Options", "Scythe", "Gogo Loco"), m.menu.stream().map(MenuItem::label).toList());
        Control c = control(m, "VRCEmote");
        Map<Float, String> clip = new HashMap<>();
        for (Option o : c.options) if (o.clips().length > 0) clip.put(o.value(), m.clips.get(o.clips()[0]).name);
        assertEquals("twerk_1", clip.get(1f));
        assertEquals("twerk_7", clip.get(8f));
        assertEquals("AFKPose_By_WetCat", clip.get(203f));
        assertEquals("S sit", clip.get(253f));
        assertEquals("C floor_relax", clip.get(244f));
        assertEquals("P laydown-side-stationary(ByGireison)", clip.get(243f));
        for (float v = 240; v <= 253; v++) assertTrue(clip.containsKey(v), "pose " + v + " of " + clip);
        for (float v : new float[]{0, 200, 201, 202, 255}) assertFalse(clip.containsKey(v), "value " + v + " only controls");
        control(m, "Go/Stationary");
        assertEquals(0, Look.of(m, Map.of()).height, 1e-4);
        assertEquals(-1, Look.of(m, Map.of("Go/Float", 0f)).height, 1e-3);
        assertTrue(Look.of(m, Map.of("Go/Float", 1f)).height > 1);
        assertTrue(m.controls.stream().noneMatch(x -> x.id.equals("pose")));
    }

    @Test void kyoko() throws IOException {
        AvatarModel m = AvatarConverter.convert(UnityPackage.open(TestAvatars.kyoko()), (s, d) -> { }).get(0);
        System.out.printf("KYOKO %d parts, %d KB textures, %d controls, %d springs, height %.2f, covers %s%n", m.parts.size(), m.textures.stream().mapToInt(x -> x.png().length).sum() / 1024, m.controls.size(), m.springs.size(), m.height,
                m.covers.stream().map(c -> Arrays.stream(c).mapToObj(i -> m.parts.get(i).name).toList()).toList());
        for (Control c : m.controls) System.out.println("  " + c.category + " " + c.kind + " " + c.id + " '" + c.label + "' " + c.options.stream().map(o -> o.label() + "=" + o.value()).toList());
        for (AvatarModel.Node n : m.nodes) assertFalse(ContentFilter.object(n.name), n.name);
        HumanPose p = new HumanPose();
        List<BufferedImage> l = new ArrayList<>();
        for (float yaw : new float[]{0, 0.8f, 2.4f}) l.add(Preview.render(m, Map.of(), p, 0, null, yaw, 420, 760));
        HumanPose sit = new HumanPose();
        control(m, "VRCEmote").options.stream().filter(o -> o.value() == 253).findFirst().ifPresent(o -> sit.muscles(m.clips.get(o.clips()[0]), 0, 0));
        l.add(Preview.render(m, Map.of(), sit, 0, null, 0.8f, 420, 760));
        new File("build/preview").mkdirs();
        ImageIO.write(Preview.row(l), "png", new File("build/preview/kyoko.png"));
        assertEquals(2, m.covers.size());
        mouth(m, "kyoko_mouth.png");
    }

    @Test void pictures() throws IOException {
        AvatarModel m = archer();
        File dir = new File("build/preview");
        dir.mkdirs();
        HumanPose p = new HumanPose();
        List<BufferedImage> l = new ArrayList<>();
        for (float yaw : new float[]{0, 0.8f, 2.4f}) l.add(Preview.render(m, Map.of(), p, 0, null, yaw, 420, 760));
        l.add(Preview.render(m, Map.of("Jacket", 1f, "Visor", 1f, "TailS", 1f, "Robo", 1f, "Hairs", 1f, "BodyEMB", 1f, "HairEMB", 1f, "ObjectToggleSword", 1f), p, 0, null, 0.5f, 420, 760));
        l.add(Preview.render(m, Map.of("ObjectToggleSword", 103f), p, 0, null, 2.6f, 420, 760));
        l.add(Preview.render(m, Map.of("ObjectToggleSword", 1f, "Robo", 1f), p, 0, null, 2.6f, 420, 760));
        l.add(Preview.render(m, Map.of("Jacket", 1f, "Robo", 1f), p, 0, null, -0.9f, 420, 760));
        ImageIO.write(Preview.row(l), "png", new File(dir, "archer_look.png"));
        l.clear();
        List<Option> poses = control(m, "VRCEmote").options.stream().filter(o -> o.clips().length > 0).toList();
        for (int i = 0; i < poses.size(); i++) {
            HumanPose h = new HumanPose();
            h.muscles(m.clips.get(poses.get(i).clips()[0]), 0.4f, 0);
            BufferedImage b = Preview.render(m, Map.of(), h, 0, null, 0.7f, 240, 400);
            b.getGraphics().drawString(poses.get(i).label(), 4, 14);
            l.add(b);
        }
        List<BufferedImage> rows = new ArrayList<>();
        int n = 9;
        BufferedImage sheet = new BufferedImage(240 * n, 400 * ((l.size() + n - 1) / n), BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < l.size(); i++) sheet.getGraphics().drawImage(l.get(i), i % n * 240, i / n * 400, null);
        ImageIO.write(sheet, "png", new File(dir, "archer_poses.png"));
    }
}
