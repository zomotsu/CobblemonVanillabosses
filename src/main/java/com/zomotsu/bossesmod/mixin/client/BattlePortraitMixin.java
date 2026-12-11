package com.zomotsu.bossesmod.mixin.client;

import com.cobblemon.mod.common.api.gui.GuiUtilsKt;
import com.cobblemon.mod.common.client.gui.battle.BattleOverlay;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.level.Level;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Универсальная замена портретов для 4 видов cobblemon_vanilla_bosses:* во всех GUI
 * (боевой HUD Cobblemon, рейды Raid Dens, боковая панель Cobblemon Battle Extras и любые другие экраны,
 * вызывающие GuiUtilsKt.drawPosablePortrait).
 */
@Mixin(value = GuiUtilsKt.class, remap = false)
public abstract class BattlePortraitMixin {

    @Unique
    private static final ResourceLocation BOSSESMOD_WITHER_ID =
        ResourceLocation.fromNamespaceAndPath("cobblemon_vanilla_bosses", "vanilla_wither");
    @Unique
    private static final ResourceLocation BOSSESMOD_WARDEN_ID =
        ResourceLocation.fromNamespaceAndPath("cobblemon_vanilla_bosses", "vanilla_warden");
    @Unique
    private static final ResourceLocation BOSSESMOD_DRAGON_ID =
        ResourceLocation.fromNamespaceAndPath("cobblemon_vanilla_bosses", "vanilla_ender_dragon");
    @Unique
    private static final ResourceLocation BOSSESMOD_ELDER_GUARDIAN_ID =
        ResourceLocation.fromNamespaceAndPath("cobblemon_vanilla_bosses", "vanilla_elder_guardian");

    @Unique
    private static final Map<Level, Map<ResourceLocation, LivingEntity>> BOSSESMOD_PORTRAIT_CACHE = new WeakHashMap<>();

    @Inject(
        method = "drawPosablePortrait(Lnet/minecraft/resources/ResourceLocation;Lcom/mojang/blaze3d/vertex/PoseStack;FFZLcom/cobblemon/mod/common/client/render/models/blockbench/PosableState;FFFFFFZFFFF)V",
        at = @At("HEAD"),
        cancellable = true,
        remap = false
    )
    private static void bossesmod$renderBossPortrait(
        ResourceLocation identifier,
        PoseStack matrixStack,
        float scale,
        float contextScale,
        boolean reversed,
        PosableState state,
        float partialTicks,
        float limbSwing,
        float limbSwingAmount,
        float ageInTicks,
        float headYaw,
        float headPitch,
        boolean doQuirks,
        float r,
        float g,
        float b,
        float a,
        CallbackInfo ci
    ) {
        if (!bossesmod$isBossSpecies(identifier)) return;

        LivingEntity vanillaEntity = bossesmod$findBossEntity(identifier);
        if (vanillaEntity == null) return;

        if (bossesmod$renderEntityInPortrait(matrixStack, vanillaEntity, scale, reversed, partialTicks)) {
            ci.cancel();
        }
    }

    @Unique
    private static boolean bossesmod$isBossSpecies(ResourceLocation id) {
        return BOSSESMOD_WITHER_ID.equals(id)
            || BOSSESMOD_WARDEN_ID.equals(id)
            || BOSSESMOD_DRAGON_ID.equals(id)
            || BOSSESMOD_ELDER_GUARDIAN_ID.equals(id);
    }

