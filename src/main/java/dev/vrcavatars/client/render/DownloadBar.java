package dev.vrcavatars.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.vrcavatars.client.VrcClient;
import dev.vrcavatars.client.gui.Text;
import dev.vrcavatars.net.ClientAvatars;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;

import java.util.Locale;

/** Floats above a player whose avatar is being downloaded and then loaded. */
public final class DownloadBar {
    private static final int LIGHT = 0xf000f0, WIDTH = 130;

    public static String amount(ClientAvatars.Remote r) {
        int percent = (int) (100L * r.received() / Math.max(1, r.size));
        return percent + "% (" + size(r.received()) + " / " + size(r.size) + ")";
    }

    public static String size(long bytes) {
        return bytes < 1 << 20 ? Math.round(bytes / 1024.0) + " KB" : String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0);
    }

    public static void draw(VrcClient.Worn w, Player p, PoseStack ps, MultiBufferSource buffers) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getEntityRenderDispatcher().distanceToSqr(p) > 48 * 48) return;
        Font f = mc.font;
        ps.pushPose();
        // clear of the name tag
        ps.translate(0, p.getBbHeight() + 1.15, 0);
        ps.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        ps.scale(-0.018f, -0.018f, 0.018f);
        Matrix4f m = ps.last().pose();
        boolean net = w.downloading();
        // once everything has arrived the bar simply stays full and only its caption changes
        float part = net ? Math.min(1, (float) w.remote.received() / Math.max(1, w.remote.size)) : 1;
        String top = net ? amount(w.remote) : w.remote == null ? "100%" : "100% (" + size(w.remote.size) + " / " + size(w.remote.size) + ")", below = Text.of(net ? "vrcavatars.net.downloading" : "vrcavatars.net.loading");
        int half = Math.max(WIDTH, Math.max(f.width(top) + 12, f.width(below)) + 8) / 2;
        VertexConsumer v = buffers.getBuffer(RenderType.textBackground());
        rect(v, m, -half - 3, -16, half + 3, 17, 0.6f, 0xb0101418);
        rect(v, m, -half, -13, half, 3, 0.3f, 0xff3a444f);
        if (part > 0) rect(v, m, -half, -13, -half + 2 * half * part, 3, 0.15f, 0xff1590a0);
        // amount inside the bar, caption below
        f.drawInBatch(top, -f.width(top) / 2f, -9, 0xffffffff, false, m, buffers, Font.DisplayMode.POLYGON_OFFSET, 0, LIGHT);
        f.drawInBatch(below, -f.width(below) / 2f, 6, 0xffd0d8e0, false, m, buffers, Font.DisplayMode.POLYGON_OFFSET, 0, LIGHT);
        ps.popPose();
    }

    private static void rect(VertexConsumer v, Matrix4f m, float x0, float y0, float x1, float y1, float z, int color) {
        v.vertex(m, x0, y1, z).color(color).uv2(LIGHT).endVertex();
        v.vertex(m, x1, y1, z).color(color).uv2(LIGHT).endVertex();
        v.vertex(m, x1, y0, z).color(color).uv2(LIGHT).endVertex();
        v.vertex(m, x0, y0, z).color(color).uv2(LIGHT).endVertex();
    }

    private DownloadBar() {
    }
}
