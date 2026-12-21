package com.zomotsu.bossesmod.worldgen

import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration

data class BossRaidCrystalConfig(
    val bossId: ResourceLocation,
    val mode: String
) : FeatureConfiguration {

    companion object {
        val CODEC: Codec<BossRaidCrystalConfig> = RecordCodecBuilder.create { instance ->
            instance.group(
                ResourceLocation.CODEC.fieldOf("boss_id").forGetter(BossRaidCrystalConfig::bossId),
                Codec.STRING.fieldOf("mode").forGetter(BossRaidCrystalConfig::mode)
            ).apply(instance, ::BossRaidCrystalConfig)
        }
    }
}
