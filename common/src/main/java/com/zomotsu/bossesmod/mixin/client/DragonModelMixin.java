package com.zomotsu.bossesmod.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.zomotsu.bossesmod.client.BossBones;
import com.zomotsu.bossesmod.client.DragonPoses;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EnderDragonRenderer;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Дракон собирает шею, голову и крылья прямо при рисовании; здесь к ним добавляется движение атаки. */
@Mixin(EnderDragonRenderer.DragonModel.class)
public abstract class DragonModelMixin {

    @Shadow @Final private ModelPart head;
    @Shadow @Final private ModelPart jaw;
    @Shadow @Final private ModelPart leftWing;
    @Shadow @Final private ModelPart leftWingTip;
    @Shadow @Final private ModelPart rightWing;
    @Shadow @Final private ModelPart rightWingTip;
    @Shadow private EnderDragon entity;
    @Shadow private float a;

    private static final String RENDER = "renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V";
    private static final String PART = "Lnet/minecraft/client/model/geom/ModelPart;render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V";

    @Inject(method = RENDER, at = @At("HEAD"))
    private void bossesmod$begin(PoseStack poseStack, VertexConsumer buffer, int light, int overlay, int color, CallbackInfo ci) {
        DragonPoses.begin(this.entity, this.a);
    }

    @ModifyExpressionValue(method = RENDER, at = @At(value = "INVOKE", target = "Lnet/minecraft/util/Mth;lerp(FFF)F"))
    private float bossesmod$flap(float flap) {
        return DragonPoses.flap(this.entity, this.a, flap);
    }

    // Модель сама переводит эти числа в градусы: наклон умножает на 7,5
    @WrapOperation(method = RENDER, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/boss/enderdragon/EnderDragon;getHeadPartYOffset(I[D[D)F"))
    private float bossesmod$neck(EnderDragon dragon, int part, double[] spine, double[] own, Operation<Float> original) {
        return original.call(dragon, part, spine, own) + DragonPoses.bend(part) / 7.5F;
    }

    @WrapOperation(method = RENDER, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/boss/enderdragon/EnderDragon;getLatencyPos(IF)[D"))
    private double[] bossesmod$tail(EnderDragon dragon, int index, float partialTick, Operation<double[]> original) {
        double[] place = original.call(dragon, index, partialTick);
        if (index >= 12) {
            place[1] += DragonPoses.tail(index - 12) / 7.5F;
        }
        return place;
    }

    /** Второй вызов рисует голову: первый, в цикле, рисует шею. */
    @Inject(method = RENDER, at = @At(value = "INVOKE", target = PART, ordinal = 1))
    private void bossesmod$head(PoseStack poseStack, VertexConsumer buffer, int light, int overlay, int color, CallbackInfo ci) {
        DragonPoses.head(this.head, this.jaw);
        BossBones.captureDragon(this.entity, this.head, poseStack);
    }

    @Inject(
        method = RENDER,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EnderDragonRenderer$DragonModel;renderSide(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFLnet/minecraft/client/model/geom/ModelPart;Lnet/minecraft/client/model/geom/ModelPart;Lnet/minecraft/client/model/geom/ModelPart;Lnet/minecraft/client/model/geom/ModelPart;Lnet/minecraft/client/model/geom/ModelPart;Lnet/minecraft/client/model/geom/ModelPart;Lnet/minecraft/client/model/geom/ModelPart;I)V", ordinal = 0)
    )
    private void bossesmod$wings(PoseStack poseStack, VertexConsumer buffer, int light, int overlay, int color, CallbackInfo ci) {
        DragonPoses.wings(this.leftWing, this.leftWingTip, this.rightWing, this.rightWingTip);
    }
}
