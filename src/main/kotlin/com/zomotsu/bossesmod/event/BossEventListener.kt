package com.zomotsu.bossesmod.event

import com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity
import com.cobblemon.mod.common.util.party
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.battle.BossBattleManager
import com.zomotsu.bossesmod.config.BossesConfig
import com.zomotsu.bossesmod.network.BossNetwork
import com.zomotsu.bossesmod.util.BossUtils
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.monster.ElderGuardian
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.EntityHitResult
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent
import net.neoforged.neoforge.event.entity.living.LivingHealEvent
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent
import net.neoforged.neoforge.event.entity.living.MobEffectEvent
import net.neoforged.neoforge.event.entity.player.PlayerEvent
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent
import net.neoforged.neoforge.event.tick.ServerTickEvent

object BossEventListener {

    private var aggroTickCounter = 0

    @SubscribeEvent
    fun onServerTick(event: ServerTickEvent.Post) {
        BossBattleManager.tick()

        if (BossesConfig.AUTO_START_ON_AGGRO.get()) {
            aggroTickCounter++
            if (aggroTickCounter >= 20) {
                aggroTickCounter = 0
                checkAutoAggro(event)
            }
        }
    }

    private fun checkAutoAggro(event: ServerTickEvent.Post) {
        val server = event.server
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

    @SubscribeEvent
    fun onLivingIncomingDamage(event: LivingIncomingDamageEvent) {
        val boss = BossUtils.resolveBossEntity(event.entity) ?: return

        if (BossBattleManager.isBattleActive(boss)) {
            if (!BossBattleManager.isExecutingLethalStrike) {
                event.isCanceled = true
            }
        }
    }

    @SubscribeEvent
    fun onLivingHeal(event: LivingHealEvent) {
        val boss = BossUtils.resolveBossEntity(event.entity) ?: return
        if (BossBattleManager.isBattleActive(boss)) {
            event.isCanceled = true
        }
    }

    @SubscribeEvent
    fun onMobEffectApplicable(event: MobEffectEvent.Applicable) {
        val player = event.entity as? ServerPlayer ?: return
        if (event.effectInstance?.effect != MobEffects.DIG_SLOWDOWN) return
        val active = BossBattleManager.getActiveBattleByPlayer(player) ?: return
        if (active.boss is ElderGuardian) {
            event.result = MobEffectEvent.Applicable.Result.DO_NOT_APPLY
        }
    }

    @SubscribeEvent
    fun onProjectileImpact(event: ProjectileImpactEvent) {
        val projectile = event.projectile
        if (projectile !is EmptyPokeBallEntity) return

        val hitResult = event.rayTraceResult
        if (hitResult !is EntityHitResult) return

        val boss = BossUtils.resolveBossEntity(hitResult.entity) ?: return

        event.isCanceled = true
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
    }

    @SubscribeEvent
    fun onPlayerInteractEntity(event: PlayerInteractEvent.EntityInteract) {
        // Событие приходит отдельно для каждой руки — обрабатываем только главную, чтобы не дублировать сообщения
        if (event.hand != InteractionHand.MAIN_HAND) return
        val player = event.entity as? ServerPlayer ?: return
        val target = BossUtils.resolveBossEntity(event.target) ?: return

        if (BossBattleManager.canStartBattle(player, target)) {
            val started = BossBattleManager.startBattle(player, target)
            if (started) {
                event.isCanceled = true
            }
        }
    }

    @SubscribeEvent
    fun onPlayerLoggedOut(event: PlayerEvent.PlayerLoggedOutEvent) {
        val player = event.entity as? ServerPlayer ?: return
        val active = BossBattleManager.getActiveBattleByPlayer(player) ?: return
        BossBattleManager.forceEndBattleOnDisconnectOrUnload(active, healBoss = true, reason = "player_logout")
    }

    @SubscribeEvent
    fun onLivingDeath(event: LivingDeathEvent) {
        val player = event.entity as? ServerPlayer ?: return
        val active = BossBattleManager.getActiveBattleByPlayer(player) ?: return
        BossBattleManager.forceEndBattleOnDisconnectOrUnload(active, healBoss = true, reason = "player_death")
    }

    @SubscribeEvent
    fun onPlayerLoggedIn(event: PlayerEvent.PlayerLoggedInEvent) {
        val player = event.entity as? ServerPlayer ?: return
        BossNetwork.syncWorldBattleFlags(player)
    }

    /**
     * Босс, сохранённый посреди боя (автосейв + краш, выгрузка чанка), загружается с NoAI и нашим маркером.
     * Активного боя с ним уже нет — снимаем заморозку, иначе он навсегда остался бы неподвижным
     * (а Эндер Дракон без ИИ застревает в фазе DYING и становится неубиваемым).
     */
    @SubscribeEvent
    fun onEntityJoinLevel(event: EntityJoinLevelEvent) {
        if (event.level.isClientSide) return
        val mob = event.entity as? Mob ?: return
        if (BossBattleManager.releaseStaleFreeze(mob)) {
            CobblemonVanillaBosses.LOGGER.info(
                "[BossBattle] Released stale battle freeze on {} ({})",
                mob.type.description.string,
                mob.uuid
            )
        }
    }

    @SubscribeEvent
    fun onEntityLeaveLevel(event: EntityLeaveLevelEvent) {
        if (event.level.isClientSide) return
        val boss = BossUtils.resolveBossEntity(event.entity) ?: return
        val active = BossBattleManager.getActiveBattle(boss) ?: return
        BossBattleManager.forceEndBattleOnDisconnectOrUnload(active, healBoss = false, reason = "boss_leave_level")
    }
}
