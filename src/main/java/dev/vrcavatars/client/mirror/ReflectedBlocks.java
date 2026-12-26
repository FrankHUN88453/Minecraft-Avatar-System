package dev.vrcavatars.client.mirror;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.vrcavatars.mirror.MirrorPaneBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Block geometry in front of a mirror, rebuilt a little every frame so that it follows changes without stutter. */
final class ReflectedBlocks {
    private static final long BUDGET = 1_200_000, REBUILD = 2500;

    private final Direction side;
    private final double plane;
    private Map<RenderType, VertexBuffer> shown = Map.of();
    private BlockPos shownOrigin = BlockPos.ZERO;
    private List<BlockEntity> entities = List.of(), nextEntities;
    private Map<RenderType, BufferBuilder> next;
    private BlockPos min, max, at;
    private long finished, used;
    private int reach, updated = -1;

    ReflectedBlocks(Direction side, double plane) {
        this.side = side;
        this.plane = plane;
    }

    boolean stale() {
        return System.currentTimeMillis() - used > 10_000;
    }

    List<BlockEntity> entities() {
        return entities;
    }

    /** {@code distance} is how far the mirror shows the world. */
    void update(ClientLevel level, Vec3 centre, int distance, int frame) {
        used = System.currentTimeMillis();
        // mirrors in mirrors show the same blocks several times per frame
        if (frame == updated) return;
        updated = frame;
        if (distance != reach) {
            // changed in the settings: start over at once
            reach = distance;
            if (next != null) next.values().forEach(b -> b.end().release());
            next = null;
            finished = 0;
        }
        int sideways = distance * 5 / 6, depth = distance, down = Math.max(6, distance / 3), up = Math.max(8, distance / 2);
        if (next == null) {
            if (finished != 0 && used - finished < REBUILD) return;
            int front = side.getAxisDirection().getStep();
            BlockPos c = BlockPos.containing(centre);
            // starts with the mirror's own block; what lies behind the glass is cut off by the projection
            int near = (int) Math.floor(plane), far = near + front * depth;
            boolean x = side.getAxis() == Direction.Axis.X;
            min = new BlockPos(x ? Math.min(near, far) : c.getX() - sideways, Math.max(level.getMinBuildHeight(), c.getY() - down), x ? c.getZ() - sideways : Math.min(near, far));
            max = new BlockPos(x ? Math.max(near, far) : c.getX() + sideways, Math.min(level.getMaxBuildHeight() - 1, c.getY() + up), x ? c.getZ() + sideways : Math.max(near, far));
            at = min;
            next = new LinkedHashMap<>();
            nextEntities = new ArrayList<>();
        }
        // the first picture should not take seconds to appear
        long end = System.nanoTime() + (finished == 0 ? BUDGET * 8 : BUDGET);
        BlockRenderDispatcher r = Minecraft.getInstance().getBlockRenderer();
        PoseStack ps = new PoseStack();
        RandomSource random = RandomSource.create();
        int n = 0;
        while (at != null) {
            if ((++n & 63) == 0 && System.nanoTime() > end) return;
            block(level, r, ps, random, at);
            int x = at.getX() + 1, y = at.getY(), z = at.getZ();
            if (x > max.getX()) { x = min.getX(); z++; }
            if (z > max.getZ()) { z = min.getZ(); y++; }
            at = y > max.getY() ? null : new BlockPos(x, y, z);
        }
        Map<RenderType, VertexBuffer> done = new LinkedHashMap<>();
        next.forEach((t, b) -> {
            VertexBuffer v = new VertexBuffer(VertexBuffer.Usage.STATIC);
            v.bind();
            v.upload(b.end());
            done.put(t, v);
        });
        VertexBuffer.unbind();
        shown.values().forEach(VertexBuffer::close);
        shown = done;
        shownOrigin = min;
        entities = nextEntities;
        next = null;
        finished = System.currentTimeMillis();
    }

