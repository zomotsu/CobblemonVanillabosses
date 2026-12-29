package com.zomotsu.bossesmod.battle

import com.cobblemon.mod.common.util.party
import com.zomotsu.bossesmod.config.BossesConfig
import com.zomotsu.bossesmod.mixin.EnderDragonInvoker
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.monster.ElderGuardian
import net.minecraft.world.entity.monster.warden.Warden
import net.minecraft.world.phys.Vec3
import java.util.UUID

/**
 * Последние секунды побеждённого босса. Бой уже выигран, но смертельный удар ждёт конца сцены: до него босс застыл и
 * неуязвим. Если игрок вышел, погиб или ушёл далеко, удар наносится сразу, поэтому победа и добыча не пропадают.
 */
object BossFinale {

    /** Последние удары сердца Вардена, всё чаще. На [BossPose.PERISH].hitTick оно вырывается из груди и бьётся уже там. */
    val BEATS = intArrayOf(26, 38, 48, 56, 62, 67)
    val LOOSE_BEATS = intArrayOf(77, 81, 85, 88, 90)
    /** Падает на колени. */
    const val KNEEL = 20
    /** Сердце лопается, босс рассыпается и умирает по-настоящему. */
    const val END = 92

    /** Когда гаснут головы Иссушителя: правая, левая, средняя. */
    val HEADS = intArrayOf(16, 31, 48)
    const val WITHER_END = 94

    /** Страж моргает всё тяжелее, на последнем глаз гаснет. С [SPIKES] отваливаются шипы, к [REST] он ложится на дно. */
    val BLINKS = intArrayOf(9, 19, 28, 37)
    const val SPIKES = 42
    const val REST = 73
    const val GUARDIAN_END = 98

    /** Дракон рассыпается на звёзды. */
    const val DRAGON_END = 94
    /** Ванильная гибель Дракона длится 200 тиков, но опыт сыплется и портал открывается только в последние пятьдесят. */
    private const val VANILLA_REST = 50

    private const val FAR = 48.0

    /** Последнее движение этого босса; null — он умирает сразу. */
    fun pose(boss: Entity): BossPose? = when (boss) {
        is Warden -> BossPose.PERISH
        is WitherBoss -> BossPose.EXTINGUISH
        is EnderDragon -> BossPose.SHATTER
        is ElderGuardian -> BossPose.SINK
        else -> null
    }

    /** На каком тике финала босс умирает. */
    fun end(boss: Entity): Int = when (boss) {
        is WitherBoss -> WITHER_END
        is EnderDragon -> DRAGON_END
        is ElderGuardian -> GUARDIAN_END
        else -> END
    }

    private class Finale(val player: ServerPlayer, val boss: LivingEntity) {
        var ticks = 0
    }

    private val finales = LinkedHashMap<UUID, Finale>()

    fun isRunning(boss: UUID): Boolean = finales.containsKey(boss)

    fun isWatching(player: ServerPlayer): Boolean = finales.values.any { it.player === player }

    /** false — у этого босса финала нет, он умирает сразу. */
    fun begin(player: ServerPlayer, boss: LivingEntity): Boolean {
        if (pose(boss) == null || !BossesConfig.BATTLE_ANIMATIONS.get() || !boss.isAlive || lost(player, boss)) return false
        finales[boss.uuid] = Finale(player, boss)
        BossAttacks.perish(player, boss)
        GroundScene.hush(boss)
        return true
    }

    /** Игрок не увидит конца. */
    private fun lost(player: ServerPlayer, boss: LivingEntity) =
        !player.isAlive || player.hasDisconnected() || player.level() !== boss.level() || player.distanceToSqr(boss) > FAR * FAR

    /** Пока оседает пыль, покемон тоже не заслоняет место гибели. */
    private class Farewell(val player: ServerPlayer, val stage: Vec3) {
        var ticks = 0
    }

    private val farewells = ArrayList<Farewell>()

    fun tick() {
        farewells.removeIf {
            if (it.player.isAlive && !it.player.hasDisconnected() && ++it.ticks % 10 == 1 && it.player.position().distanceTo(it.stage) < FAR) clearStage(it.player, it.stage)
            it.ticks == 0 || it.ticks >= 60 || it.player.hasDisconnected() || !it.player.isAlive
        }
        if (finales.isEmpty()) return
        for (finale in finales.values.toList()) {
            val boss = finale.boss
            if (boss.isRemoved || !boss.isAlive) {
                finales.remove(boss.uuid)
                continue
            }
            finale.ticks++
            if (finale.ticks >= end(boss) || lost(finale.player, boss)) finish(finale) else play(finale.player, boss, finale.ticks)
        }
    }

