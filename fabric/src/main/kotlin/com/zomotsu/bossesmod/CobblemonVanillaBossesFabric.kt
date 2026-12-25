package com.zomotsu.bossesmod

import com.zomotsu.bossesmod.config.BossesConfig
import com.zomotsu.bossesmod.event.BossEventListener
import com.zomotsu.bossesmod.network.BossNetwork
import com.zomotsu.bossesmod.network.BossMovePayload
import com.zomotsu.bossesmod.network.BossPosePayload
import com.zomotsu.bossesmod.network.WorldBattleFlagsPayload
import com.zomotsu.bossesmod.worldgen.BossRaidCrystalFeature
import com.zomotsu.bossesmod.worldgen.ModFeatures
import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.NeoForgeConfigRegistry
import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.NeoForgeModConfigEvents
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.biome.v1.BiomeModifications
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.event.player.UseEntityCallback
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.TagKey
import net.minecraft.world.InteractionResult
import net.minecraft.world.level.levelgen.GenerationStep
import net.neoforged.fml.config.ModConfig

/**
 * Fabric entry point: connects the shared [CobblemonVanillaBosses] to Fabric API. The NeoForge events that Fabric API
 * has no counterpart for (heal, effect applicable, projectile impact) are mixins in com.zomotsu.bossesmod.fabric.mixin.
 */
class CobblemonVanillaBossesFabric : ModInitializer {

    override fun onInitialize() {
        Platform.set(FabricPlatform)
        NeoForgeConfigRegistry.INSTANCE.register(CobblemonVanillaBosses.MODID, ModConfig.Type.COMMON, BossesConfig.SPEC)

        Registry.register(BuiltInRegistries.FEATURE, ModFeatures.BOSS_RAID_CRYSTAL_ID, BossRaidCrystalFeature())
        addRaidCrystalsToBiomes()

        PayloadTypeRegistry.playS2C().register(WorldBattleFlagsPayload.TYPE, WorldBattleFlagsPayload.STREAM_CODEC)
        PayloadTypeRegistry.playS2C().register(BossPosePayload.TYPE, BossPosePayload.STREAM_CODEC)
        PayloadTypeRegistry.playS2C().register(BossMovePayload.TYPE, BossMovePayload.STREAM_CODEC)
        NeoForgeModConfigEvents.reloading(CobblemonVanillaBosses.MODID).register { config ->
            if (config.spec === BossesConfig.SPEC) BossNetwork.onConfigReloaded()
        }

        registerEvents()

        CobblemonVanillaBosses.init()
        CobblemonVanillaBosses.setup()
    }

    private fun registerEvents() {
        ServerLifecycleEvents.SERVER_STARTING.register { server -> FabricPlatform.server = server }
        ServerLifecycleEvents.SERVER_STOPPED.register { _ -> FabricPlatform.server = null }

        ServerTickEvents.END_SERVER_TICK.register(BossEventListener::onServerTick)

        // LivingIncomingDamageEvent: Fabric API asks at the same place in LivingEntity.hurt.
        ServerLivingEntityEvents.ALLOW_DAMAGE.register { entity, source, _ ->
            !BossEventListener.shouldCancelDamage(entity) && !BossEventListener.shouldMobLeavePlayerAlone(entity, source) &&
                !BossEventListener.shouldBossHitBecomeBattle(entity, source)
        }
        ServerLivingEntityEvents.AFTER_DEATH.register { entity, _ -> BossEventListener.onLivingDeath(entity) }

        // PlayerInteractEvent.EntityInteract: the plain interaction, not the one at a point on the entity
        // (that one comes with a hit result, as NeoForge's EntityInteractSpecific).
        UseEntityCallback.EVENT.register { player, level, hand, entity, hitResult ->
            when {
                level.isClientSide || hitResult != null -> InteractionResult.PASS
                BossEventListener.onPlayerInteractEntity(player, hand, entity) -> InteractionResult.SUCCESS
                else -> InteractionResult.PASS
            }
        }

        ServerPlayConnectionEvents.JOIN.register { handler, _, _ -> BossEventListener.onPlayerLoggedIn(handler.player) }
        ServerPlayConnectionEvents.DISCONNECT.register { handler, _ -> BossEventListener.onPlayerLoggedOut(handler.player) }

        ServerEntityEvents.ENTITY_LOAD.register(BossEventListener::onEntityJoinLevel)
        ServerEntityEvents.ENTITY_UNLOAD.register(BossEventListener::onEntityLeaveLevel)
    }

    /** What the NeoForge biome modifiers (data/cobblemon_vanilla_bosses/neoforge/biome_modifier) do. */
    private fun addRaidCrystalsToBiomes() {
        for ((feature, biomes, step) in ModFeatures.RAID_CRYSTAL_PLACEMENTS) {
            val selector = if (biomes.startsWith("#")) {
                BiomeSelectors.tag(TagKey.create(Registries.BIOME, ResourceLocation.parse(biomes.substring(1))))
            } else {
                BiomeSelectors.includeByKey(ResourceKey.create(Registries.BIOME, ResourceLocation.parse(biomes)))
            }
            BiomeModifications.addFeature(
                selector,
                GenerationStep.Decoration.valueOf(step.uppercase()),
                ResourceKey.create(
                    Registries.PLACED_FEATURE,
                    ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, feature)
                )
            )
        }
    }
}
