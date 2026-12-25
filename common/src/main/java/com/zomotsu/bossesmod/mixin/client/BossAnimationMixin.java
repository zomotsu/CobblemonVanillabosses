package com.zomotsu.bossesmod.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.zomotsu.bossesmod.client.BossAnimations;
import com.zomotsu.bossesmod.client.BossBones;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Двигает модель босса в бою: дыхание, рывки, отдача. Сама сущность стоит на месте. */
@Mixin(EntityRenderDispatcher.class)
public abstract class BossAnimationMixin {

    @Unique
    private static final String RENDER =
        "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";

    @Inject(method = "render", at = @At(value = "INVOKE", target = RENDER))
    private void bossesmod$beginPose(
        Entity entity, double x, double y, double z, float yaw, float partialTick, PoseStack poseStack,
        MultiBufferSource buffer, int light, CallbackInfo ci
    ) {
        if (BossAnimations.isBoss(entity)) {
            poseStack.pushPose();
            BossBones.begin(poseStack);
            BossAnimations.apply(entity, partialTick, poseStack);
        }
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = RENDER, shift = At.Shift.AFTER))
    private void bossesmod$endPose(
        Entity entity, double x, double y, double z, float yaw, float partialTick, PoseStack poseStack,
        MultiBufferSource buffer, int light, CallbackInfo ci
    ) {
        if (BossAnimations.isBoss(entity)) {
            poseStack.popPose();
        }
    }
}
