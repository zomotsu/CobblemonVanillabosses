package com.zomotsu.bossesmod.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.zomotsu.bossesmod.client.BossAnimations;
import com.zomotsu.bossesmod.client.BossBones;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Двигает кости босса в атаке и запоминает, где они в этом кадре: из них вылетают эффекты. */
@Mixin(LivingEntityRenderer.class)
public abstract class BossBonesMixin {

    @Shadow
    protected EntityModel<?> model;

    @Inject(
        method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V", shift = At.Shift.AFTER)
    )
    private void bossesmod$captureBones(
        LivingEntity entity, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int light, CallbackInfo ci
    ) {
        if (BossAnimations.isBoss(entity)) {
            BossBones.capture(entity, this.model, poseStack, partialTick);
        }
    }
}
