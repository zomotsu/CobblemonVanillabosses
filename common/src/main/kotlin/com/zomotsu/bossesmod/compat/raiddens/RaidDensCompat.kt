package com.zomotsu.bossesmod.compat.raiddens

import com.cobblemon.mod.common.api.Priority
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity
import com.necro.raid.dens.common.data.raid.RaidTier
import com.necro.raid.dens.common.events.RaidEvents
import com.necro.raid.dens.common.registry.CustomRaidRegistries
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.config.BossBattleConfig
import com.zomotsu.bossesmod.config.BossesConfig
import com.zomotsu.bossesmod.mixin.EndDragonFightAccessor
import com.zomotsu.bossesmod.util.BossUtils
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.util.RandomSource
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.levelgen.Heightmap
import net.minecraft.world.level.levelgen.feature.EndPodiumFeature
import java.util.Optional

/**
 * Опциональная интеграция с Cobblemon Raid Dens (0.14.4 и новее, проверено на 0.14.11).
 * Регистрируется только если мод cobblemonraiddens загружен.
 */
object RaidDensCompat {

    private val RAID_ENDER_DRAGON_ID =
        ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "raid_ender_dragon")

    private val fallbackRandom = RandomSource.create()

    fun init() {
        // Запрещаем выдачу покемона-награды для всех видов cobblemon_vanilla_bosses (дополнение к max_catches: 0 и catch_rate: 0.0)
        RaidEvents.REWARD_POKEMON.subscribe(Priority.HIGHEST) { event ->
            val speciesId = event.pokemon.species.resourceIdentifier
            if (speciesId.namespace == CobblemonVanillaBosses.MODID) {
                event.cancel()
            }
        }

        // Подменяем босса нашего мода на Tier 5 босса, если отключён общий пул ИЛИ отключён рейд конкретного босса
        RaidEvents.SET_RAID.subscribe(Priority.HIGHEST) { event ->
            val current = event.raid ?: return@subscribe
            val currentId = current.id ?: return@subscribe
            if (currentId.namespace != CobblemonVanillaBosses.MODID) return@subscribe

            val specificRaidAllowed = BossUtils.isBossRaidEnabled(currentId)
            val generalPoolAllowed = BossesConfig.RAIDDENS_ALLOW_IN_GENERAL_POOL.get()
            if (specificRaidAllowed && generalPoolAllowed) return@subscribe

            var replacementId: ResourceLocation? = null
            repeat(12) {
                val candidate = CustomRaidRegistries.RAID_REGISTRY.getRandomRaidBoss(
                    fallbackRandom,
                    null,
                    RaidTier.TIER_FIVE,
                    null,
                    null,
                    null
                ) ?: return@repeat
                val isOurDisabledBoss = candidate.namespace == CobblemonVanillaBosses.MODID &&
                    (!generalPoolAllowed || !BossUtils.isBossRaidEnabled(candidate))
                if (!isOurDisabledBoss) {
                    replacementId = candidate
                    return@repeat
                }
            }

            val chosenId = replacementId ?: return@subscribe
            val replacement = CustomRaidRegistries.RAID_REGISTRY
                .requestRaidBoss(chosenId)
                .getNow(Optional.empty())
                .orElse(null) ?: return@subscribe
            event.setRaid(replacement)
        }

        // Победа в рейде на Эндер Дракона активирует портал выхода в Энде, если он ещё не открыт
        RaidEvents.RAID_END.subscribe(Priority.NORMAL) { event ->
            if (!event.isWin) return@subscribe
            if (event.raidBoss.id != RAID_ENDER_DRAGON_ID && event.raidBoss.id != HardRaid.DRAGON.hardId) return@subscribe
            if (!BossesConfig.ENDER_DRAGON_RAID_ACTIVATES_END_PORTAL.get()) return@subscribe

            val server = event.players.firstOrNull()?.server ?: return@subscribe
            server.execute {
                activateEndPortalAfterRaid(server)
            }
        }

        CobblemonVanillaBosses.LOGGER.info(
            "[RaidDensCompat] Интеграция с Cobblemon Raid Dens активирована."
        )
    }

    /**
     * Вызывается из RaidBossMixin после создания PokemonEntity рейдового босса.
     * Перечитывает BossBattleConfig на лету и, если raidLevel > 0, задаёт уровень босса
     * (с поддержкой превышения глобального капа Cobblemon при allowBossesAboveLevelCap = true).
     */
    fun applyRaidLevelOverride(entity: PokemonEntity?) {
        if (entity == null) return
        val pokemon = entity.pokemon
        val speciesId = pokemon.species.resourceIdentifier
        if (speciesId.namespace != CobblemonVanillaBosses.MODID) return

        BossBattleConfig.prepareBossSpeciesForBattle()
        val raidLevel = BossBattleConfig.getRaidLevel(speciesId)
        if (raidLevel <= 0) return

        val cap = BossUtils.getEffectiveMaxBossLevel()
        val targetLevel = raidLevel.coerceIn(1, cap)
        if (pokemon.level != targetLevel) {
            pokemon.level = targetLevel
            pokemon.currentHealth = pokemon.maxHealth
        }
    }

    private fun activateEndPortalAfterRaid(server: MinecraftServer) {
        val endLevel = server.getLevel(Level.END) ?: return
        val dragonFight = endLevel.dragonFight ?: return
        val accessor = dragonFight as EndDragonFightAccessor

        val alreadyKilledPreviously = dragonFight.hasPreviouslyKilledDragon()
        val isDragonCurrentlyKilled = accessor.`bossesmod$isDragonKilled`()

        // Повторное прохождение рейда после уже открытого портала и без активного боя — ничего не трогаем
        if (alreadyKilledPreviously && isDragonCurrentlyKilled) {
            return
        }

        val liveDragon = dragonFight.dragonUUID?.let { endLevel.getEntity(it) as? EnderDragon }
            ?: endLevel.getEntities(EntityType.ENDER_DRAGON) { it.isAlive }.firstOrNull()

        if (liveDragon != null) {
            dragonFight.setDragonKilled(liveDragon)
            liveDragon.discard()
            CobblemonVanillaBosses.LOGGER.info(
                "[RaidDensCompat] Рейд Эндер Дракона завершил активный EndDragonFight (живой дракон убран, портал открыт)."
            )
            return
        }

        // Принудительно загружаем центральный чанк Энда и находим существующий постамент из бедрока,
        // чтобы портал зажёгся ровно в нём (а не создался второй) и игра не спавнила нового дракона.
        endLevel.getChunk(0, 0)
        val origin = accessor.`bossesmod$getOrigin`()
        endLevel.getChunk(origin.x shr 4, origin.z shr 4)
        if (accessor.`bossesmod$getPortalLocation`() == null) {
            accessor.`bossesmod$invokeFindExitPortal`()
        }

        accessor.`bossesmod$setNeedsStateScanning`(false)
        accessor.`bossesmod$getDragonEvent`().isVisible = false
        accessor.`bossesmod$invokeSpawnExitPortal`(true)
        accessor.`bossesmod$invokeSpawnNewGateway`()

        if (!alreadyKilledPreviously) {
            val portalBase = accessor.`bossesmod$getPortalLocation`() ?: EndPodiumFeature.getLocation(origin)
            val eggPos = endLevel.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, portalBase)
            if (endLevel.getBlockState(eggPos).isAir) {
                endLevel.setBlockAndUpdate(eggPos, Blocks.DRAGON_EGG.defaultBlockState())
            }
        }

        accessor.`bossesmod$setPreviouslyKilled`(true)
        accessor.`bossesmod$setDragonKilledFlag`(true)
        CobblemonVanillaBosses.LOGGER.info(
            "[RaidDensCompat] Портал выхода и врата Энда активированы после победы в рейде на Эндер Дракона."
        )
    }
}
