package com.zomotsu.bossesmod.event

import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity
import com.cobblemon.mod.common.util.party
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.battle.BossBattleManager
import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.battle.BossAttacks
import com.zomotsu.bossesmod.battle.DragonScene
import com.zomotsu.bossesmod.Platform
import com.zomotsu.bossesmod.battle.GroundScene
import com.zomotsu.bossesmod.battle.RaidFinale
import com.zomotsu.bossesmod.compat.raiddens.HardRaids
import com.zomotsu.bossesmod.battle.SceneParts
import com.zomotsu.bossesmod.config.BossesConfig
import com.zomotsu.bossesmod.network.BossNetwork
import com.zomotsu.bossesmod.util.BossUtils
import net.minecraft.core.Holder
import net.minecraft.network.chat.Component
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.effect.MobEffect
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.monster.ElderGuardian
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.projectile.Projectile
import net.minecraft.world.level.Level
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.HitResult

/**
 * Реакции мода на игровые события, без API загрузчика. NeoForge (NeoForgeBossEvents) и Fabric (BossesFabric и
 * миксины в fabric/) вызывают эти функции из своих событий; возвращаемое значение говорит, отменить ли событие.
 */
object BossEventListener {

    private var aggroTickCounter = 0

    /** Классы Raid Dens можно трогать, только когда он установлен. */
    private val hardRaids by lazy { Platform.get().isModLoaded("cobblemonraiddens") }

    /** Кого какой босс ударил за этот тик. Бой начинается в конце тика, а не посреди атаки босса. */
    private val hitPlayers = LinkedHashMap<ServerPlayer, LivingEntity>()

    /** В конце каждого серверного тика. */
    fun onServerTick(server: MinecraftServer) {
        BossBattleManager.tick()
        DragonScene.tick(server)
        BossFinale.tick()
        RaidFinale.tick()
        if (hardRaids) HardRaids.tick(server)
        GroundScene.tick()
        BossAttacks.tick()
        SceneParts.tick()

        if (hitPlayers.isNotEmpty()) {
            val hits = hitPlayers.toMap()
            hitPlayers.clear()
            for ((player, boss) in hits) {
                if (player.isAlive && !player.hasDisconnected()) BossBattleManager.startBattle(player, boss, silent = true)
            }
        }

        if (BossesConfig.AUTO_START_ON_AGGRO.get()) {
            aggroTickCounter++
            if (aggroTickCounter >= 20) {
                aggroTickCounter = 0
                checkAutoAggro(server)
            }
        }
    }

    private fun checkAutoAggro(server: MinecraftServer) {
        val radius = BossesConfig.AGGRO_RADIUS.get()

        for (player in server.playerList.players) {
            if (!player.isAlive || player.isSpectator) continue
            val party = player.party()
            if (party.none { it.currentHealth > 0 }) continue

            val box = AABB.ofSize(player.position(), radius * 2, radius * 2, radius * 2)
            val nearbyLiving = player.level().getEntitiesOfClass(LivingEntity::class.java, box)

            for (living in nearbyLiving) {
                val boss = BossUtils.resolveBossEntity(living) ?: continue
                if (BossBattleManager.canStartBattle(player, boss, silent = true)) {
                    BossBattleManager.startBattle(player, boss, silent = true)
                    break
                }
            }
        }
    }

    /** Сущность получает урон. true — отменить урон: босс в пошаговом бою получает урон только от самого боя. */
    fun shouldCancelDamage(entity: LivingEntity): Boolean {
        if (DragonScene.isMoving(entity)) return true
        val boss = BossUtils.resolveBossEntity(entity) ?: return false
        return BossBattleManager.isBattleActive(boss) && !BossBattleManager.isExecutingLethalStrike
    }

    /** Моб ранит игрока, пока тот сражается с боссом. true — отменить урон: игрок занят боем и ответить не может. */
    fun shouldMobLeavePlayerAlone(entity: LivingEntity, source: DamageSource): Boolean {
        val player = entity as? ServerPlayer ?: return false
        if (source.entity !is Mob && source.directEntity !is Mob) return false
        return BossBattleManager.getActiveBattleByPlayer(player) != null || BossFinale.isWatching(player)
    }

    /**
     * Босс ранит игрока. true — отменить урон: вместо него босс вызывает игрока на бой покемонами.
     *
     * Если бой сейчас невозможен (пауза после побега, команда без сил, босс уже сражается), урона тоже нет.
     * Обычная драка остаётся, если покемонов у игрока нет совсем или если он сам бьёт босса, пока бой невозможен:
     * иначе босса можно было бы убить мечом без риска.
     */
    fun shouldBossHitBecomeBattle(entity: LivingEntity, source: DamageSource): Boolean {
        val player = entity as? ServerPlayer ?: return false
        val boss = BossUtils.resolveBossEntity(source.entity ?: source.directEntity) ?: return false
        if (!BossesConfig.BOSS_ATTACK_STARTS_BATTLE.get() || !BossUtils.isBossWorldBattleEnabled(boss)) return false
        if (player.party().none()) return false

        if (BossBattleManager.canStartBattle(player, boss, silent = true)) {
            hitPlayers[player] = boss
            return true
        }
        return BossBattleManager.getActiveBattleByPlayer(player) != null || boss.lastHurtByMob != player
    }

