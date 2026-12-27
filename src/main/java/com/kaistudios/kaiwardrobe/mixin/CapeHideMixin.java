package com.kaistudios.kaiwardrobe.mixin;

import com.google.gson.JsonObject;
import com.kaistudios.kaiwardrobe.KaiWardrobe;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
public class CapeHideMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
    private void kaiwardrobe$hideCape(Avatar avatar, AvatarRenderState state, float tick, CallbackInfo ci) {
        JsonObject worn = KaiWardrobe.wornBy(avatar.getUUID());
        if (worn != null && (worn.has("wings") || worn.has("back"))) state.showCape = false;
    }
}
