package com.zomotsu.bossesmod.mixin.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.zomotsu.bossesmod.client.BossAnimations;
import net.minecraft.client.renderer.entity.EnderDragonRenderer;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Ванильные лучи гибели вырезали бы дыры в небе боя и в луне, поэтому в финале свои, их рисует MoveEffects. */
@Mixin(EnderDragonRenderer.class)
public abstract class DragonRaysMixin {

    @WrapWithCondition(
        method = "render(Lnet/minecraft/world/entity/boss/enderdragon/EnderDragon;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EnderDragonRenderer;renderRays(Lcom/mojang/blaze3d/vertex/PoseStack;FLcom/mojang/blaze3d/vertex/VertexConsumer;)V")
    )
    private boolean bossesmod$ownRays(PoseStack poseStack, float part, VertexConsumer buffer, @Local(argsOnly = true) EnderDragon dragon) {
        return !BossAnimations.isPerishing(dragon);
    }
}
