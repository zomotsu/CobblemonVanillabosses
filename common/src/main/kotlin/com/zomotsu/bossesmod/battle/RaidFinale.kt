package com.zomotsu.bossesmod.battle

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity
import com.zomotsu.bossesmod.config.BossesConfig
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.ai.attributes.Attributes

/**
 * Гибель босса рейда. Raid Dens убирает своего босса через три секунды, раньше конца сцены, поэтому её играет двойник:
 * настоящий моб без разума, неуязвимый и немой. Боя с ним начать нельзя, добычи с него нет.
 */
object RaidFinale {

    private const val TAG = "cobblemon_vanilla_bosses_double"

    /** Клиент должен узнать о двойнике раньше, чем тот начнёт умирать. */
    private const val READY = 3

    private class Scene(val double: Mob, val boss: PokemonEntity, val player: ServerPlayer) {
        var ticks = 0
    }

    private val scenes = ArrayList<Scene>()
    private val stale = ArrayList<Entity>()

    @JvmStatic
    fun isDouble(entity: Entity): Boolean = !entity.level().isClientSide && TAG in entity.tags

    fun isRunning(): Boolean = scenes.isNotEmpty()

    fun begin(level: ServerLevel, boss: PokemonEntity, players: List<ServerPlayer>) {
        if (!BossesConfig.BATTLE_ANIMATIONS.get()) return
        val player = players.firstOrNull() ?: return
        val kind = BossKind.of(boss) ?: return
        val type: EntityType<out Mob> = when (kind) {
            BossKind.WITHER -> EntityType.WITHER
            BossKind.WARDEN -> EntityType.WARDEN
            BossKind.DRAGON -> EntityType.ENDER_DRAGON
            BossKind.GUARDIAN -> EntityType.ELDER_GUARDIAN
        }
        val double = type.create(level) ?: return
        double.addTag(TAG)
        double.isNoAi = true
        double.isInvulnerable = true
        double.isSilent = true
        double.getAttribute(Attributes.SCALE)?.baseValue = kind.scale
        // Дракон летит в сторону, обратную своему углу
        val yaw = if (kind == BossKind.DRAGON) boss.yBodyRot + 180 else boss.yBodyRot
        double.moveTo(boss.x, boss.y, boss.z, yaw, 0f)
        double.yBodyRot = yaw
        double.yHeadRot = yaw
        scenes.add(Scene(double, boss, player))
        level.addFreshEntity(double)
    }

    fun tick() {
        if (stale.isNotEmpty()) {
            stale.forEach(Entity::discard)
            stale.clear()
        }
        scenes.removeIf { scene ->
            val double = scene.double
            val end = BossFinale.end(double)
            scene.ticks++
            if (double.isRemoved) return@removeIf true
            if (scene.ticks == READY) {
                scene.boss.isInvisible = true
                BossAttacks.perish(scene.player, double)
            }
            val t = scene.ticks - READY
            if (t in 1 until end) BossFinale.play(scene.player, double, t)
            if (t < end) return@removeIf false
            for ((sound, pitch) in ending(double)) {
                double.level().playSound(null, double.blockPosition(), sound, SoundSource.HOSTILE, 3f, pitch)
            }
            double.discard()
            true
        }
    }

    private fun ending(double: Mob): List<Pair<SoundEvent, Float>> = when (BossKind.of(double)) {
        BossKind.WITHER -> listOf(SoundEvents.BEACON_DEACTIVATE to 0.6f, SoundEvents.GENERIC_EXPLODE.value() to 0.7f, SoundEvents.SOUL_ESCAPE.value() to 0.7f)
        BossKind.DRAGON -> listOf(SoundEvents.GENERIC_EXPLODE.value() to 0.6f, SoundEvents.AMETHYST_CLUSTER_BREAK to 0.5f, SoundEvents.TRIDENT_THUNDER.value() to 1.3f)
        BossKind.GUARDIAN -> listOf(SoundEvents.BEACON_DEACTIVATE to 0.6f, SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE to 0.7f, SoundEvents.PLAYER_SPLASH_HIGH_SPEED to 0.6f)
        else -> listOf(SoundEvents.BEACON_DEACTIVATE to 0.6f, SoundEvents.AMETHYST_BLOCK_BREAK to 0.6f, SoundEvents.SOUL_ESCAPE.value() to 0.7f)
    }

    /** Двойник, сохранённый миром посреди сцены, после загрузки не нужен. */
    fun onEntityJoinLevel(entity: Entity) {
        if (isDouble(entity) && scenes.none { it.double === entity }) stale.add(entity)
    }
}