    private fun finish(finale: Finale) {
        finales.remove(finale.boss.uuid) ?: return
        farewells.add(Farewell(finale.player, finale.boss.position()))
        GroundScene.collapse(finale.boss)
        if (finale.boss is EnderDragon) return finishDragon(finale.player, finale.boss)
        sound(finale.boss, SoundEvents.BEACON_DEACTIVATE, 2f, 0.6f)
        if (finale.boss is ElderGuardian) {
            sound(finale.boss, SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 3f, 0.7f)
            sound(finale.boss, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 3f, 0.8f)
            sound(finale.boss, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 2f, 0.6f)
        }
        if (finale.boss is WitherBoss) sound(finale.boss, SoundEvents.GENERIC_EXPLODE.value(), 3f, 0.7f)
        else sound(finale.boss, SoundEvents.AMETHYST_BLOCK_BREAK, 2f, 0.6f)
        sound(finale.boss, SoundEvents.SOUL_ESCAPE.value(), 3f, 0.7f)
        BossBattleManager.finishVictory(finale.player, finale.boss)
        // Тело уже рассыпалось: ванильное падение набок и белый дым не нужны, добыча и опыт к этому мигу выпали
        if (finale.boss.isDeadOrDying) finale.boss.remove(Entity.RemovalReason.KILLED)
    }

    /**
     * Дракон уже рассыпался на звёзды, поэтому остаток его ванильной гибели проходит сразу: тот же опыт, портал и яйцо.
     * Опыт ждёт игрока там, куда его опустит островок.
     */
    private fun finishDragon(player: ServerPlayer, dragon: EnderDragon) {
        sound(dragon, SoundEvents.GENERIC_EXPLODE.value(), 5f, 0.6f)
        sound(dragon, SoundEvents.AMETHYST_CLUSTER_BREAK, 5f, 0.5f)
        sound(dragon, SoundEvents.TRIDENT_THUNDER.value(), 3f, 1.3f)
        DragonScene.shatter(dragon)
        val ground = DragonScene.ground(player) ?: player.position()
        BossBattleManager.finishVictory(player, dragon)
        if (dragon.phaseManager.currentPhase.phase !== EnderDragonPhase.DYING && !dragon.isDeadOrDying) return
        dragon.health = 0f
        dragon.dragonDeathTime = maxOf(dragon.dragonDeathTime, 200 - VANILLA_REST)
        repeat(VANILLA_REST) {
            if (dragon.isRemoved) return
            dragon.setPos(ground.x, ground.y + 1, ground.z)
            (dragon as EnderDragonInvoker).`bossesmod$tickDeath`()
        }
    }

    /** Покемон после боя бродит где хочет и заслонил бы босса: он возвращается к игроку, сбоку от него. */
    private fun clearStage(player: ServerPlayer, stage: Vec3) {
        val way = stage.subtract(player.position()).multiply(1.0, 0.0, 1.0)
        if (way.length() < 0.5) return
        val side = way.normalize().let { Vec3(it.z, 0.0, -it.x) }
        for (pokemon in player.party().mapNotNull { it.entity }) {
            val hand = if (pokemon.position().subtract(player.position()).dot(side) < 0) -1.0 else 1.0
            val spot = player.position().add(side.scale(hand * (2.0 + pokemon.bbWidth))).add(way.normalize().scale(0.8))
            if (pokemon.position().distanceTo(spot) > 1.5) pokemon.navigation.moveTo(spot.x, spot.y, spot.z, 1.3)
        }
    }

    /** Тик [t] последней сцены. */
    internal fun play(player: ServerPlayer, boss: LivingEntity, t: Int) {
        if (t % 10 == 1) clearStage(player, boss.position())
        if (boss is WitherBoss) return extinguish(boss, t)
        if (boss is EnderDragon) return shatter(boss, t)
        if (boss is ElderGuardian) return sink(player, boss, t)
        val at = boss.position()
        when (t) {
            1 -> sound(boss, SoundEvents.WARDEN_HURT, 2f, 0.6f)
            KNEEL -> {
                sound(boss, SoundEvents.WARDEN_ATTACK_IMPACT, 2f, 0.6f)
                GroundScene.strike(boss, at, false)
            }
            32, 44, 53, 60, 65 -> sound(boss, SoundEvents.DEEPSLATE_BREAK, 1.6f, 0.5f + t * 0.006f)
            58 -> sound(boss, SoundEvents.WARDEN_SONIC_CHARGE, 1.5f, 0.8f)
            BossPose.PERISH.hitTick -> {
                sound(boss, SoundEvents.WARDEN_SONIC_BOOM, 1.6f, 0.7f)
                GroundScene.strike(boss, at, true)
            }
        }
        if (t in BEATS || t in LOOSE_BEATS) {
            sound(boss, SoundEvents.WARDEN_HEARTBEAT, 2f, 0.8f + t * 0.005f)
            GroundScene.flinch(boss)
        }
    }

