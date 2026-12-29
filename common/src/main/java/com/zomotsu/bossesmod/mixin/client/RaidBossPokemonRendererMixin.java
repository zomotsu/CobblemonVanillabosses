package com.zomotsu.bossesmod.mixin.client;

import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.zomotsu.bossesmod.client.ClientBossCaches;
import com.zomotsu.bossesmod.client.RaidDummies;

/**
 * Подменяет рендер куклы Замены на 3D-модель ванильного босса для сущностей PokemonEntity
 * с видами из пространства имён cobblemon_vanilla_bosses (например, внутри рейдовой арены Raid Dens).
 * Не импортирует классы cobblemonraiddens, поэтому безопасно работает даже без установленного мода Raid Dens.
 */
@Mixin(value = PokemonRenderer.class, remap = false)
public abstract class RaidBossPokemonRendererMixin {

    @Unique
    private static final String BOSSESMOD_NAMESPACE = "cobblemon_vanilla_bosses";


    @Inject(
        method = "render(Lcom/cobblemon/mod/common/entity/pokemon/PokemonEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
        at = @At("HEAD"),
        cancellable = true,
        remap = false
    )
    private void bossesmod$renderVanillaBossInRaid(
        PokemonEntity entity,
        float entityYaw,
        float partialTicks,
        PoseStack poseMatrix,
        MultiBufferSource buffer,
        int packedLight,
        CallbackInfo ci
    ) {
        if (entity == null || entity.getPokemon() == null) return;
        ResourceLocation speciesId = entity.getPokemon().getSpecies().getResourceIdentifier();
        if (!BOSSESMOD_NAMESPACE.equals(speciesId.getNamespace())) return;
        // Босс сложного рейда ещё не вылез или уже уступил место двойнику
        if (entity.isInvisible()) {
            ci.cancel();
            return;
        }

        LivingEntity dummy = bossesmod$getOrCreateDummy(entity.level(), speciesId);
        if (dummy == null) return;

        bossesmod$syncTransform(dummy, entity);
        boolean moves = RaidDummies.prepare(dummy, entity, partialTicks);

        poseMatrix.pushPose();
        try {
            float scale = moves ? 1.0f : bossesmod$scaleForRaidArena(speciesId);
            if (dummy instanceof ElderGuardian && !moves) {
                poseMatrix.translate(0.0, 0.5, 0.0);
            }
            if (dummy instanceof EnderDragon && !moves) {
                // Чуть приподнимаем дракона, чтобы крылья не уходили в пол арены
                poseMatrix.translate(0.0, 0.85, 0.0);
                // Ванильная модель EnderDragon развёрнута на 180° относительно стандартных мобов
                poseMatrix.mulPose(Axis.YP.rotationDegrees(180.0f));
            }
            poseMatrix.scale(scale, scale, scale);

            EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
            dispatcher.render(dummy, 0.0, 0.0, 0.0, entityYaw, partialTicks, poseMatrix, buffer, packedLight);
            ci.cancel();
        } catch (Throwable ignored) {
            // При любой ошибке рендера откатываемся к стандартному рендеру Cobblemon
        } finally {
            poseMatrix.popPose();
        }
    }

    @Unique
    private static LivingEntity bossesmod$getOrCreateDummy(Level level, ResourceLocation speciesId) {
        if (level == null) return null;
        return ClientBossCaches.RAID_RENDER.getOrCreate(level, speciesId, id -> switch (id.getPath()) {
            case "vanilla_wither" -> EntityType.WITHER.create(level);
            case "vanilla_warden" -> EntityType.WARDEN.create(level);
            case "vanilla_ender_dragon" -> EntityType.ENDER_DRAGON.create(level);
            case "vanilla_elder_guardian" -> EntityType.ELDER_GUARDIAN.create(level);
            default -> null;
        });
    }

    @Unique
    private static void bossesmod$syncTransform(LivingEntity dummy, PokemonEntity source) {
        float yBody = source.yBodyRot;
        float yBodyO = source.yBodyRotO;
        float yHead = source.yHeadRot;
        float yHeadO = source.yHeadRotO;
        float yRot = source.getYRot();
        float yRotO = source.yRotO;

        if (dummy instanceof EnderDragon) {
            yBody += 180.0f;
            yBodyO += 180.0f;
            yHead += 180.0f;
            yHeadO += 180.0f;
            yRot += 180.0f;
            yRotO += 180.0f;
        }

        dummy.yBodyRotO = yBodyO;
        dummy.yBodyRot = yBody;
        dummy.yHeadRotO = yHeadO;
        dummy.yHeadRot = yHead;
        dummy.yRotO = yRotO;
        dummy.setYRot(yRot);
        dummy.xRotO = source.xRotO;
        dummy.setXRot(source.getXRot());
        dummy.tickCount = source.tickCount;

        if (dummy instanceof WitherBoss wither) {
            wither.setInvulnerableTicks(0);
        }
    }

    @Unique
    private static float bossesmod$scaleForRaidArena(ResourceLocation speciesId) {
        return switch (speciesId.getPath()) {
            case "vanilla_ender_dragon" -> 0.68f;
            case "vanilla_warden" -> 1.15f;
            case "vanilla_wither" -> 1.10f;
            case "vanilla_elder_guardian" -> 1.15f;
            default -> 1.0f;
        };
    }
}
