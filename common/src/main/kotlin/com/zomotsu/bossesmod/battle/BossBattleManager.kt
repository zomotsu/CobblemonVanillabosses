package com.zomotsu.bossesmod.battle

import com.cobblemon.mod.common.api.battles.model.PokemonBattle
import com.cobblemon.mod.common.api.events.CobblemonEvents
import com.cobblemon.mod.common.api.events.battles.BattleEndedEvent
import com.cobblemon.mod.common.api.events.battles.BattleVictoryEvent
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies
import com.cobblemon.mod.common.battles.BattleFormat
import com.cobblemon.mod.common.battles.BattleRegistry
import com.cobblemon.mod.common.battles.BattleSide
import com.cobblemon.mod.common.battles.SuccessfulBattleStart
import com.cobblemon.mod.common.battles.actor.PlayerBattleActor
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon
import com.cobblemon.mod.common.util.party
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.Platform
import com.zomotsu.bossesmod.config.BossBattleConfig
import com.zomotsu.bossesmod.config.BossesConfig
import com.zomotsu.bossesmod.mixin.MobAccessor
import com.zomotsu.bossesmod.util.BossUtils
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.Pose
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.monster.ElderGuardian
import net.minecraft.world.entity.monster.warden.Warden
import net.minecraft.world.entity.monster.warden.WardenAi
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class ActiveBossBattle(
    val battle: PokemonBattle,
    val player: ServerPlayer,
    val boss: LivingEntity,
    val bossActor: BossBattleActor,
    val initialBossPos: Vec3,
    val initialHealth: Float
) {
    var roarTicks = 0
}

object BossBattleManager {

    private val activeBattlesByBoss = ConcurrentHashMap<UUID, ActiveBossBattle>()
    private val activeBattlesByBattleId = ConcurrentHashMap<UUID, ActiveBossBattle>()

    // Ожидающие завершения победы (WinInstruction вызывает battle.end() -> BATTLE_ENDED ДО BATTLE_VICTORY)
    private val pendingVictories = ConcurrentHashMap<UUID, ActiveBossBattle>()

    private val playerCooldowns = ConcurrentHashMap<UUID, Long>()

    /**
     * Маркер (Platform.hasFrozenMarker; NeoForge хранит его в persistentData, Fabric — тегом сущности): моб заморожен нашим боем (NoAI выставлен модом).
     * Сохраняется в NBT вместе с NoAI, поэтому после краша / выгрузки чанка посреди боя
     * BossEventListener.onEntityJoinLevel по нему снимает «зависшую» заморозку.
     */
    const val FROZEN_MARKER = "bossesmod_frozen"

    /** Длина ванильной анимации рёва. */
    private const val WARDEN_ROAR_TICKS = 84

    @Volatile
    var isExecutingLethalStrike = false
        private set

    fun init() {
        // В WinInstruction.kt порядок такой:
        //   battle.winners = winners; battle.losers = losers;
        //   battle.end() -> шлёт BATTLE_ENDED
        //   CobblemonEvents.BATTLE_VICTORY.post(...)
        // Поэтому при победе игрока BATTLE_ENDED не должен удалять запись — иначе BATTLE_VICTORY её не найдёт.
        CobblemonEvents.BATTLE_ENDED.subscribe { event ->
            val active = activeBattlesByBattleId[event.battle.battleId] ?: return@subscribe
            val server = active.player.server
            if (!server.isSameThread) {
                server.execute { processBattleEnded(event, active) }
            } else {
                processBattleEnded(event, active)
            }
        }

        CobblemonEvents.BATTLE_VICTORY.subscribe { event ->
            val active = pendingVictories.remove(event.battle.battleId)
                ?: activeBattlesByBattleId[event.battle.battleId]
                ?: return@subscribe
            val server = active.player.server
            if (!server.isSameThread) {
                server.execute { processVictory(event, active) }
            } else {
                processVictory(event, active)
            }
        }

        CobblemonVanillaBosses.LOGGER.info("BossBattleManager initialized with Cobblemon battle event hooks.")
    }

    /** Идёт бой или его финал: босс застыл и защищён. */
    fun isBattleActive(boss: LivingEntity): Boolean = isBattleActive(boss.uuid)