    private VertexConsumer buffer(RenderType t) {
        return next.computeIfAbsent(t, k -> {
            BufferBuilder b = new BufferBuilder(1 << 16);
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            return b;
        });
    }

    private void block(ClientLevel level, BlockRenderDispatcher r, PoseStack ps, RandomSource random, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.isAir()) return;
        if (s.hasBlockEntity()) {
            BlockEntity e = level.getBlockEntity(p);
            if (e != null && Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(e) != null) nextEntities.add(e);
        }
        // mirrors in the picture are drawn as mirrors, see Reflections
        if (s.getBlock() instanceof MirrorPaneBlock) return;
        FluidState f = s.getFluidState();
        if (!f.isEmpty()) {
            // fluids are written relative to their chunk section
            float ox = p.getX() - (p.getX() & 15) - min.getX(), oy = p.getY() - (p.getY() & 15) - min.getY(), oz = p.getZ() - (p.getZ() & 15) - min.getZ();
            r.renderLiquid(p, level, new Shifted(buffer(net.minecraft.client.renderer.ItemBlockRenderTypes.getRenderLayer(f)), ox, oy, oz), s, f);
        }
        if (s.getRenderShape() != RenderShape.MODEL) return;
        BakedModel m = r.getBlockModel(s);
        ModelData data = m.getModelData(level, p, s, ModelData.EMPTY);
        random.setSeed(s.getSeed(p));
        for (RenderType t : m.getRenderTypes(s, random, data)) {
            ps.pushPose();
            ps.translate(p.getX() - min.getX(), p.getY() - min.getY(), p.getZ() - min.getZ());
            r.renderBatched(s, p, level, ps, buffer(t), true, random, data, t);
            ps.popPose();
        }
    }

    void draw(PoseStack ps, Matrix4f projection, Vec3 cam, boolean translucent) {
        Matrix4f m = new Matrix4f(ps.last().pose()).translate((float) (shownOrigin.getX() - cam.x), (float) (shownOrigin.getY() - cam.y), (float) (shownOrigin.getZ() - cam.z));
        shown.forEach((t, v) -> {
            boolean clear = t == RenderType.translucent() || t == RenderType.tripwire();
            if (clear != translucent) return;
            // translucent layers would switch to another frame buffer with fabulous graphics; the moving-block variant does not matter here
            RenderType state = clear ? RenderType.cutout() : t;
            state.setupRenderState();
            if (clear) {
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
            }
            var s = RenderSystem.getShader();
            if (clear) s = net.minecraft.client.renderer.GameRenderer.getRendertypeTranslucentShader();
            if (s != null) {
                if (s.CHUNK_OFFSET != null) s.CHUNK_OFFSET.set(0f, 0f, 0f);
                v.bind();
                v.drawWithShader(m, projection, s);
            }
            state.clearRenderState();
            RenderSystem.disableBlend();
        });
        VertexBuffer.unbind();
    }

    void close() {
        shown.values().forEach(VertexBuffer::close);
        shown = Map.of();
        if (next != null) next.values().forEach(b -> b.end().release());
        next = null;
    }

    private record Shifted(VertexConsumer to, float x, float y, float z) implements VertexConsumer {
        @Override
        public VertexConsumer vertex(double a, double b, double c) {
            to.vertex(a + x, b + y, c + z);
            return this;
        }

        @Override
        public VertexConsumer color(int r, int g, int b, int a) {
            to.color(r, g, b, a);
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            to.uv(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            to.overlayCoords(u, v);
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            to.uv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float a, float b, float c) {
            to.normal(a, b, c);
            return this;
        }

        @Override
        public void endVertex() {
            to.endVertex();
        }

        @Override
        public void defaultColor(int r, int g, int b, int a) {
            to.defaultColor(r, g, b, a);
        }

        @Override
        public void unsetDefaultColor() {
            to.unsetDefaultColor();
        }
    }
}
