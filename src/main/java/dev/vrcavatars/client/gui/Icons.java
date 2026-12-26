package dev.vrcavatars.client.gui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.vrcavatars.VrcAvatars;
import dev.vrcavatars.client.VrcClient;
import dev.vrcavatars.core.model.AvatarModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Pictures for the radial menu: Minecraft items, the avatar's own icons or the player's PNG files. */
public final class Icons {
    private static final int LIMIT = 256;
    private static final Map<String, ResourceLocation> LOADED = new HashMap<>();
    private static final ResourceLocation MISSING = new ResourceLocation(VrcAvatars.ID, "missing");
    private static int next;

    public static Path folder() {
        return VrcClient.library().folder.resolve("icons");
    }

    /** File names in avatars/icons. */
    public static List<String> files() {
        List<String> out = new ArrayList<>();
        try {
            Files.createDirectories(folder());
            try (Stream<Path> s = Files.list(folder())) {
                s.map(p -> p.getFileName().toString()).filter(n -> n.toLowerCase(java.util.Locale.ROOT).endsWith(".png")).sorted().limit(500).forEach(out::add);
            }
        } catch (IOException e) {
            VrcAvatars.LOG.warn("Could not list icons", e);
        }
        return out;
    }

    public static void draw(GuiGraphics g, String icon, AvatarModel m, String hash, int cx, int cy, int size) {
        if (icon.startsWith("item:")) {
            ResourceLocation id = ResourceLocation.tryParse(icon.substring(5));
            ItemStack s = id == null || !BuiltInRegistries.ITEM.containsKey(id) ? new ItemStack(Items.PAPER) : new ItemStack(BuiltInRegistries.ITEM.get(id));
            g.pose().pushPose();
            g.pose().translate(cx, cy, 0);
            g.pose().scale(size / 16f, size / 16f, 1);
            g.renderItem(s, -8, -8);
            g.pose().popPose();
            return;
        }
        ResourceLocation t = texture(icon, m, hash);
        if (t == null) return;
        RenderSystem.enableBlend();
        g.blit(t, cx - size / 2, cy - size / 2, size, size, 0, 0, 1, 1, 1, 1);
        RenderSystem.disableBlend();
    }

    private static ResourceLocation texture(String icon, AvatarModel m, String hash) {
        String key = icon.startsWith("avatar:") ? hash + icon : icon;
        ResourceLocation r = LOADED.get(key);
        if (r != null) return r == MISSING ? null : r;
        r = MISSING;
        try {
            byte[] png = null;
            if (icon.startsWith("avatar:") && m != null) {
                int i = Integer.parseInt(icon.substring(7));
                if (i >= 0 && i < m.icons.size()) png = m.icons.get(i).png();
            } else if (icon.startsWith("file:")) {
                Path p = folder().resolve(icon.substring(5)).normalize();
                if (p.getParent().equals(folder().normalize()) && Files.size(p) < 8 << 20) png = Files.readAllBytes(p);
            }
            if (png != null) {
                NativeImage im = NativeImage.read(new ByteArrayInputStream(png));
                DynamicTexture d = new DynamicTexture(im);
                d.setFilter(true, false);
                r = Minecraft.getInstance().getTextureManager().register("vrcavatars_icon_" + next++, d);
            }
        } catch (IOException | RuntimeException e) {
            VrcAvatars.LOG.debug("Icon {} not usable", icon, e);
        }
        LOADED.put(key, r);
        return r == MISSING ? null : r;
    }

    /** Releases everything when a lot has piled up. */
    public static void trim() {
        if (LOADED.size() > LIMIT) clear();
    }

    public static void clear() {
        for (ResourceLocation r : LOADED.values()) if (r != MISSING) Minecraft.getInstance().getTextureManager().release(r);
        LOADED.clear();
    }

    private Icons() {
    }
}