    fun isBattleActive(bossId: UUID): Boolean = activeBattlesByBoss.containsKey(bossId) || BossFinale.isRunning(bossId)

    fun getActiveBattle(boss: LivingEntity): ActiveBossBattle? = activeBattlesByBoss[boss.uuid]

    fun getActiveBattleByPlayer(player: ServerPlayer): ActiveBossBattle? =
        activeBattlesByBoss.values.firstOrNull { it.player.uuid == player.uuid }

    /**
     * @param silent не писать игроку причину отказа (авто-агро проверяет раз в секунду и иначе спамит в чат).
     */
    fun canStartBattle(player: ServerPlayer, boss: LivingEntity, silent: Boolean = false): Boolean {
        if (!boss.isAlive) return false
        if (!BossUtils.isBossWorldBattleEnabled(boss)) return false
        if (isBattleActive(boss) || DragonScene.isMoving(boss) || DragonScene.isMoving(player)) return false

        // Мобы с NoAI, выставленным не нами (статуи с карт / датапаков), не участвуют в боях:
        // иначе разморозка после боя навсегда «оживила» бы декорацию.
        if (boss is Mob && boss.isNoAi && !Platform.get().hasFrozenMarker(boss)) return false

        // Визер: запрещаем старт боя во время анимации призыва
        if (boss is WitherBoss && boss.invulnerableTicks > 0) {
            if (!silent) {
                player.sendSystemMessage(
                    Component.translatable("cobblemon_vanilla_bosses.battle.wither_summoning")
                )
            }
            return false
        }

        val cd = playerCooldowns[player.uuid]
        if (cd != null && System.currentTimeMillis() < cd) {
            if (!silent) {
                val remainingSec = ((cd - System.currentTimeMillis()) / 1000).coerceAtLeast(1)
                player.sendSystemMessage(
                    Component.translatable("cobblemon_vanilla_bosses.battle.cooldown", remainingSec)
                )
            }
            return false
        }

        val party = player.party()
        if (party.none { it.currentHealth > 0 }) {
            if (!silent) {
                player.sendSystemMessage(
                    Component.translatable("cobblemon_vanilla_bosses.battle.no_pokemon")
                )
            }
            return false
        }

        if (BattleRegistry.getBattleByParticipatingPlayer(player) != null) return false

        return true
    }

