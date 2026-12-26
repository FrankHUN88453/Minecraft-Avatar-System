package dev.vrcavatars.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.vrcavatars.client.vr.VrMode;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Makes things held in VR smaller. At this point the origin is the controller, so they shrink towards the hand. */
@Pseudo
@Mixin(targets = "org.vivecraft.client_vr.render.VivecraftItemRendering", remap = false)
abstract class VrItemSizeMixin {
    @Inject(method = "applyFirstPersonItemTransforms", at = @At("HEAD"), remap = false, require = 0)
    private static void vrcavatars$size(PoseStack ps, @Coerce Enum<?> type, boolean main, AbstractClientPlayer player, float equipped, float pt, ItemStack stack, InteractionHand hand, CallbackInfo ci) {
        float s = switch (type.name()) {
            case "BLOCK_3D", "BLOCK_ITEM" -> VrMode.itemSize(true);
            case "BLOCK_STICK" -> VrMode.stickSize();
            // these have to match where the hands really are
            case "BOW_SEATED", "BOW_ROOMSCALE", "BOW_ROOMSCALE_DRAWING", "CROSSBOW", "TELESCOPE", "MAP", "SHIELD" -> 1;
            default -> VrMode.itemSize(false);
        };
        if (s != 1) ps.scale(s, s, s);
    }
}
