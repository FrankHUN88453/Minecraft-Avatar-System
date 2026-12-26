package dev.vrcavatars.client.vr;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.vrcavatars.client.VrcClient;
import dev.vrcavatars.client.render.PlayerAvatar;
import dev.vrcavatars.core.vr.VrPose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/** In VR the hotbar lies along the left forearm and always turns its face to the player. */
public final class ArmHotbar {
    private static final ResourceLocation WIDGETS = new ResourceLocation("textures/gui/widgets.png");
    private static final int LIGHT = 0xf000f0;
    /** Metres from elbow to wrist covered at size 1. */
    private static final float LENGTH = 0.27f;
    private static int selected = -1;
    private static long changed;

    /** What is drawn on the arm instead of in front of the face. */
    private static final java.util.Set<ResourceLocation> MOVED = java.util.stream.Stream.of(VanillaGuiOverlay.HOTBAR, VanillaGuiOverlay.ITEM_NAME, VanillaGuiOverlay.PLAYER_HEALTH, VanillaGuiOverlay.ARMOR_LEVEL,
            VanillaGuiOverlay.FOOD_LEVEL, VanillaGuiOverlay.AIR_LEVEL, VanillaGuiOverlay.EXPERIENCE_BAR, VanillaGuiOverlay.MOUNT_HEALTH).map(VanillaGuiOverlay::id).collect(java.util.stream.Collectors.toUnmodifiableSet());

    /** The hotbar is on the arm just now, not in front of the face. */
    public static boolean shown() {
        Minecraft mc = Minecraft.getInstance();
        return VrcClient.settings().vrHotbar && VrMode.running() && mc.player != null && mc.screen == null && !mc.player.isSpectator() && !mc.options.hideGui;
    }

    /** The bar in front of the player's face makes room for the one on the arm. */
    @SubscribeEvent
    public static void onOverlay(RenderGuiOverlayEvent.Pre e) {
        if (!shown()) return;
        if (MOVED.contains(e.getOverlay().id())) e.setCanceled(true);
    }

