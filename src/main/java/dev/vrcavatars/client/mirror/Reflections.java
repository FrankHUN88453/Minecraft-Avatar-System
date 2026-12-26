package dev.vrcavatars.client.mirror;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.vrcavatars.VrcAvatars;
import dev.vrcavatars.client.ClientSettings;
import dev.vrcavatars.client.VrcClient;
import dev.vrcavatars.mirror.MirrorPaneBlock;
import dev.vrcavatars.mirror.WallMirror;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.eventbus.api.Event;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Draws what mirrors show. Renderers report the visible mirror faces of a frame; faces in the same plane share one picture, which is
 * rendered into an off-screen target with the view matrix reflected in that plane and then shown exactly where it belongs on screen.
 */
public final class Reflections {
    private static final int MAX_PLANES = 3;
    /** Mirrors seen in mirrors: how deep, and how many pictures one frame may take altogether; and the same for the endless setting. */
    private static final int LEVELS = 4, PICTURES = 12, ENDLESS_LEVELS = 16, ENDLESS_PICTURES = 32;
    /** Faces smaller than this share of the picture only get a plain colour. */
    private static final float TINY = 0.00003f;

    /** A rectangle: {@code a} and {@code b} run along the wall and upwards, in world coordinates. */
    private record Face(double a0, double b0, double a1, double b1) {
    }

    private record Plane(Direction side, long at) {
        double coordinate() {
            return at / 4096.0;
        }
    }

    /** Faces of the view being drawn: the player's own, or a reflected one. */
    private static Map<Plane, List<Face>> faces = new LinkedHashMap<>();
    /** Where that view is looked at from; null for the camera itself. */
    private static Vec3 eye;
    private static final Map<Plane, ReflectedBlocks> blocks = new HashMap<>();
    private static final RenderTarget[] targets = new RenderTarget[ENDLESS_LEVELS];
    private static int frame;
    /** Colour of an empty reflection at this moment. */
    private static final float[] empty = new float[3];
    /** Largest share of the screen left without a picture; for the self test. */
    public static float blank;
    /** Deepest level reached so far; for the self test. */
    public static int deepest;
    private static ShaderInstance shader;
    private static boolean active;

    public static boolean active() {
        return active;
    }