    fun startBattle(
        player: ServerPlayer,
        boss: LivingEntity,
        leadingPokemonUuid: UUID? = null,
        silent: Boolean = false,
        scene: Boolean = true
    ): Boolean {
        if (!canStartBattle(player, boss, silent)) return false
        // Сначала подъём к дракону; бой начнётся наверху
        if (scene && boss is EnderDragon && DragonScene.begin(player, boss, leadingPokemonUuid)) return true

        BossBattleConfig.prepareBossSpeciesForBattle()

        val speciesId = BossUtils.getBossSpeciesIdentifier(boss) ?: return false
        val species = PokemonSpecies.getByIdentifier(speciesId)
        if (species == null) {
            CobblemonVanillaBosses.LOGGER.error("Failed to find boss species: $speciesId")
            return false
        }

        val level = BossUtils.calculateBossLevel(boss, player)
        val pokemon = species.create(level)
        if (pokemon.level != level) {
            pokemon.level = level
        }

        // Before the moves and the ability: a new form resets them
        BossesConfig.DIFFICULTY.get().form?.let { pokemon.form = species.getFormByName(it) }
        BossBattleConfig.applyToPokemon(boss, pokemon)

        val bossHpRatio = (boss.health / boss.maxHealth).coerceIn(0.01f, 1.0f)
        pokemon.currentHealth = (pokemon.maxHealth * bossHpRatio).toInt().coerceAtLeast(1)

        val party = player.party()
        val playerTeam = party.toBattleTeam(
            clone = false,
            healPokemon = false,
            leadingPokemon = leadingPokemonUuid
        ).sortedBy { it.health <= 0 }

        if (playerTeam.isEmpty() || playerTeam.first().health <= 0) {
            player.sendSystemMessage(Component.translatable("cobblemon_vanilla_bosses.battle.no_pokemon"))
            return false
        }

        // До создания участников: Cobblemon выпускает покемона игрока между игроком и местом босса
        if (boss is WitherBoss || boss is Warden) standInFrontOf(player, boss)
        (boss as? MobAccessor)?.`bossesmod$getGoalSelector`()?.availableGoals?.forEach { it.stop() }

        val playerActor = PlayerBattleActor(player.uuid, playerTeam)
        val battlePokemon = BattlePokemon(pokemon)
        val bossActor = BossBattleActor(boss, battlePokemon)

        val side1 = BattleSide(playerActor)
        val side2 = BattleSide(bossActor)

        freeze(boss)
        boss.deltaMovement = Vec3.ZERO

        if (boss is EnderDragon) {
            boss.nearestCrystal = null
        }

        if (boss is ElderGuardian) {
            (boss as? Mob)?.target = null
            maintainElderGuardianPlayerProtection(player)
        }

        val battleResult = try {
            BattleRegistry.startBattle(BattleFormat.GEN_9_SINGLES, side1, side2)
        } catch (t: Throwable) {
            unfreeze(boss)
            CobblemonVanillaBosses.LOGGER.error("[BossBattle] Exception while starting battle with boss", t)
            return false
        }
        if (battleResult is SuccessfulBattleStart) {
            val battle = battleResult.battle
            val active = ActiveBossBattle(battle, player, boss, bossActor, boss.position(), boss.health)
            activeBattlesByBoss[boss.uuid] = active
            activeBattlesByBattleId[battle.battleId] = active
            if (scene) GroundScene.begin(player, boss)
            BossAttacks.roar(player, boss)

            player.sendSystemMessage(
                Component.translatable("cobblemon_vanilla_bosses.battle.boss_engaged")
            )
            CobblemonVanillaBosses.LOGGER.info(
                "[BossBattle] Started battle {} vs {} (Lv.{}, types={}, moves={})",
                battle.battleId,
                boss.type.description.string,
                level,
                species.types.map { it.name },
                pokemon.moveSet.getMoves().map { it.name }
            )
            return true
        } else {
            unfreeze(boss)
            CobblemonVanillaBosses.LOGGER.warn("Failed to start battle with boss: $battleResult")
            return false
        }
    }

