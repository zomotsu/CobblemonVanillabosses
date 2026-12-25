package com.zomotsu.bossesmod.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.zomotsu.bossesmod.client.CameraShake;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Там же игра качает камеру, когда ранят игрока. */
@Mixin(GameRenderer.class)
public abstract class CameraShakeMixin {

    @Inject(method = "bobHurt", at = @At("HEAD"))
    private void bossesmod$shake(PoseStack stack, float partialTick, CallbackInfo ci) {
        CameraShake.apply(stack, partialTick);
    }
}
