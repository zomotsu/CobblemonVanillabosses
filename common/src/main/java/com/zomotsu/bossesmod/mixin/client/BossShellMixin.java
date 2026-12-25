package com.zomotsu.bossesmod.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.zomotsu.bossesmod.client.BossAnimations;
import com.zomotsu.bossesmod.client.BossBones;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.EnergySwirlLayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Броня Иссушителя — отдельная модель; без этого она стояла бы на месте, пока он двигает головами. */
@Mixin(EnergySwirlLayer.class)
public abstract class BossShellMixin {

    @Shadow
    protected abstract EntityModel<?> model();

    /** Умирающий Иссушитель теряет броню. */
    @Inject(
        method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/Entity;FFFFFF)V", at = @At("HEAD"), cancellable = true
    )
    private void bossesmod$dropShell(
        PoseStack poseStack, MultiBufferSource buffer, int light, Entity entity, float limbSwing, float limbSwingAmount,
        float partialTick, float age, float yaw, float pitch, CallbackInfo ci
    ) {
        if (BossAnimations.isBoss(entity) && BossAnimations.isPerishing(entity)) {
            ci.cancel();
        }
    }

    @Inject(
        method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/Entity;FFFFFF)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V", shift = At.Shift.AFTER)
    )
    private void bossesmod$poseShell(
        PoseStack poseStack, MultiBufferSource buffer, int light, Entity entity, float limbSwing, float limbSwingAmount,
        float partialTick, float age, float yaw, float pitch, CallbackInfo ci
    ) {
        if (BossAnimations.isBoss(entity)) {
            BossBones.pose(entity, this.model(), partialTick);
        }
    }
}
