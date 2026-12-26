package dev.vrcavatars.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.vrcavatars.client.vr.VrMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While a menu is open Vivecraft shows grey boxes for the hands; with an avatar its own hands are there already. */
@Pseudo
@Mixin(targets = "org.vivecraft.client_vr.render.helpers.VRArmHelper", remap = false)
abstract class VrMenuHandMixin {
    @Inject(method = "renderMenuHand", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void vrcavatars$ownHands(int controller, boolean depthAlways, PoseStack ps, CallbackInfo ci) {
        if (VrMode.embodied()) ci.cancel();
    }
}
