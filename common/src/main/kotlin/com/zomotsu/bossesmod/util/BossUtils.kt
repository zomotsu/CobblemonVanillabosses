package com.zomotsu.bossesmod.util

import com.cobblemon.mod.common.Cobblemon
import com.cobblemon.mod.common.util.party
import com.zomotsu.bossesmod.config.BossBattleConfig
import com.zomotsu.bossesmod.config.BossesConfig
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity
import com.zomotsu.bossesmod.battle.RaidFinale
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.boss.EnderDragonPart
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.monster.ElderGuardian
import net.minecraft.world.entity.monster.warden.Warden

object BossUtils {

    val WITHER_SPECIES_ID = ResourceLocation.fromNamespaceAndPath("cobblemon_vanilla_bosses", "vanilla_wither")
    val WARDEN_SPECIES_ID = ResourceLocation.fromNamespaceAndPath("cobblemon_vanilla_bosses", "vanilla_warden")
    val DRAGON_SPECIES_ID = ResourceLocation.fromNamespaceAndPath("cobblemon_vanilla_bosses", "vanilla_ender_dragon")
    val ELDER_GUARDIAN_SPECIES_ID = ResourceLocation.fromNamespaceAndPath("cobblemon_vanilla_bosses", "vanilla_elder_guardian")

    fun resolveBossEntity(entity: Entity?): LivingEntity? {
        if (entity == null) return null
        if (entity is EnderDragonPart) return resolveBossEntity(entity.parentMob)
        // Двойник только играет гибель босса рейда: ни боя, ни добычи
        if (RaidFinale.isDouble(entity)) return null
        if (entity is WitherBoss || entity is Warden || entity is EnderDragon || entity is ElderGuardian) {
            return entity as LivingEntity
        }
        return null
    }

    fun isBossEntity(entity: Entity?): Boolean = resolveBossEntity(entity) != null

    fun isBossWorldBattleEnabled(boss: LivingEntity): Boolean = when (boss) {
        is WitherBoss -> BossesConfig.WITHER_WORLD_BATTLE_ENABLED.get()
        is Warden -> BossesConfig.WARDEN_WORLD_BATTLE_ENABLED.get()
        is EnderDragon -> BossesConfig.ENDER_DRAGON_WORLD_BATTLE_ENABLED.get()
        is ElderGuardian -> BossesConfig.ELDER_GUARDIAN_WORLD_BATTLE_ENABLED.get()
        else -> false
    }

    fun isBossRaidEnabled(bossId: ResourceLocation): Boolean = when (bossId.path) {
        "raid_wither", "vanilla_wither" -> BossesConfig.WITHER_RAID_ENABLED.get()
        "raid_warden", "vanilla_warden" -> BossesConfig.WARDEN_RAID_ENABLED.get()
        "raid_wither_hard" -> BossesConfig.WITHER_RAID_ENABLED.get() && BossesConfig.WITHER_HARD_RAID_ENABLED.get()
        "raid_ender_dragon_hard" -> BossesConfig.ENDER_DRAGON_RAID_ENABLED.get() && BossesConfig.ENDER_DRAGON_HARD_RAID_ENABLED.get()
        "raid_elder_guardian_hard" -> BossesConfig.ELDER_GUARDIAN_RAID_ENABLED.get() && BossesConfig.ELDER_GUARDIAN_HARD_RAID_ENABLED.get()
        "raid_warden_hard" -> BossesConfig.WARDEN_RAID_ENABLED.get() && BossesConfig.WARDEN_HARD_RAID_ENABLED.get()
        "raid_ender_dragon", "vanilla_ender_dragon" -> BossesConfig.ENDER_DRAGON_RAID_ENABLED.get()
        "raid_elder_guardian", "vanilla_elder_guardian" -> BossesConfig.ELDER_GUARDIAN_RAID_ENABLED.get()
        else -> true
    }

    fun getBossSpeciesIdentifier(boss: LivingEntity): ResourceLocation? = when (boss) {
        is WitherBoss -> WITHER_SPECIES_ID
        is Warden -> WARDEN_SPECIES_ID
        is EnderDragon -> DRAGON_SPECIES_ID
        is ElderGuardian -> ELDER_GUARDIAN_SPECIES_ID
        else -> null
    }

    fun getEffectiveMaxBossLevel(entryMaxLevel: Int = 0): Int {
        val globalCap = if (BossesConfig.ALLOW_BOSSES_ABOVE_LEVEL_CAP.get()) {
            BossesConfig.MAX_BOSS_LEVEL.get().coerceIn(1, 9999)
        } else {
            Cobblemon.config.maxPokemonLevel
        }
        return if (entryMaxLevel > 0) minOf(entryMaxLevel, globalCap) else globalCap
    }

    /**
     * Вычисляет уровень босса из загруженного JSON-конфига (fixedLevel, minLevel, levelOffsetFromParty, maxLevel)
     * и выбранной сложности. fixedLevel от сложности не зависит.
     */
    fun calculateBossLevel(boss: LivingEntity, player: ServerPlayer): Int {
        val entry = BossBattleConfig.getEntry(boss)
        val fixedLevel = entry?.fixedLevel ?: 0
        if (fixedLevel > 0) {
            return fixedLevel.coerceIn(1, getEffectiveMaxBossLevel(0))
        }

        val minLevel = entry?.minLevel ?: when (boss) {
            is WitherBoss -> 65
            is Warden -> 75
            is EnderDragon -> 80
            is ElderGuardian -> 55
            else -> 60
        }
        val difficulty = BossesConfig.DIFFICULTY.get()
        val shift = difficulty.levelShift(boss)
        val offset = (entry?.levelOffsetFromParty ?: 15) + shift

        val strongestPartyLevel = player.party().maxOfOrNull { it.level } ?: minLevel
        val scaled = maxOf(difficulty.minLevel(minLevel), strongestPartyLevel + offset)
        val cap = getEffectiveMaxBossLevel(entry?.maxLevel?.takeIf { it > 0 }?.let { maxOf(1, it + shift) } ?: 0)

        return scaled.coerceIn(1, cap)
    }
}