    /** Сущность лечится. true — отменить лечение: босс в бою не восстанавливает HP. */
    fun shouldCancelHeal(entity: LivingEntity): Boolean {
        val boss = BossUtils.resolveBossEntity(entity) ?: return false
        return BossBattleManager.isBattleActive(boss)
    }

    /** Эффект накладывается на сущность. true — не накладывать: усталость Древнего стража во время боя с ним. */
    fun shouldBlockEffect(entity: LivingEntity, effect: Holder<MobEffect>?): Boolean {
        val player = entity as? ServerPlayer ?: return false
        if (effect != MobEffects.DIG_SLOWDOWN) return false
        val active = BossBattleManager.getActiveBattleByPlayer(player) ?: return false
        return active.boss is ElderGuardian
    }

    /** Снаряд во что-то попал. true — отменить попадание: покебол в босса возвращается игроку. */
    fun onProjectileImpact(projectile: Projectile, hitResult: HitResult): Boolean {
        if (projectile !is EmptyPokeBallEntity) return false
        if (hitResult !is EntityHitResult) return false

        BossUtils.resolveBossEntity(hitResult.entity) ?: return false

        projectile.discard()

        val owner = projectile.owner
        if (owner is ServerPlayer) {
            owner.sendSystemMessage(
                Component.translatable("cobblemon_vanilla_bosses.battle.cannot_catch")
            )
            if (!owner.isCreative) {
                val itemStack = projectile.item
                val itemEntity = ItemEntity(owner.level(), owner.x, owner.y, owner.z, itemStack)
                owner.level().addFreshEntity(itemEntity)
            }
        }
        return true
    }

    /** Игрок взаимодействует с сущностью (не с точкой на ней). true — взаимодействие поглощено: начался бой. */
    fun onPlayerInteractEntity(player: Player, hand: InteractionHand, target: Entity): Boolean {
        // Событие приходит отдельно для каждой руки — обрабатываем только главную, чтобы не дублировать сообщения
        if (hand != InteractionHand.MAIN_HAND) return false
        val serverPlayer = player as? ServerPlayer ?: return false
        val boss = BossUtils.resolveBossEntity(target) ?: return false

        return BossBattleManager.canStartBattle(serverPlayer, boss) && BossBattleManager.startBattle(serverPlayer, boss)
    }

    fun onPlayerLoggedOut(player: ServerPlayer) {
        BossFinale.onPlayerLeft(player)
        DragonScene.onPlayerLoggedOut(player)
        GroundScene.onPlayerLoggedOut(player)
        BossAttacks.onPlayerLoggedOut(player)
        val active = BossBattleManager.getActiveBattleByPlayer(player) ?: return
        BossBattleManager.forceEndBattleOnDisconnectOrUnload(active, healBoss = true, reason = "player_logout")
        BossBattleManager.recallPlayerPokemon(active)
    }

    /** Умерла сущность; важна только смерть игрока посреди боя. */
    fun onLivingDeath(entity: LivingEntity) {
        val player = entity as? ServerPlayer ?: return
        BossFinale.onPlayerLeft(player)
        val active = BossBattleManager.getActiveBattleByPlayer(player) ?: return
        BossBattleManager.forceEndBattleOnDisconnectOrUnload(active, healBoss = true, reason = "player_death")
    }

    fun onPlayerLoggedIn(player: ServerPlayer) {
        BossNetwork.syncWorldBattleFlags(player)
        DragonScene.onPlayerLoggedIn(player)
    }

    /**
     * Босс, сохранённый посреди боя (автосейв + краш, выгрузка чанка), загружается с NoAI и нашим маркером.
     * Активного боя с ним уже нет — снимаем заморозку, иначе он навсегда остался бы неподвижным
     * (а Эндер Дракон без ИИ застревает в фазе DYING и становится неубиваемым).
     */
    fun onEntityJoinLevel(entity: Entity, level: Level) {
        if (level.isClientSide) return
        SceneParts.onEntityJoinLevel(entity)
        RaidFinale.onEntityJoinLevel(entity)
        val mob = entity as? Mob ?: return
        if (BossBattleManager.releaseStaleFreeze(mob)) {
            CobblemonVanillaBosses.LOGGER.info(
                "[BossBattle] Released stale battle freeze on {} ({})",
                mob.type.description.string,
                mob.uuid
            )
        }
    }

    fun onEntityLeaveLevel(entity: Entity, level: Level) {
        if (level.isClientSide) return
        val boss = BossUtils.resolveBossEntity(entity) ?: return
        BossFinale.onBossLeft(boss)
        val active = BossBattleManager.getActiveBattle(boss) ?: return
        BossBattleManager.forceEndBattleOnDisconnectOrUnload(active, healBoss = false, reason = "boss_leave_level")
    }
}