    fun tick() {
        if (activeBattlesByBoss.isEmpty()) return

        val iterator = activeBattlesByBoss.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val active = entry.value
            val boss = active.boss
            val player = active.player
            val battle = active.battle

            if (pendingVictories.containsKey(battle.battleId)) {
                continue
            }

            if (!boss.isAlive || !player.isAlive || battle.ended) {
                iterator.remove()
                activeBattlesByBattleId.remove(battle.battleId)
                cleanupSideEffects(active)
                unfreeze(boss)
                continue
            }

            freeze(boss)
            boss.deltaMovement = Vec3.ZERO
            boss.hasImpulse = false

            // Варден: снимаем эффект Тьмы на игроке во время боя
            if (boss is Warden && player.hasEffect(MobEffects.DARKNESS)) {
                player.removeEffect(MobEffects.DARKNESS)
            }

            // Эндер Дракон: сбрасываем привязку к кристаллу Края
            if (boss is EnderDragon) {
                boss.nearestCrystal = null
            }

            // Древний страж: восстанавливаем запас воздуха игрока и снимаем Усталость во время боя
            if (boss is ElderGuardian) {
                maintainElderGuardianPlayerProtection(player)
            }

            val pokemon = active.bossActor.battlePokemon.effectedPokemon
            val ratio = (pokemon.currentHealth.toFloat() / pokemon.maxHealth.toFloat()).coerceIn(0f, 1f)
            val targetHealth = (ratio * boss.maxHealth).coerceAtLeast(1.0f)
            val lost = (boss.health - targetHealth) / boss.maxHealth
            if (lost > 0.005f) BossAttacks.onBossHurt(player, boss, lost)
            if (boss is Warden && boss.pose == Pose.ROARING && ++active.roarTicks > WARDEN_ROAR_TICKS) boss.pose = Pose.STANDING
            boss.health = targetHealth
        }
    }

    private fun processBattleEnded(event: BattleEndedEvent, active: ActiveBossBattle) {
        val battleId = event.battle.battleId

        if (pendingVictories.containsKey(battleId)) {
            CobblemonVanillaBosses.LOGGER.info(
                "[BossBattle] BATTLE_ENDED ({}): pendingVictory already registered, deferring to BATTLE_VICTORY",
                battleId
            )
            return
        }

        val playerWon = event.battle.winners.any { it.uuid == active.player.uuid }
        val bossLost = event.battle.losers.any { it.uuid == active.boss.uuid }
        if (playerWon && bossLost) {
            pendingVictories[battleId] = active
            CobblemonVanillaBosses.LOGGER.info(
                "[BossBattle] BATTLE_ENDED ({}): player {} won, deferring cleanup & lethal strike to BATTLE_VICTORY",
                battleId,
                active.player.name.string
            )
            return
        }

        // Бой закончился бегством, поражением или принудительной остановкой
        CobblemonVanillaBosses.LOGGER.info(
            "[BossBattle] BATTLE_ENDED ({}): non-victory result={}, unfreezing {}",
            battleId,
            event.result,
            active.boss.type.description.string
        )

        cleanup(active)
        cleanupSideEffects(active)
        unfreeze(active.boss)

        if (active.boss.isAlive && BossesConfig.HEAL_BOSS_ON_FLEE.get()) {
            active.boss.health = active.boss.maxHealth
        }

        val cdSeconds = BossesConfig.FLEE_COOLDOWN_SECONDS.get()
        playerCooldowns[active.player.uuid] = System.currentTimeMillis() + (cdSeconds * 1000L)

        val bossWon = event.battle.winners.any { it.uuid == active.boss.uuid }
        active.player.sendSystemMessage(
            Component.translatable(
                if (bossWon) "cobblemon_vanilla_bosses.battle.boss_won" else "cobblemon_vanilla_bosses.battle.boss_fled"
            )
        )
    }

    private fun processVictory(event: BattleVictoryEvent, active: ActiveBossBattle) {
        val battleId = event.battle.battleId
        val playerWon = event.winners.any { it.uuid == active.player.uuid }
        val bossLost = event.losers.any { it.uuid == active.boss.uuid }

        if (!playerWon || !bossLost) {
            CobblemonVanillaBosses.LOGGER.info(
                "[BossBattle] BATTLE_VICTORY ({}): playerWon={}, bossLost={}, cleaning up without lethal strike",
                battleId,
                playerWon,
                bossLost
            )
            cleanup(active)
            cleanupSideEffects(active)
            unfreeze(active.boss)
            return
        }

        CobblemonVanillaBosses.LOGGER.info(
            "[BossBattle] BATTLE_VICTORY ({}): player {} defeated boss {} -> cleaning up & executing lethal strike",
            battleId,
            active.player.name.string,
            active.boss.type.description.string
        )

        // Снимаем защиту и удаляем босса из активных боёв ДО смертельного удара
        cleanup(active)
        cleanupSideEffects(active)
        BossAttacks.stopRoar(active.boss)
        if (!BossFinale.begin(active.player, active.boss)) finishVictory(active.player, active.boss)
    }

    /** Побеждённый босс умирает по-настоящему, с добычей и опытом. */
    fun finishVictory(player: ServerPlayer, boss: LivingEntity) {
        unfreeze(boss)
        executeLethalStrike(player, boss)
    }

    fun forceEndBattleOnDisconnectOrUnload(active: ActiveBossBattle, healBoss: Boolean, reason: String) {
        CobblemonVanillaBosses.LOGGER.info(
            "[BossBattle] Force-ending battle {} ({}): boss={}",
            active.battle.battleId,
            reason,
            active.boss.type.description.string
        )
        cleanup(active)
        cleanupSideEffects(active)
        unfreeze(active.boss)
        if (healBoss && active.boss.isAlive && BossesConfig.HEAL_BOSS_ON_FLEE.get()) {
            active.boss.health = active.boss.maxHealth
        }
        try {
            if (!active.battle.ended) {
                active.battle.stop()
            }
        } catch (t: Throwable) {
            CobblemonVanillaBosses.LOGGER.error("[BossBattle] Error stopping battle during $reason", t)
        }
    }

    /**
     * Отзывает покемонов игрока, выпущенных в этот бой. Иначе Cobblemon удалит их сам, пока сервер перебирает сущности
     * вокруг выходящего игрока, и сервер изредка падает на этом переборе.
     */
    fun recallPlayerPokemon(active: ActiveBossBattle) {
        active.battle.actors.filterIsInstance<PlayerBattleActor>().flatMap { it.pokemonList }.forEach { it.effectedPokemon.recall() }
    }

    internal fun maintainElderGuardianPlayerProtection(player: ServerPlayer) {
        if (player.airSupply < player.maxAirSupply) {
            player.airSupply = player.maxAirSupply
        }
        if (player.hasEffect(MobEffects.DIG_SLOWDOWN)) {
            player.removeEffect(MobEffects.DIG_SLOWDOWN)
        }
    }

    /**
     * Визер атакует с высоты или издалека, а Варден вплотную, и там же они застыли бы на весь бой: Визера не видно,
     * Варден закрывает весь экран. Поэтому Визер опускается на землю перед игроком, а Варден отходит назад.
     * Из-за листвы, балок и столбов босс тоже переступает туда, где его видно лучше всего.
     * Если свободного места рядом нет, босс остаётся где был.
     */
    private fun standInFrontOf(player: ServerPlayer, boss: LivingEntity) {
        val offset = boss.position().subtract(player.position())
        val away = offset.horizontalDistance()
        val high = offset.y > 3.0
        val overhead = high && away < 6.0
        val level = player.serverLevel()
        // Стоит удобно: уходить есть смысл, только если его что-то закрывает
        var best = if (!high && away in 4.0..12.0) shown(player, boss, boss.boundingBox) else 0
        if (best == SPOTS) return

        val yaw = if (overhead || away < 0.5) player.yRot
            else Math.toDegrees(Math.atan2(-offset.x, offset.z)).toFloat()
        var place: Vec3? = null
        var facing = 0f
        for (turn in intArrayOf(0, 30, -30, 60, -60, 90, -90, 135, -135, 180)) {
            val forward = Vec3.directionFromRotation(0f, yaw + turn)
            for (distance in 7 downTo 5) {
                val spot = player.position().add(forward.scale(distance.toDouble()))
                for (dy in 2 downTo -3) {
                    val y = player.blockY + dy
                    val ground = BlockPos.containing(spot.x, y - 1.0, spot.z)
                    if (!level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP)) continue
                    val box = boss.type.dimensions.makeBoundingBox(spot.x, y.toDouble(), spot.z)
                    if (!level.noCollision(boss, box) || level.containsAnyLiquid(box)) continue
                    val seen = shown(player, boss, box)
                    if (seen <= best) continue
                    best = seen
                    place = Vec3(spot.x, y.toDouble(), spot.z)
                    facing = yaw + turn + 180f
                }
            }
            if (best == SPOTS) break
        }
        val spot = place ?: return
        boss.moveTo(spot.x, spot.y, spot.z, facing, 0f)
        boss.yBodyRot = boss.yRot
        boss.yHeadRot = boss.yRot
    }

    private const val SPOTS = 7

    /** Сколько точек босса из [SPOTS] видит игрок: середина, голова, плечи, бока у ног и воздух над головой. 0 — не видно середины. */
    private fun shown(player: ServerPlayer, boss: LivingEntity, box: AABB): Int {
        val eye = player.eyePosition
        val way = box.center.subtract(eye).multiply(1.0, 0.0, 1.0).normalize()
        val side = Vec3(way.z, 0.0, -way.x).scale(box.xsize * 0.6 + 0.2)
        val middle = box.center
        val top = Vec3(middle.x, box.maxY - 0.2, middle.z)
        val low = Vec3(middle.x, box.minY + 0.7, middle.z)
        fun seen(at: Vec3) = boss.level().clip(
            ClipContext(eye, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)
        ).type == HitResult.Type.MISS
        if (!seen(middle)) return 0
        return 1 + listOf(top, top.add(side), top.subtract(side), low.add(side), low.subtract(side), top.add(0.0, 1.2, 0.0)).count(::seen)
    }

    private fun freeze(boss: LivingEntity) {
        val mob = boss as? Mob ?: return
        // Дракон без ИИ застывает и на клиенте; в сцене он остаётся живым, а ИИ останавливает EnderDragonMixin
        if (DragonScene.controls(boss)) return
        mob.isNoAi = true
        Platform.get().setFrozenMarker(mob, true)
    }

    private fun unfreeze(boss: LivingEntity) {
        BossAttacks.stopRoar(boss)
        if (boss is Mob && Platform.get().hasFrozenMarker(boss)) {
            boss.isNoAi = false
            Platform.get().setFrozenMarker(boss, false)
        }
        boss.isInvulnerable = false
        boss.invulnerableTime = 0
    }

    /**
     * Снимает заморозку, «застрявшую» в NBT после краша сервера или выгрузки чанка посреди боя.
     * Вызывается при входе сущности в мир. Возвращает true, если заморозка была снята.
     */
    fun releaseStaleFreeze(mob: Mob): Boolean {
        if (!Platform.get().hasFrozenMarker(mob)) return false
        if (activeBattlesByBoss.containsKey(mob.uuid)) return false
        mob.isNoAi = false
        Platform.get().setFrozenMarker(mob, false)
        return true
    }

    private fun cleanupSideEffects(active: ActiveBossBattle) {
        val boss = active.boss
        val player = active.player

        if (boss is Warden) {
            if (player.hasEffect(MobEffects.DARKNESS)) {
                player.removeEffect(MobEffects.DARKNESS)
            }
            if (boss.isAlive) {
                // Обновляем DIG_COOLDOWN в brain, чтобы Варден не закопался сразу после разморозки
                WardenAi.setDigCooldown(boss)
                CobblemonVanillaBosses.LOGGER.info("[BossBattle] Refreshed Warden DIG_COOLDOWN after battle")
            }
        }

        if (boss is EnderDragon) {
            boss.nearestCrystal = null
        }

        if (boss is ElderGuardian) {
            (boss as? Mob)?.target = null
            maintainElderGuardianPlayerProtection(player)
        }
    }

    private fun executeLethalStrike(player: ServerPlayer, boss: LivingEntity) {
        if (!boss.isAlive) {
            CobblemonVanillaBosses.LOGGER.info("[BossBattle] Boss already dead before lethal strike")
            return
        }

        isExecutingLethalStrike = true
        try {
            boss.isInvulnerable = false
            boss.invulnerableTime = 0

            val source = boss.damageSources().playerAttack(player)
            val hurtResult = if (boss is EnderDragon) {
                CobblemonVanillaBosses.LOGGER.info("[BossBattle] Lethal strike branch: EnderDragon head.hurt")
                boss.hurt(boss.head, source, Float.MAX_VALUE)
            } else {
                CobblemonVanillaBosses.LOGGER.info("[BossBattle] Lethal strike branch: standard boss.hurt")
                boss.hurt(source, Float.MAX_VALUE)
            }

            CobblemonVanillaBosses.LOGGER.info(
                "[BossBattle] After hurt(): result={}, isAlive={}, health={}",
                hurtResult,
                boss.isAlive,
                boss.health
            )

            if (boss.isAlive) {
                CobblemonVanillaBosses.LOGGER.warn(
                    "[BossBattle] Boss {} survived hurt(MAX_VALUE) — executing die() fallback",
                    boss.type.description.string
                )
                boss.setLastHurtByPlayer(player)
                boss.health = 0.0f
                boss.die(source)
                if (boss.isAlive) {
                    CobblemonVanillaBosses.LOGGER.warn(
                        "[BossBattle] Boss {} still alive after die() — calling kill()",
                        boss.type.description.string
                    )
                    boss.kill()
                }
            }
        } catch (t: Throwable) {
            CobblemonVanillaBosses.LOGGER.error("[BossBattle] Error executing lethal strike on boss", t)
        } finally {
            isExecutingLethalStrike = false
        }
    }

    private fun cleanup(active: ActiveBossBattle) {
        activeBattlesByBoss.remove(active.boss.uuid)
        activeBattlesByBattleId.remove(active.battle.battleId)
        pendingVictories.remove(active.battle.battleId)
    }
}
