package dev.vrcavatars.client.mirror;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Rain and snow around the player as a mirror shows them. */
final class MirrorRain {
    private static final ResourceLocation RAIN = new ResourceLocation("textures/environment/rain.png"), SNOW = new ResourceLocation("textures/environment/snow.png");
    private static final int RADIUS = 9, HEIGHT = 9;

    static void draw(ClientLevel level, PoseStack ps, Vec3 cam, Vec3 eye, float pt, LightTexture light) {
        float strength = level.getRainLevel(pt);
        if (strength <= 0) return;
        light.turnOnLightLayer();
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getParticleShader);
        kind(level, ps, cam, eye, pt, strength, Biome.Precipitation.RAIN, RAIN);
        kind(level, ps, cam, eye, pt, strength, Biome.Precipitation.SNOW, SNOW);
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        light.turnOffLightLayer();
    }

    private static void kind(ClientLevel level, PoseStack ps, Vec3 cam, Vec3 eye, float pt, float strength, Biome.Precipitation what, ResourceLocation texture) {
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
        Matrix4f m = ps.last().pose();
        int cx = Mth.floor(cam.x), cy = Mth.floor(cam.y), cz = Mth.floor(cam.z);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        double time = level.getGameTime() % 72000 + pt;
        boolean snow = what == Biome.Precipitation.SNOW;
        for (int z = cz - RADIUS; z <= cz + RADIUS; z++) for (int x = cx - RADIUS; x <= cx + RADIUS; x++) {
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), lo = Math.max(ground, cy - HEIGHT), hi = Math.max(ground, cy + HEIGHT);
            if (lo >= hi || level.getBiome(p.set(x, cy, z)).value().getPrecipitationAt(p.set(x, Math.max(ground, cy), z)) != what) continue;
            double dx = x + 0.5 - cam.x, dz = z + 0.5 - cam.z, far = (dx * dx + dz * dz) / (RADIUS * RADIUS);
            if (far > 1) continue;
            // each strip faces the point the reflection is seen from
            double ex = x + 0.5 - eye.x, ez = z + 0.5 - eye.z, len = Math.max(0.01, Math.sqrt(ex * ex + ez * ez));
            float sx = (float) (-ez / len * 0.5), sz = (float) (ex / len * 0.5);
            int seed = x * 3121 + z * 45238971 + x * x * 418711;
            float shift = (seed & 1023) / 1024f, fall = (float) (snow ? time / 512 + shift : time * (3 + shift) / 32 % 1 + shift), side = snow ? shift + (float) (time * 0.01 * ((seed >> 10 & 7) - 3.5) / 8) : 0;
            float alpha = (float) ((1 - far) * (snow ? 0.3 : 0.5) + 0.5) * strength;
            int light = LevelRenderer.getLightColor(level, p.set(x, Math.max(ground, cy), z));
            float v0 = lo * 0.25f + fall, v1 = hi * 0.25f + fall;
            float wx = (float) dx, wz = (float) dz, y0 = (float) (lo - cam.y), y1 = (float) (hi - cam.y);
            b.vertex(m, wx - sx, y1, wz - sz).uv(side, v0).color(1, 1, 1, alpha).uv2(light).endVertex();
            b.vertex(m, wx + sx, y1, wz + sz).uv(1 + side, v0).color(1, 1, 1, alpha).uv2(light).endVertex();
            b.vertex(m, wx + sx, y0, wz + sz).uv(1 + side, v1).color(1, 1, 1, alpha).uv2(light).endVertex();
            b.vertex(m, wx - sx, y0, wz - sz).uv(side, v1).color(1, 1, 1, alpha).uv2(light).endVertex();
        }
        RenderSystem.setShaderTexture(0, texture);
        BufferUploader.drawWithShader(b.end());
    }

    private MirrorRain() {
    }
}
