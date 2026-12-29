package com.zomotsu.bossesmod.battle

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity
import com.zomotsu.bossesmod.util.BossUtils
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.monster.ElderGuardian
import net.minecraft.world.entity.monster.warden.Warden

/** Какой это босс: сам моб мира или покемон, который играет его в рейде. [scale] — размер в сложном рейде. */
enum class BossKind(val scale: Double) {
    WITHER(1.35), WARDEN(1.25), DRAGON(1.0), GUARDIAN(1.25);

    companion object {
        @JvmStatic
        fun of(entity: Entity): BossKind? = when (entity) {
            is WitherBoss -> WITHER
            is Warden -> WARDEN
            is EnderDragon -> DRAGON
            is ElderGuardian -> GUARDIAN
            is PokemonEntity -> when (entity.pokemon.species.resourceIdentifier) {
                BossUtils.WITHER_SPECIES_ID -> WITHER
                BossUtils.WARDEN_SPECIES_ID -> WARDEN
                BossUtils.DRAGON_SPECIES_ID -> DRAGON
                BossUtils.ELDER_GUARDIAN_SPECIES_ID -> GUARDIAN
                else -> null
            }
            else -> null
        }
    }
}