    /** Вместе с каждой головой гаснет треть огней арены. */
    private fun extinguish(boss: WitherBoss, t: Int) {
        if (t == 1) sound(boss, SoundEvents.WITHER_HURT, 2f, 0.6f)
        val head = HEADS.indexOf(t)
        if (head >= 0) {
            sound(boss, SoundEvents.WITHER_HURT, 1.6f, 0.75f - head * 0.12f)
            sound(boss, SoundEvents.FIRE_EXTINGUISH, 1.6f, 0.6f)
            sound(boss, SoundEvents.SOUL_ESCAPE.value(), 3f, 0.8f)
            GroundScene.douse(boss, head)
            GroundScene.flinch(boss)
        }
        if (t == BossPose.EXTINGUISH.hitTick) {
            sound(boss, SoundEvents.WITHER_SPAWN, 0.9f, 1.4f)
            sound(boss, SoundEvents.BEACON_ACTIVATE, 2f, 1.3f)
            GroundScene.strike(boss, boss.position(), true)
        }
        if (t > BossPose.EXTINGUISH.hitTick && t % 6 == 0) sound(boss, SoundEvents.DEEPSLATE_BREAK, 1.6f, 0.4f + (t - BossPose.EXTINGUISH.hitTick) * 0.03f)
    }

    private fun sink(player: ServerPlayer, boss: ElderGuardian, t: Int) {
        // Пока пузырь цел, игрок в нём не задыхается, как и в бою
        BossBattleManager.maintainElderGuardianPlayerProtection(player)
        if (t == 1) sound(boss, SoundEvents.ELDER_GUARDIAN_HURT, 2f, 0.6f)
        val blink = BLINKS.indexOf(t)
        if (blink >= 0) {
            sound(boss, SoundEvents.CONDUIT_AMBIENT_SHORT, 2f, 0.9f - blink * 0.12f)
            GroundScene.dim(boss, blink)
            if (t == BLINKS.last()) sound(boss, SoundEvents.CONDUIT_DEACTIVATE, 2f, 0.6f)
        }
        if (t >= SPIKES && t < SPIKES + 26 && (t - SPIKES) % 4 == 0) sound(boss, SoundEvents.POINTED_DRIPSTONE_BREAK, 1.4f, 0.5f + (t - SPIKES) * 0.012f)
        if (t == REST) {
            sound(boss, SoundEvents.SAND_BREAK, 2f, 0.4f)
            sound(boss, SoundEvents.WARDEN_STEP, 2f, 0.5f)
        }
        if (t == BossPose.SINK.hitTick) {
            sound(boss, SoundEvents.CONDUIT_ACTIVATE, 2f, 1.2f)
            sound(boss, SoundEvents.ELDER_GUARDIAN_DEATH, 2f, 0.6f)
            GroundScene.flinch(boss)
        }
        if (t > BossPose.SINK.hitTick && t % 5 == 0) sound(boss, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 2f, 0.5f + (t - BossPose.SINK.hitTick) * 0.03f)
    }

    private fun shatter(boss: EnderDragon, t: Int) {
        val hit = BossPose.SHATTER.hitTick
        when (t) {
            1 -> sound(boss, SoundEvents.ENDER_DRAGON_HURT, 4f, 0.6f)
            8, 16 -> sound(boss, SoundEvents.ENDER_DRAGON_FLAP, 4f, 0.5f)
            30 -> sound(boss, SoundEvents.BEACON_ACTIVATE, 3f, 0.6f)
            38 -> {
                sound(boss, SoundEvents.ENDER_DRAGON_GROWL, 5f, 0.8f)
                sound(boss, SoundEvents.TRIDENT_RIPTIDE_3.value(), 4f, 0.6f)
                GroundScene.strike(boss, boss.position(), false)
            }
            42, 46, 50, 54 -> sound(boss, SoundEvents.ENDER_DRAGON_FLAP, 4f, 0.8f + (t - 42) * 0.03f)
            hit -> {
                // Предсмертный крик, как в обычной игре: его слышно по всему Краю
                boss.level().globalLevelEvent(1028, boss.blockPosition(), 0)
                sound(boss, SoundEvents.TRIDENT_THUNDER.value(), 3f, 1.5f)
            }
        }
        if (t > hit && (t - hit) % 7 == 0) {
            sound(boss, SoundEvents.AMETHYST_BLOCK_BREAK, 4f, 0.5f + (t - hit) * 0.025f)
            GroundScene.flinch(boss)
        }
    }

    private fun sound(boss: LivingEntity, sound: SoundEvent, volume: Float, pitch: Float) {
        (boss.level() as ServerLevel).playSound(null, boss.x, boss.y + 1.5, boss.z, sound, SoundSource.HOSTILE, volume, pitch)
    }

    /** Игрок выходит посреди финала: сервер может остановиться следом, поэтому босс умирает прямо сейчас. */
    fun onPlayerLeft(player: ServerPlayer) = finales.values.filter { it.player === player }.forEach(::finish)

    /** Босса выгружают вместе с чанком: после загрузки он будет без заморозки и с последней единицей здоровья. */
    fun onBossLeft(boss: LivingEntity) {
        finales.remove(boss.uuid)
    }
}
