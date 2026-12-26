package dev.vrcavatars.client.gui;

import dev.vrcavatars.VrcAvatars;
import net.minecraft.client.Minecraft;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/** Lets the player pick a picture with the system's own file window and copies it, made small, into avatars/icons. */
public final class PictureFile {
    private static final int SIZE = 128;
    private static volatile boolean open;

    /** {@code done} runs on the game thread with the icon's file name, or null when the picture is unusable. Not called on cancel. */
    static void choose(String title, Consumer<String> done) {
        if (open) return;
        open = true;
        Thread t = new Thread(() -> {
            try {
                String path;
                try (MemoryStack s = MemoryStack.stackPush()) {
                    PointerBuffer f = s.mallocPointer(5);
                    for (String x : new String[]{"*.png", "*.jpg", "*.jpeg", "*.bmp", "*.gif"}) f.put(s.UTF8(x));
                    // the dialog library rejects quotes in titles
                    path = TinyFileDialogs.tinyfd_openFileDialog(title.replaceAll("[\"'`$\\\\]", ""), "", f.flip(), "PNG, JPG, BMP, GIF", false);
                }
                if (path == null) return;
                String name = null;
                try {
                    name = store(Path.of(path), Icons.folder());
                } catch (IOException | RuntimeException e) {
                    VrcAvatars.LOG.warn("Picture could not be used", e);
                }
                String n = name;
                Minecraft.getInstance().execute(() -> done.accept(n));
            } finally {
                open = false;
            }
        }, "picture-dialog");
        t.setDaemon(true);
        t.start();
    }

    public static String store(Path from, Path folder) throws IOException {
        if (Files.size(from) > 64 << 20) throw new IOException("picture too large");
        BufferedImage im = ImageIO.read(from.toFile());
        if (im == null) throw new IOException("not a picture");
        int w = im.getWidth(), h = im.getHeight();
        // shrink in halves first: a single big step would look rough
        while (Math.max(w, h) > SIZE * 2) {
            w = Math.max(1, w / 2);
            h = Math.max(1, h / 2);
            im = scaled(im, w, h, w, h);
        }
        double k = Math.min(1, SIZE / (double) Math.max(w, h));
        int nw = Math.max(1, (int) Math.round(w * k)), nh = Math.max(1, (int) Math.round(h * k)), side = Math.max(nw, nh);
        BufferedImage out = scaled(im, side, side, nw, nh);
        Files.createDirectories(folder);
        String base = from.getFileName().toString().replaceAll("\\.[^.]*$", "").replaceAll("[^\\p{L}\\p{N} ._-]", "_").trim();
        if (base.isEmpty() || base.startsWith(".")) base = "icon";
        if (base.length() > 60) base = base.substring(0, 60);
        Path to = folder.resolve(base + ".png");
        for (int i = 2; Files.exists(to); i++) to = folder.resolve(base + " " + i + ".png");
        ImageIO.write(out, "png", to.toFile());
        return to.getFileName().toString();
    }

    /** Draws the picture at nw x nh in the middle of a transparent w x h canvas. */
    private static BufferedImage scaled(BufferedImage im, int w, int h, int nw, int nh) {
        BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = o.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(im, (w - nw) / 2, (h - nh) / 2, nw, nh, null);
        g.dispose();
        return o;
    }

    private PictureFile() {
    }
}
