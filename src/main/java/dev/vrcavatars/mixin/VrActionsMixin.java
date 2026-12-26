package dev.vrcavatars.mixin;

import dev.vrcavatars.client.vr.FingerActions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vivecraft tells SteamVR which inputs exist; finger positions are added to that list just before it is handed over. */
@Pseudo
@Mixin(targets = "org.vivecraft.client_vr.provider.openvr_lwjgl.MCOpenVR", remap = false)
abstract class VrActionsMixin {
    @Inject(method = "loadActionManifest", at = @At("HEAD"), remap = false, require = 0)
    private void vrcavatars$fingers(CallbackInfo ci) {
        FingerActions.add(java.nio.file.Path.of("openvr", "input"));
    }
}
