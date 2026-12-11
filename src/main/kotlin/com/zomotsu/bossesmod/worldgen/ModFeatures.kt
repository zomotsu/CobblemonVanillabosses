package com.zomotsu.bossesmod.worldgen

import com.zomotsu.bossesmod.CobblemonVanillaBosses
import net.minecraft.core.registries.Registries
import net.minecraft.world.level.levelgen.feature.Feature
import net.neoforged.bus.api.IEventBus
import net.neoforged.neoforge.registries.DeferredHolder
import net.neoforged.neoforge.registries.DeferredRegister

object ModFeatures {
    val FEATURES: DeferredRegister<Feature<*>> =
        DeferredRegister.create(Registries.FEATURE, CobblemonVanillaBosses.MODID)

    val BOSS_RAID_CRYSTAL: DeferredHolder<Feature<*>, BossRaidCrystalFeature> =
        FEATURES.register("boss_raid_crystal") { -> BossRaidCrystalFeature() }

    fun register(modEventBus: IEventBus) {
        FEATURES.register(modEventBus)
    }
}