    public static void shaders(RegisterShadersEvent e) {
        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), new ResourceLocation(VrcAvatars.ID, "mirror"), DefaultVertexFormat.POSITION_COLOR_TEX), s -> shader = s);
        } catch (IOException x) {
            throw new IllegalStateException("mirror shader missing", x);
        }
    }

    /** Reports a visible face. {@code coordinate} is the plane's position on the axis of {@code side}. */
    public static void add(Direction side, double coordinate, double a0, double y0, double a1, double y1) {
        Vec3 cam = eye != null ? eye : Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double d = side.getAxis().choose(cam.x, cam.y, cam.z) - coordinate;
        if (d * side.getAxisDirection().getStep() <= 0.01) return;
        List<Face> l = faces.computeIfAbsent(new Plane(side, Math.round(coordinate * 4096)), k -> new ArrayList<>());
        Face f = new Face(a0, y0, a1, y1);
        if (!l.contains(f)) l.add(f);
    }

    public static void onNameTag(RenderNameTagEvent e) {
        if (active) e.setResult(Event.Result.DENY);
    }

    public static void onStage(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || active) return;
        Minecraft mc = Minecraft.getInstance();
        if (faces.isEmpty() || shader == null || mc.level == null) {
            faces.clear();
            if (mc.level == null || mc.level.getGameTime() % 100 == 0) drop();
            return;
        }
        Vec3 cam = e.getCamera().getPosition();
        List<Map.Entry<Plane, List<Face>>> near = new ArrayList<>(faces.entrySet());
        near.sort(Comparator.comparingDouble(p -> distance(p, cam)));
        mc.renderBuffers().bufferSource().endBatch();
        PoseStack view = e.getPoseStack();
        frame++;
        System.arraycopy(RenderSystem.getShaderFogColor(), 0, empty, 0, 3);
        ClientSettings set = VrcClient.settings();
        int budget = !set.mirrorInMirror ? 0 : (set.mirrorEndless ? ENDLESS_PICTURES : PICTURES) / Math.max(1, Math.min(MAX_PLANES, near.size()));
        double range = 16 + VrcClient.settings().mirrorDistance;
        for (int i = 0; i < near.size(); i++) {
            Plane p = near.get(i).getKey();
            boolean show = i < MAX_PLANES && distance(near.get(i), cam) < range;
            if (show) picture(mc, e, 0, budget, view, cam, false, p, near.get(i).getValue(), cam);
            glass(view, p, near.get(i).getValue(), cam, show ? 0 : -1);
        }
        blocks.entrySet().removeIf(b -> {
            if (faces.containsKey(b.getKey()) || !b.getValue().stale()) return false;
            b.getValue().close();
            return true;
        });
        faces.clear();
        if (!VrcClient.settings().mirrorInMirror || !VrcClient.settings().mirrorEndless) release(LEVELS);
    }

    private static void release(int from) {
        for (int i = from; i < targets.length; i++) if (targets[i] != null) {
            targets[i].destroyBuffers();
            targets[i] = null;
        }
    }

    private static void drop() {
        blocks.values().forEach(ReflectedBlocks::close);
        blocks.clear();
        release(0);
    }

    private static Vec3 centre(Plane p, List<Face> l) {
        double a = 0, b = 0;
        for (Face f : l) {
            a += (f.a0 + f.a1) / 2;
            b += (f.b0 + f.b1) / 2;
        }
        a /= l.size();
        b /= l.size();
        return p.side.getAxis() == Direction.Axis.X ? new Vec3(p.coordinate(), b, a) : new Vec3(a, b, p.coordinate());
    }

    private static double distance(Map.Entry<Plane, List<Face>> p, Vec3 cam) {
        return centre(p.getKey(), p.getValue()).distanceTo(cam);
    }

    /**
     * Draws what a mirror shows into the target of its level. {@code view} is the view the mirror is seen in, {@code from} the point that
     * view is looked at from and {@code turned} whether it is itself a reflection the wrong way round. {@code budget} is the number of
     * pictures that may be spent on the mirrors in this one.
     */
    private static void picture(Minecraft mc, RenderLevelStageEvent e, int depth, int budget, PoseStack view, Vec3 from, boolean turned, Plane p, List<Face> l, Vec3 cam) {
        RenderTarget main = mc.getMainRenderTarget();
        int before = GlStateManager._getInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (targets[depth] == null) targets[depth] = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        else if (targets[depth].width != main.width || targets[depth].height != main.height) targets[depth].resize(main.width, main.height, Minecraft.ON_OSX);
        RenderTarget target = targets[depth];
        // the bent picture is read between its pixels; resizing resets this
        if (target.filterMode != GL11.GL_LINEAR) target.setFilterMode(GL11.GL_LINEAR);
        ClientLevel level = mc.level;
        ClientSettings settings = VrcClient.settings();
        float pt = e.getPartialTick();
        Map<Plane, List<Face>> outerFaces = faces;
        Vec3 outerEye = eye;
        boolean outerActive = active;
        Matrix4f outerProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting outerSorting = RenderSystem.getVertexSorting();
        boolean x = p.side.getAxis() == Direction.Axis.X;
        faces = new LinkedHashMap<>();
        eye = x ? new Vec3(2 * p.coordinate() - from.x, from.y, from.z) : new Vec3(from.x, from.y, 2 * p.coordinate() - from.z);
        Vec3 own = eye;
        active = true;
        try {
            target.setClearColor(empty[0], empty[1], empty[2], 1);
            target.clear(Minecraft.ON_OSX);
            double off = 2 * (p.coordinate() - (x ? cam.x : cam.z));
            PoseStack ps = new PoseStack();
            ps.last().pose().set(view.last().pose());
            ps.last().normal().set(view.last().normal());
            ps.translate(x ? off : 0, 0, x ? 0 : off);
            ps.scale(x ? -1 : 1, 1, x ? 1 : -1);
            // cut everything behind the glass by laying the near plane into the mirror
            double sign = p.side.getAxisDirection().getStep(), rel = p.coordinate() - (x ? cam.x : cam.z);
            Vector4f clip = new Vector4f(x ? (float) sign : 0, 0, x ? 0 : (float) sign, (float) (-sign * rel) + 0.004f);
            new Matrix4f(ps.last().pose()).invert().transpose().transform(clip);
            Matrix4f projection = oblique(new Matrix4f(e.getProjectionMatrix()), clip);
            use(target, ps, e.getProjectionMatrix(), VertexSorting.DISTANCE_TO_ORIGIN, !turned, level);
            sky(mc, e, ps, cam);
            use(target, ps, projection, VertexSorting.DISTANCE_TO_ORIGIN, !turned, level);

            Vec3 c = centre(p, l);
            int far = settings.mirrorDistance;
            ReflectedBlocks b = blocks.computeIfAbsent(p, k -> new ReflectedBlocks(p.side, p.coordinate()));
            b.update(level, c, far, frame);
            b.draw(ps, projection, cam, false);

            MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
            EntityRenderDispatcher d = mc.getEntityRenderDispatcher();
            d.setRenderShadow(false);
            double reach = far + 8;
            for (Entity n : level.entitiesForRendering()) {
                if (n.isRemoved() || (n.isInvisible() && n.isInvisibleTo(mc.player))) continue;
                Vec3 feet = dev.vrcavatars.client.vr.VrMode.feet(n, pt);
                double front = ((x ? feet.x : feet.z) - p.coordinate()) * p.side.getAxisDirection().getStep();
                if (front < (n instanceof WallMirror ? 0.05 : -0.1) || feet.distanceToSqr(c) > reach * reach) continue;
                d.render(n, feet.x - cam.x, feet.y - cam.y, feet.z - cam.z, Mth.lerp(pt, n.yRotO, n.getYRot()), pt, ps, buffers, d.getPackedLightCoords(n, pt));
            }
            d.setRenderShadow(mc.options.entityShadows().get());
            for (BlockEntity n : b.entities()) {
                if (n.isRemoved()) continue;
                if (n instanceof MirrorPaneBlock.Entity m) {
                    MirrorRenderers.faces(m);
                    continue;
                }
                ps.pushPose();
                ps.translate(n.getBlockPos().getX() - cam.x, n.getBlockPos().getY() - cam.y, n.getBlockPos().getZ() - cam.z);
                mc.getBlockEntityRenderDispatcher().render(n, pt, ps, buffers);
                ps.popPose();
            }
            buffers.endBatch();

            // the mirrors in this mirror, largest first
            Matrix4f all = new Matrix4f(projection).mul(ps.last().pose());
            Map<Plane, Float> sizes = new HashMap<>();
            faces.forEach((q, f) -> {
                Vec3 m = centre(q, f);
                float size = ((x ? m.x : m.z) - p.coordinate()) * sign < 0.02 ? 0 : size(all, q, f, cam);
                if (size > 0) sizes.put(q, size);
            });
            List<Plane> inner = new ArrayList<>(sizes.keySet());
            inner.sort(Comparator.comparingDouble(q -> -sizes.get(q)));
            Map<Plane, List<Face>> mine = faces;
            int levels = settings.mirrorEndless ? ENDLESS_LEVELS : LEVELS, shown = 0;
            float together = 0;
            if (depth + 1 < levels) for (Plane q : inner) if (shown < budget && sizes.get(q) > TINY) {
                shown++;
                together += sizes.get(q);
            }
            // every mirror gets its picture first; what is left goes to the mirrors in them, more to the larger ones
            int spare = budget - shown;
            for (int i = 0; i < inner.size(); i++) {
                Plane q = inner.get(i);
                boolean show = i < shown;
                if (show) {
                    int share = Math.round(spare * sizes.get(q) / together);
                    spare -= share;
                    together = Math.max(1e-6f, together - sizes.get(q));
                    picture(mc, e, depth + 1, share, ps, own, !turned, q, mine.get(q), cam);
                    use(target, ps, projection, VertexSorting.DISTANCE_TO_ORIGIN, !turned, level);
                } else blank = Math.max(blank, sizes.get(q));
                deepest = Math.max(deepest, show ? depth + 1 : depth);
                glass(ps, q, mine.get(q), cam, show ? depth + 1 : -1);
            }
            b.draw(ps, projection, cam, true);
            if (settings.mirrorParticles && depth < 4) {
                particles(mc, ps, x, turned, pt);
                MirrorRain.draw(level, ps, cam, own, pt, mc.gameRenderer.lightTexture());
            }
        } catch (RuntimeException f) {
            VrcAvatars.LOG.warn("Reflection failed", f);
        } finally {
            active = outerActive;
            faces = outerFaces;
            eye = outerEye;
            RenderSystem.setProjectionMatrix(outerProjection, outerSorting);
            GL11.glFrontFace(turned ? GL11.GL_CW : GL11.GL_CCW);
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, before);
            RenderSystem.viewport(0, 0, main.width, main.height);
            light(level, view);
        }
    }

    private static void light(ClientLevel level, PoseStack ps) {
        if (level.effects().constantAmbientLight()) Lighting.setupNetherLevel(ps.last().pose());
        else Lighting.setupLevel(ps.last().pose());
    }

    /** Makes the given target and view current. A reflected view turns every triangle around. */
    private static void use(RenderTarget t, PoseStack ps, Matrix4f projection, VertexSorting sorting, boolean turned, ClientLevel level) {
        t.bindWrite(true);
        RenderSystem.setProjectionMatrix(projection, sorting);
        GL11.glFrontFace(turned ? GL11.GL_CW : GL11.GL_CCW);
        light(level, ps);
    }

    /** Sky, sun, moon, stars and clouds. They are far behind everything else, so the depth they leave is thrown away. */
    private static void sky(Minecraft mc, RenderLevelStageEvent e, PoseStack ps, Vec3 cam) {
        float start = RenderSystem.getShaderFogStart(), end = RenderSystem.getShaderFogEnd();
        FogShape shape = RenderSystem.getShaderFogShape();
        float[] color = RenderSystem.getShaderFogColor().clone();
        float pt = e.getPartialTick(), far = mc.gameRenderer.getRenderDistance();
        try {
            // infinitely far away: only the direction counts, not where the mirror hangs
            PoseStack turn = new PoseStack();
            turn.last().pose().set(ps.last().pose()).setTranslation(0, 0, 0);
            turn.last().normal().set(ps.last().normal());
            Runnable fog = () -> FogRenderer.setupFog(e.getCamera(), FogRenderer.FogMode.FOG_SKY, far, false, pt);
            fog.run();
            RenderSystem.setShader(GameRenderer::getPositionShader);
            mc.levelRenderer.renderSky(turn, e.getProjectionMatrix(), pt, e.getCamera(), false, fog);
            FogRenderer.setupFog(e.getCamera(), FogRenderer.FogMode.FOG_TERRAIN, Math.max(far, 32), false, pt);
            if (mc.options.getCloudsType() != CloudStatus.OFF) mc.levelRenderer.renderClouds(ps, e.getProjectionMatrix(), pt, cam.x, cam.y, cam.z);
        } finally {
            RenderSystem.setShaderFogStart(start);
            RenderSystem.setShaderFogEnd(end);
            RenderSystem.setShaderFogShape(shape);
            RenderSystem.setShaderFogColor(color[0], color[1], color[2], color[3]);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        }
    }

    /** Particles always face the camera, so the camera has to be turned to where the reflection is seen from. */
    private static void particles(Minecraft mc, PoseStack ps, boolean x, boolean turned, float pt) {
        Quaternionf q = mc.gameRenderer.getMainCamera().rotation(), old = new Quaternionf(q);
        try {
            // for a mirror in a mirror the difference is small enough not to matter
            if (!turned) {
                if (x) q.set(old.x, -old.y, -old.z, old.w);
                else q.set(-old.x, -old.y, old.z, old.w).rotateY(Mth.PI);
            }
            mc.particleEngine.render(ps, mc.renderBuffers().bufferSource(), mc.gameRenderer.lightTexture(), mc.gameRenderer.getMainCamera(), pt, null);
        } finally {
            q.set(old);
        }
    }

    /** Share of the picture, 0..1, that these faces cover at most; 0 when they are outside. */
    private static float size(Matrix4f all, Plane p, List<Face> l, Vec3 cam) {
        boolean x = p.side.getAxis() == Direction.Axis.X;
        int out = 63;
        float x0 = 1, x1 = -1, y0 = 1, y1 = -1;
        for (Face f : l) for (int i = 0; i < 4; i++) {
            double a = (i & 1) == 0 ? f.a0 : f.a1, y = (i & 2) == 0 ? f.b0 : f.b1;
            Vector4f v = all.transform(new Vector4f((float) ((x ? p.coordinate() : a) - cam.x), (float) (y - cam.y), (float) ((x ? a : p.coordinate()) - cam.z), 1));
            out &= (v.x < -v.w ? 1 : 0) | (v.x > v.w ? 2 : 0) | (v.y < -v.w ? 4 : 0) | (v.y > v.w ? 8 : 0) | (v.w <= 0 ? 16 : 0) | (v.z < -v.w ? 32 : 0);
            // corners behind the viewer: anything is possible
            float w = Math.max(1e-4f, v.w), sx = Mth.clamp(v.x / w, -1, 1), sy = Mth.clamp(v.y / w, -1, 1);
            x0 = Math.min(x0, sx);
            x1 = Math.max(x1, sx);
            y0 = Math.min(y0, sy);
            y1 = Math.max(y1, sy);
        }
        return out != 0 ? 0 : (x1 - x0) * (y1 - y0) / 4;
    }

    /** Replaces the near plane of a perspective projection (Lengyel's method). The plane is in view space, visible side positive. */
    private static Matrix4f oblique(Matrix4f m, Vector4f plane) {
        Vector4f q = new Matrix4f(m).invert().transform(new Vector4f(Math.signum(plane.x), Math.signum(plane.y), 1, 1));
        plane.mul(2 / plane.dot(q));
        m.m02(plane.x - m.m03());
        m.m12(plane.y - m.m13());
        m.m22(plane.z - m.m23());
        m.m32(plane.w - m.m33());
        return m;
    }

    private static long corner(double a, double b, int kind) {
        return (Math.round(a * 64) * 1_000_003L + Math.round(b * 64)) * 4 + kind;
    }

    private static void glass(PoseStack view, Plane p, List<Face> l, Vec3 cam, int picture) {
        Matrix4f m = view.last().pose();
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        if (picture >= 0) {
            RenderSystem.setShader(() -> shader);
            RenderSystem.setShaderTexture(0, targets[picture].getColorTextureId());
        } else {
            RenderSystem.setShader(GameRenderer::getPositionShader);
            // like an empty reflection, so that it stands out neither by day nor by night
            RenderSystem.setShaderColor(empty[0] * 0.93f + 0.015f, empty[1] * 0.96f + 0.015f, empty[2] * 0.97f + 0.015f, 1);
        }
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, picture >= 0 ? DefaultVertexFormat.POSITION_COLOR_TEX : DefaultVertexFormat.POSITION);
        boolean x = p.side.getAxis() == Direction.Axis.X;
        float d = (float) (p.coordinate() - (x ? cam.x : cam.z));
        // where other faces of this mirror end, to find out which sides are its rim
        Set<Long> corners = new HashSet<>();
        if (picture >= 0) for (Face f : l) {
            corners.add(corner(f.a0, f.b1, 0));
            corners.add(corner(f.a0, f.b0, 1));
            corners.add(corner(f.a1, f.b0, 2));
            corners.add(corner(f.a0, f.b0, 3));
        }
        for (Face f : l) {
            float a0 = (float) (f.a0 - (x ? cam.z : cam.x)), a1 = (float) (f.a1 - (x ? cam.z : cam.x)), y0 = (float) (f.b0 - cam.y), y1 = (float) (f.b1 - cam.y);
            // place on the wall, so that the unevenness of the glass stays where it is; it repeats every 256 blocks
            float u0 = (float) (f.a0 - Math.floor(f.a0 / 256) * 256), u1 = (float) (u0 + f.a1 - f.a0), v0 = (float) (f.b0 - Math.floor(f.b0 / 256) * 256), v1 = (float) (v0 + f.b1 - f.b0);
            // distance to the rim on each side: the unevenness fades out there, since there is no picture beyond it
            float w = u1 - u0, h = v1 - v0, below = corners.contains(corner(f.a0, f.b0, 0)) ? 1 : 0, above = corners.contains(corner(f.a0, f.b1, 1)) ? 1 : 0;
            float left = corners.contains(corner(f.a0, f.b0, 2)) ? 1 : 0, right = corners.contains(corner(f.a1, f.b0, 3)) ? 1 : 0;
            float[][] c = {{a0, y0, u0, v0, below, above + h, left, right + w}, {a1, y0, u1, v0, below, above + h, left + w, right}, {a1, y1, u1, v1, below + h, above, left + w, right}, {a0, y1, u0, v1, below + h, above, left, right + w}};
            for (float[] q : c) {
                b.vertex(m, x ? d : q[0], q[1], x ? q[0] : d);
                if (picture >= 0) b.color(q[4] / 5, q[5] / 5, q[6] / 5, q[7] / 5).uv(q[2], q[3]);
                b.endVertex();
            }
        }
        BufferUploader.drawWithShader(b.end());
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.enableCull();
    }

    /** Whether something at these bounds could be seen at all. */
    static boolean inFront(Direction side, double coordinate, AABB box) {
        return side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.max(side.getAxis()) > coordinate : box.min(side.getAxis()) < coordinate;
    }

    private Reflections() {
    }
}
