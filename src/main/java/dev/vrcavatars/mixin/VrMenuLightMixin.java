package dev.vrcavatars.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Vivecraft lights menus like any other thing in the world, so that they can hardly be read at night. They are fully lit here. */
@Pseudo
@Mixin(targets = "org.vivecraft.client_vr.render.helpers.VREffectsHelper", remap = false)
abstract class VrMenuLightMixin {
    @Redirect(method = "renderScreen", at = @At(value = "INVOKE", target = "Lorg/vivecraft/mod_compat_vr/shaders/ShadersHelper;ShaderLight()I"), remap = false, require = 0)
    private static int vrcavatars$bright() {
        return 15;
    }
}