    /** The hand whose grip was pressed feels every step. */
    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.phase != TickEvent.Phase.END || mc.player == null) return;
        int now = mc.player.getInventory().selected;
        if (now == selected) return;
        if (selected >= 0 && shown()) {
            int step = Math.floorMod(now - selected, 9);
            VrMode.pulse(step > 4);
            changed = System.currentTimeMillis();
        }
        selected = now;
    }

    @SubscribeEvent
    public static void onStage(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || !shown() || !VrMode.eyes()) return;
        Minecraft mc = Minecraft.getInstance();
        var p = mc.player;
        float pt = e.getPartialTick();
        VrPose v = VrMode.pose(p, pt);
        if (v == null || !v.hasLeft) return;
        Vec3 cam = e.getCamera().getPosition(), feet = VrMode.feet(p, pt);
        // along the avatar's own arm if there is one, otherwise straight behind the controller
        PlayerAvatar a = VrcClient.settings().vrBody ? VrcClient.of(p) : null;
        Vector3f[] arm = a == null ? null : a.leftForearm();
        float world = v.height / 1.62f, size = VrcClient.settings().vrHotbarSize * world;
        Vector3f wrist = arm != null ? arm[1] : v.leftRot.transform(new Vector3f(0, 0, 0.1f * world)).add(v.left);
        Vector3f elbow = arm != null ? arm[0] : v.leftRot.transform(new Vector3f(0, 0, 0.36f * world)).add(v.left);
        Vector3f x = new Vector3f(wrist).sub(elbow);
        if (x.lengthSquared() < 1e-6f) return;
        x.normalize();
        Vector3f middle = new Vector3f(wrist).sub(new Vector3f(x).mul(LENGTH * 0.6f * size)).add((float) (feet.x - cam.x), (float) (feet.y - cam.y), (float) (feet.z - cam.z));
        Vector3f n = new Vector3f(middle).negate();
        n.sub(new Vector3f(x).mul(n.dot(x)));
        if (n.lengthSquared() < 1e-6f) return;
        n.normalize();
        Vector3f y = new Vector3f(n).cross(x);
        // outside the sleeve
        middle.add(new Vector3f(n).mul((a == null ? 0.07f * world : a.sleeve()) + 0.012f * world));

        PoseStack ps = e.getPoseStack();
        ps.pushPose();
        ps.translate(middle.x, middle.y, middle.z);
        ps.mulPoseMatrix(new Matrix4f(x.x, x.y, x.z, 0, y.x, y.y, y.z, 0, n.x, n.y, n.z, 0, 0, 0, 0, 1));
        ps.last().normal().mul(new org.joml.Matrix3f(x, y, n));
        float k = LENGTH * size / 182;
        org.joml.Matrix3f facing = new org.joml.Matrix3f(ps.last().normal()).scale(1, -1, 1);
        ps.scale(k, -k, k);
        // PoseStack's own shortcut goes wrong for mirrored axes and would leave the items in the dark
        ps.last().normal().set(facing);
        ps.translate(-91, -11, 0);
        draw(mc, ps, p.getInventory().items.subList(0, 9), p.getInventory().selected);
        ps.popPose();
    }

    private static void draw(Minecraft mc, PoseStack ps, java.util.List<ItemStack> items, int at) {
        Matrix4f m = ps.last().pose();
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShaderTexture(0, WIDGETS);
        picture(m, 0, 0, 0, 0, 0, 182, 22);
        picture(m, -1 + at * 20, -1, 1.5f, 0, 22, 24, 23);
        int top = ArmStatus.draw(mc, m);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        // the same light at every angle of the arm: from above and from where the player looks
        Vector3f[] world = RenderSystem.shaderLightDirections.clone();
        org.joml.Matrix3f facing = new org.joml.Matrix3f(ps.last().normal());
        RenderSystem.setShaderLights(facing.transform(new Vector3f(0.35f, -0.6f, 0.72f)).normalize(), facing.transform(new Vector3f(-0.55f, -0.1f, 0.83f)).normalize());
        for (int i = 0; i < 9; i++) {
            ItemStack s = items.get(i);
            if (s.isEmpty()) continue;
            float big = i == at ? 1.2f : 1;
            ps.pushPose();
            ps.translate(3 + i * 20 + 8, 3 + 8, 3);
            // nearly flat, like a sticker on the arm
            org.joml.Matrix3f straight = new org.joml.Matrix3f(ps.last().normal()).scale(1, -1, 1);
            ps.scale(16 * big, -16 * big, 2);
            // flat in shape only; the light still falls on it as on the real thing
            ps.last().normal().set(straight);
            mc.getItemRenderer().renderStatic(s, ItemDisplayContext.GUI, LIGHT, OverlayTexture.NO_OVERLAY, ps, buffers, mc.level, i);
            ps.popPose();
        }
        buffers.endBatch();
        // drawing the items switches this off, and what follows would shine through everything in front of the arm
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.setShaderLights(world[0], world[1]);
        RenderSystem.disableCull();
        for (int i = 0; i < 9; i++) {
            ItemStack s = items.get(i);
            if (s.isEmpty() || !s.isBarVisible()) continue;
            int bx = 3 + i * 20 + 2;
            box(m, bx, 16, bx + 13, 18, 5.2f, 0xff000000);
            box(m, bx, 16, bx + s.getBarWidth(), 17, 5.4f, 0xff000000 | s.getBarColor());
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        dev.vrcavatars.client.voice.Voice.icon(182 + 6, 4, (x0, y0, x1, y1, c) -> box(m, x0, y0, x1, y1, 1, c));
        // the bar is drawn with Y pointing down, which turns letters around
        GL11.glFrontFace(GL11.GL_CW);
        Matrix4f front = new Matrix4f(m).translate(0, 0, 6);
        Font f = mc.font;
        for (int i = 0; i < 9; i++) if (items.get(i).getCount() > 1) {
            String c = String.valueOf(items.get(i).getCount());
            f.drawInBatch(c, 3 + i * 20 + 17 - f.width(c), 3 + 9, 0xffffffff, false, front, buffers, Font.DisplayMode.NORMAL, 0, LIGHT);
        }
        if (mc.gameMode.hasExperience() && mc.player.experienceLevel > 0) {
            String level = String.valueOf(mc.player.experienceLevel);
            float lx = 91 - f.width(level) / 2f;
            for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) f.drawInBatch(level, lx + o[0], -13 + o[1], 0xff000000, false, front, buffers, Font.DisplayMode.NORMAL, 0, LIGHT);
            f.drawInBatch(level, lx, -13, 0xff80ff20, false, new Matrix4f(front).translate(0, 0, 0.6f), buffers, Font.DisplayMode.NORMAL, 0, LIGHT);
        }
        ItemStack held = items.get(at);
        long since = System.currentTimeMillis() - changed;
        if (since < 2000 && !held.isEmpty()) {
            int alpha = (int) Mth.clamp((2000 - since) / 400f * 255, 8, 255);
            var name = held.getHoverName();
            f.drawInBatch(name, 91 - f.width(name) / 2f, top - 11, alpha << 24 | 0xffffff, false, front, buffers, Font.DisplayMode.NORMAL, 0, LIGHT);
        }
        buffers.endBatch();
        GL11.glFrontFace(GL11.GL_CCW);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void picture(Matrix4f m, float x, float y, float z, float u, float v, float w, float h) {
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.vertex(m, x, y + h, z).uv(u / 256, (v + h) / 256).endVertex();
        b.vertex(m, x + w, y + h, z).uv((u + w) / 256, (v + h) / 256).endVertex();
        b.vertex(m, x + w, y, z).uv((u + w) / 256, v / 256).endVertex();
        b.vertex(m, x, y, z).uv(u / 256, v / 256).endVertex();
        BufferUploader.drawWithShader(b.end());
    }

    private static void box(Matrix4f m, float x0, float y0, float x1, float y1, float z, int color) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        b.vertex(m, x0, y1, z).color(color).endVertex();
        b.vertex(m, x1, y1, z).color(color).endVertex();
        b.vertex(m, x1, y0, z).color(color).endVertex();
        b.vertex(m, x0, y0, z).color(color).endVertex();
        BufferUploader.drawWithShader(b.end());
    }

    private ArmHotbar() {
    }
}
