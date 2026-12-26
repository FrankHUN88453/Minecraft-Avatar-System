package dev.vrcavatars.client.vr;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;

/** Health, armour, hunger, air and experience above the hotbar on the arm, with the game's own pictures and places. */
final class ArmStatus {
    private static final ResourceLocation ICONS = new ResourceLocation("textures/gui/icons.png");

    /** Draws everything and returns the highest line used; the hotbar itself starts at 0 and up is negative. */
    static int draw(Minecraft mc, Matrix4f m) {
        LocalPlayer p = mc.player;
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, ICONS);
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        int top = 0;
        if (mc.gameMode.hasExperience()) {
            quad(b, m, 0, -7, 0.3f, 0, 64, 182, 5);
            int w = Mth.clamp((int) (p.experienceProgress * 183), 0, 182);
            if (w > 0) quad(b, m, 0, -7, 0.6f, 0, 69, w, 5);
            top = p.experienceLevel > 0 ? -14 : -7;
        }
        if (mc.gameMode.canHurtPlayer()) {
            int left = health(b, m, p);
            if (p.getArmorValue() > 0) {
                left -= 10;
                for (int i = 0; i < 10; i++) {
                    int v = p.getArmorValue() - i * 2;
                    quad(b, m, i * 8, left, 0.3f, v >= 2 ? 34 : v == 1 ? 25 : 16, 9, 9, 9);
                }
            }
            int right = -17;
            if (p.getVehicle() instanceof LivingEntity v && v.showVehicleHealth()) right = mount(b, m, v);
            else food(b, m, p);
            int air = Math.min(p.getAirSupply(), p.getMaxAirSupply());
            if (p.isEyeInFluidType(net.minecraftforge.common.ForgeMod.WATER_TYPE.get()) || air < p.getMaxAirSupply()) {
                right -= 10;
                int full = Mth.ceil((air - 2) * 10.0 / p.getMaxAirSupply()), burst = Mth.ceil(air * 10.0 / p.getMaxAirSupply()) - full;
                for (int i = 0; i < full + burst; i++) quad(b, m, 173 - i * 8, right, 0.3f, i < full ? 16 : 25, 18, 9, 9);
            }
            top = Math.min(left, right);
        }
        BufferUploader.drawWithShader(b.end());
        return top;
    }

    private static int health(BufferBuilder b, Matrix4f m, LocalPlayer p) {
        int hp = Mth.ceil(p.getHealth()), extra = Mth.ceil(p.getAbsorptionAmount()), hearts = Mth.ceil(p.getMaxHealth() / 2), all = hearts + Mth.ceil(extra / 2f);
        int rows = Math.max(1, Mth.ceil(all / 10f)), step = Math.max(10 - (rows - 2), 3), v = p.level().getLevelData().isHardcore() ? 45 : 0;
        int kind = p.hasEffect(MobEffects.POISON) ? 88 : p.hasEffect(MobEffects.WITHER) ? 124 : p.isFullyFrozen() ? 178 : 52;
        int regen = p.hasEffect(MobEffects.REGENERATION) ? p.tickCount % Mth.ceil(p.getMaxHealth() + 5) : -1;
        for (int i = all - 1; i >= 0; i--) {
            int x = i % 10 * 8, y = -17 - i / 10 * step - (i == regen ? 2 : 0);
            float z = 0.3f + i / 10 * 0.1f;
            if (hp + extra <= 4) y += (p.tickCount / 2 + i * 3) % 3 - 1;
            quad(b, m, x, y, z, p.hurtTime > 0 && p.hurtTime % 6 >= 3 ? 25 : 16, v, 9, 9);
            boolean gold = i >= hearts;
            int left = gold ? extra - (i - hearts) * 2 : hp - i * 2;
            if (left > 0) quad(b, m, x, y, z + 0.05f, (gold && kind != 124 ? 160 : kind) + (left == 1 ? 9 : 0), v, 9, 9);
        }
        return -17 - (rows - 1) * step;
    }

    private static void food(BufferBuilder b, Matrix4f m, LocalPlayer p) {
        int level = p.getFoodData().getFoodLevel();
        boolean ill = p.hasEffect(MobEffects.HUNGER);
        for (int i = 0; i < 10; i++) {
            int x = 173 - i * 8, y = -17;
            if (p.getFoodData().getSaturationLevel() <= 0 && p.tickCount % (level * 3 + 1) == 0) y += (p.tickCount / 7 + i * 5) % 3 - 1;
            quad(b, m, x, y, 0.3f, ill ? 133 : 16, 27, 9, 9);
            int left = level - i * 2;
            if (left > 0) quad(b, m, x, y, 0.35f, (ill ? 88 : 52) + (left == 1 ? 9 : 0), 27, 9, 9);
        }
    }

    private static int mount(BufferBuilder b, Matrix4f m, LivingEntity v) {
        int hp = Mth.ceil(v.getHealth()), hearts = Math.min(30, (int) (v.getMaxHealth() + 0.5f) / 2);
        for (int i = 0; i < hearts; i++) {
            int x = 173 - i % 10 * 8, y = -17 - i / 10 * 10, left = hp - i * 2;
            quad(b, m, x, y, 0.3f, 52, 9, 9, 9);
            if (left > 0) quad(b, m, x, y, 0.35f, left == 1 ? 97 : 88, 9, 9, 9);
        }
        return -17 - Math.max(0, (hearts - 1) / 10) * 10;
    }

    private static void quad(BufferBuilder b, Matrix4f m, float x, float y, float z, float u, float v, float w, float h) {
        b.vertex(m, x, y + h, z).uv(u / 256, (v + h) / 256).endVertex();
        b.vertex(m, x + w, y + h, z).uv((u + w) / 256, (v + h) / 256).endVertex();
        b.vertex(m, x + w, y, z).uv((u + w) / 256, v / 256).endVertex();
        b.vertex(m, x, y, z).uv(u / 256, v / 256).endVertex();
    }

    private ArmStatus() {
    }
}
