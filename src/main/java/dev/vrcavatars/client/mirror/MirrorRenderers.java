package dev.vrcavatars.client.mirror;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.vrcavatars.mirror.MirrorPaneBlock;
import dev.vrcavatars.mirror.Mirrors;
import dev.vrcavatars.mirror.WallMirror;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.event.EntityRenderersEvent;

public final class MirrorRenderers {
    private static final double GAP = 0.002;

    public static void register(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(Mirrors.PANE_ENTITY.get(), c -> new Pane());
        e.registerEntityRenderer(Mirrors.WALL.get(), Wall::new);
    }

    private static final class Pane implements BlockEntityRenderer<MirrorPaneBlock.Entity> {
        @Override
        public void render(MirrorPaneBlock.Entity e, float pt, PoseStack ps, MultiBufferSource b, int light, int overlay) {
            faces(e);
        }
    }

    /** Reports the mirroring sides of a pane. */
    static void faces(MirrorPaneBlock.Entity e) {
        BlockState s = e.getBlockState();
        if (!(s.getBlock() instanceof IronBarsBlock)) return;
        BlockPos p = e.getBlockPos();
        boolean n = s.getValue(IronBarsBlock.NORTH), so = s.getValue(IronBarsBlock.SOUTH), w = s.getValue(IronBarsBlock.WEST), ea = s.getValue(IronBarsBlock.EAST);
        double lo = 7 / 16.0, hi = 9 / 16.0;
        double x0 = p.getX() + (w ? 0 : lo), x1 = p.getX() + (ea ? 1 : hi), z0 = p.getZ() + (n ? 0 : lo), z1 = p.getZ() + (so ? 1 : hi);
        // a straight run only mirrors on its broad sides, not on its thin edges
        boolean alongX = w || ea || !(n || so), alongZ = n || so || !(w || ea);
        if (alongX) Reflections.add(Direction.NORTH, p.getZ() + lo - GAP, x0, p.getY(), x1, p.getY() + 1);
        if (alongX) Reflections.add(Direction.SOUTH, p.getZ() + hi + GAP, x0, p.getY(), x1, p.getY() + 1);
        if (alongZ) Reflections.add(Direction.WEST, p.getX() + lo - GAP, z0, p.getY(), z1, p.getY() + 1);
        if (alongZ) Reflections.add(Direction.EAST, p.getX() + hi + GAP, z0, p.getY(), z1, p.getY() + 1);
    }

    private static final class Wall extends EntityRenderer<WallMirror> {
        private static final ResourceLocation WOOD = new ResourceLocation("textures/block/dark_oak_planks.png");
        private static final float FRAME = 1 / 16f;

        Wall(EntityRendererProvider.Context c) {
            super(c);
        }

        @Override
        public ResourceLocation getTextureLocation(WallMirror e) {
            return WOOD;
        }

        @Override
        public void render(WallMirror e, float yaw, float pt, PoseStack ps, MultiBufferSource buffers, int light) {
            Direction d = e.getDirection();
            double w = e.getWidth() / 16.0, h = e.getHeight() / 16.0;
            boolean x = d.getAxis() == Direction.Axis.X;
            // the entity sits 1/32 in front of the wall and is 1/16 deep
            double front = d.getAxisDirection().getStep() * (1 / 32.0 - 0.006);
            double a = x ? e.getZ() : e.getX(), in = w / 2 - FRAME;
            Reflections.add(d, (x ? e.getX() : e.getZ()) + front, a - in, e.getY() - h / 2 + FRAME, a + in, e.getY() + h / 2 - FRAME);
            VertexConsumer v = buffers.getBuffer(RenderType.entitySolid(WOOD));
            int l = LevelRenderer.getLightColor(e.level(), BlockPos.containing(e.position().add(d.getStepX() * 0.1, 0, d.getStepZ() * 0.1)));
            ps.pushPose();
            ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-d.toYRot()));
            float hw = (float) w / 2, hh = (float) h / 2, z0 = -1 / 32f, z1 = 1 / 32f;
            box(ps, v, -hw, -hh, z0, hw, -hh + FRAME, z1, l);
            box(ps, v, -hw, hh - FRAME, z0, hw, hh, z1, l);
            box(ps, v, -hw, -hh + FRAME, z0, -hw + FRAME, hh - FRAME, z1, l);
            box(ps, v, hw - FRAME, -hh + FRAME, z0, hw, hh - FRAME, z1, l);
            ps.popPose();
            super.render(e, yaw, pt, ps, buffers, light);
        }

        private static void box(PoseStack ps, VertexConsumer v, float x0, float y0, float z0, float x1, float y1, float z1, int light) {
            float[][][] f = {
                    {{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}, {0, 0, 1}},
                    {{x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}, {0, 1, 0}},
                    {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}, {0, -1, 0}},
                    {{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}, {-1, 0, 0}},
                    {{x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}, {1, 0, 0}}};
            for (float[][] q : f) for (int i = 0; i < 4; i++) {
                float a = q[4][0] != 0 ? q[i][2] : q[i][0], b = q[4][1] != 0 ? q[i][2] : q[i][1];
                v.vertex(ps.last().pose(), q[i][0], q[i][1], q[i][2]).color(-1).uv(a, -b).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(ps.last().normal(), q[4][0], q[4][1], q[4][2]).endVertex();
            }
        }
    }

    private MirrorRenderers() {
    }
}
