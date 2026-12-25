package com.zomotsu.bossesmod.event

import net.minecraft.server.level.ServerPlayer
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

/** NeoForge events, passed on to the shared [BossEventListener]. */
object NeoForgeBossEvents {

    @SubscribeEvent
    fun onServerTick(event: ServerTickEvent.Post) {
        BossEventListener.onServerTick(event.server)
    }

    @SubscribeEvent
    fun onLivingIncomingDamage(event: LivingIncomingDamageEvent) {
        if (BossEventListener.shouldCancelDamage(event.entity) ||
            BossEventListener.shouldMobLeavePlayerAlone(event.entity, event.source) ||
            BossEventListener.shouldBossHitBecomeBattle(event.entity, event.source)
        ) event.isCanceled = true
    }

    @SubscribeEvent
    fun onLivingHeal(event: LivingHealEvent) {
        if (BossEventListener.shouldCancelHeal(event.entity)) event.isCanceled = true
    }

    @SubscribeEvent
    fun onMobEffectApplicable(event: MobEffectEvent.Applicable) {
        if (BossEventListener.shouldBlockEffect(event.entity, event.effectInstance?.effect)) {
            event.result = MobEffectEvent.Applicable.Result.DO_NOT_APPLY
        }
    }

    @SubscribeEvent
    fun onProjectileImpact(event: ProjectileImpactEvent) {
        if (BossEventListener.onProjectileImpact(event.projectile, event.rayTraceResult)) event.isCanceled = true
    }

    @SubscribeEvent
    fun onPlayerInteractEntity(event: PlayerInteractEvent.EntityInteract) {
        if (BossEventListener.onPlayerInteractEntity(event.entity, event.hand, event.target)) event.isCanceled = true
    }

    @SubscribeEvent
    fun onPlayerLoggedOut(event: PlayerEvent.PlayerLoggedOutEvent) {
        val player = event.entity as? ServerPlayer ?: return
        BossEventListener.onPlayerLoggedOut(player)
    }

    @SubscribeEvent
    fun onLivingDeath(event: LivingDeathEvent) {
        BossEventListener.onLivingDeath(event.entity)
    }

    @SubscribeEvent
    fun onPlayerLoggedIn(event: PlayerEvent.PlayerLoggedInEvent) {
        val player = event.entity as? ServerPlayer ?: return
        BossEventListener.onPlayerLoggedIn(player)
    }

    @SubscribeEvent
    fun onEntityJoinLevel(event: EntityJoinLevelEvent) {
        BossEventListener.onEntityJoinLevel(event.entity, event.level)
    }

    @SubscribeEvent
    fun onEntityLeaveLevel(event: EntityLeaveLevelEvent) {
        BossEventListener.onEntityLeaveLevel(event.entity, event.level)
    }
}