    @Unique
    private static LivingEntity bossesmod$findBossEntity(ResourceLocation id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (BOSSESMOD_WITHER_ID.equals(id) && entity instanceof WitherBoss wither) return wither;
            if (BOSSESMOD_WARDEN_ID.equals(id) && entity instanceof Warden warden) return warden;
            if (BOSSESMOD_DRAGON_ID.equals(id) && entity instanceof EnderDragon dragon) return dragon;
            if (BOSSESMOD_ELDER_GUARDIAN_ID.equals(id) && entity instanceof ElderGuardian elderGuardian) return elderGuardian;
        }
        Map<ResourceLocation, LivingEntity> perLevel = BOSSESMOD_PORTRAIT_CACHE.computeIfAbsent(mc.level, k -> new HashMap<>());
        LivingEntity dummy = perLevel.computeIfAbsent(id, speciesId -> {
            if (BOSSESMOD_WITHER_ID.equals(speciesId)) return EntityType.WITHER.create(mc.level);
            if (BOSSESMOD_WARDEN_ID.equals(speciesId)) return EntityType.WARDEN.create(mc.level);
            if (BOSSESMOD_DRAGON_ID.equals(speciesId)) return EntityType.ENDER_DRAGON.create(mc.level);
            if (BOSSESMOD_ELDER_GUARDIAN_ID.equals(speciesId)) return EntityType.ELDER_GUARDIAN.create(mc.level);
            return null;
        });
        if (dummy != null) {
            if (dummy instanceof WitherBoss wither) {
                wither.setInvulnerableTicks(0);
            }
            if (mc.player != null) {
                dummy.tickCount = mc.player.tickCount;
            }
        }
        return dummy;
    }

    @Unique
    private static boolean bossesmod$renderEntityInPortrait(
        PoseStack matrixStack,
        LivingEntity entity,
        float scale,
        boolean reversed,
        float partialTicks
    ) {
        float effectiveScale = scale > 0.0f ? scale : 13.0f;
        Vector3f matrixScale = new Vector3f();
        matrixStack.last().pose().getScale(matrixScale);
        float poseScale = Math.max(0.01f, (Math.abs(matrixScale.x) + Math.abs(matrixScale.y)) * 0.5f);
        float effectiveCallScale = effectiveScale * poseScale;

        // Стандартный верхний BattleOverlay (scale=18f или >=13f при poseScale=1.0) оставляем без изменений.
        // Для мелких слотов (~16-20px, например боковая панель Cobblemon Battle Extras) увеличиваем масштаб в ~2.2x
        // и слегка смещаем фокус на голову/верхнюю часть босса.
        boolean isMiniSlot = effectiveCallScale < 12.5f;
        float miniBoost = isMiniSlot ? 2.2f : 1.0f;
        float entityScale = bossesmod$scaleFor(entity, effectiveScale) * miniBoost;

        float savedBodyRotO = entity.yBodyRotO;
        float savedBodyRot = entity.yBodyRot;
        float savedYRotO = entity.yRotO;
        float savedYRot = entity.getYRot();
        float savedHeadRotO = entity.yHeadRotO;
        float savedHeadRot = entity.yHeadRot;
        float savedXRotO = entity.xRotO;
        float savedXRot = entity.getXRot();

        RenderSystem.applyModelViewMatrix();
        matrixStack.pushPose();
        try {
            // Совмещаем центр портрета с базовой системой координат GuiUtilsKt.drawPosablePortrait
            double centerY = BattleOverlay.PORTRAIT_DIAMETER + 2.0 - 0.52 * effectiveScale;
            matrixStack.translate(0.0, centerY, 100.0);
            matrixStack.scale(entityScale, entityScale, -entityScale);

            float yawOffset = reversed ? -25.0f : 25.0f;
            float baseYaw = (entity instanceof EnderDragon) ? yawOffset : (180.0f + yawOffset);
            entity.yBodyRotO = baseYaw;
            entity.yBodyRot = baseYaw;
            entity.yRotO = baseYaw;
            entity.setYRot(baseYaw);
            entity.yHeadRotO = baseYaw;
            entity.yHeadRot = baseYaw;
            entity.xRotO = 0.0f;
            entity.setXRot(0.0f);

            Quaternionf cameraOrientation = new Quaternionf().rotateX(-0.15f);
            Quaternionf pose = new Quaternionf()
                .rotateZ((float) Math.PI)
                .mul(cameraOrientation);

            float halfHeight = entity.getBbHeight() * 0.5f * entity.getScale();
            Vector3f translation;
            if (entity instanceof EnderDragon) {
                translation = new Vector3f(0.0f, isMiniSlot ? 1.65f : 1.3f, 0.0f);
            } else if (entity instanceof ElderGuardian) {
                translation = new Vector3f(0.0f, isMiniSlot ? 1.32f : 1.18f, 0.0f);
            } else if (entity instanceof WitherBoss) {
                translation = new Vector3f(0.0f, halfHeight + (isMiniSlot ? 0.75f : 0.0f), 0.0f);
            } else if (entity instanceof Warden) {
                translation = new Vector3f(0.0f, halfHeight + (isMiniSlot ? 0.65f : 0.0f), 0.0f);
            } else {
                translation = new Vector3f(0.0f, halfHeight, 0.0f);
            }

            matrixStack.translate(translation.x, translation.y, translation.z);
            matrixStack.mulPose(pose);

            Lighting.setupForEntityInInventory();
            EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
            dispatcher.setRenderShadow(false);
            MultiBufferSource.BufferSource bufferSource = Minecraft.getInstance().renderBuffers().bufferSource();
            dispatcher.render(entity, 0.0, 0.0, 0.0, 0.0f, partialTicks, matrixStack, bufferSource, LightTexture.FULL_BRIGHT);
            bufferSource.endBatch();
            dispatcher.setRenderShadow(true);
            Lighting.setupFor3DItems();
            return true;
        } catch (Throwable ignored) {
            return false;
        } finally {
            matrixStack.popPose();
            entity.yBodyRotO = savedBodyRotO;
            entity.yBodyRot = savedBodyRot;
            entity.yRotO = savedYRotO;
            entity.setYRot(savedYRot);
            entity.yHeadRotO = savedHeadRotO;
            entity.yHeadRot = savedHeadRot;
            entity.xRotO = savedXRotO;
            entity.setXRot(savedXRot);
        }
    }

    @Unique
    private static float bossesmod$scaleFor(LivingEntity entity, float portraitScale) {
        if (entity instanceof EnderDragon)   return portraitScale * 0.16f;
        if (entity instanceof WitherBoss)    return portraitScale * 0.38f;
        if (entity instanceof Warden)        return portraitScale * 0.42f;
        if (entity instanceof ElderGuardian) return portraitScale * 0.40f;
        return portraitScale * 0.35f;
    }
}
