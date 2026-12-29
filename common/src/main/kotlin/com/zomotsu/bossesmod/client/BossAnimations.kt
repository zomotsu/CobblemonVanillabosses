package com.zomotsu.bossesmod.client

import com.cobblemon.mod.common.client.CobblemonClient
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity
import com.mojang.blaze3d.vertex.PoseStack
import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.battle.BossPose
import com.zomotsu.bossesmod.network.BossPosePayload
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.monster.ElderGuardian
import net.minecraft.world.entity.monster.warden.Warden
import net.minecraft.world.phys.Vec3
import org.joml.Quaternionf
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Боссы двигаются в бою как покемоны: дышат, ревут, бросаются на цель, вздрагивают от удара. Движется только
 * картинка модели; сущность и её хитбокс остаются на месте.
 */
object BossAnimations {

    private class Playing(val pose: BossPose, val target: Int, val start: Int)

    private val playing = HashMap<Int, Playing>()

    @JvmStatic
    fun isPerishing(entity: Entity): Boolean = perish(entity) != null

    @JvmStatic
    fun isBoss(entity: Entity): Boolean =
        entity is WitherBoss || entity is Warden || entity is EnderDragon || entity is ElderGuardian

    fun onPose(payload: BossPosePayload) {
        val boss = Minecraft.getInstance().level?.getEntity(payload.boss) as? LivingEntity ?: return
        val pose = payload.pose() ?: return
        // Возвращаться на место нужно, только если босс ещё ждёт
        if (pose == BossPose.SETTLE && playing[payload.boss]?.pose.let { it != BossPose.CHARGE && it != BossPose.SOAR }) return
        if (boss is PokemonEntity) RaidDummies.onPose(boss, pose)
        // Вздрогнуть посреди своей атаки нельзя: рывок оборвался бы на полпути
        val current = playing[payload.boss]
        if (pose == BossFinale.pose(boss)) {
            (boss as? Warden)?.sonicBoomAnimationState?.stop()
            MoveEffects.onPerish(boss)
        }
        if (pose != BossPose.HURT || current == null || boss.tickCount - current.start >= current.pose.length) {
            playing[payload.boss] = Playing(pose, payload.target, boss.tickCount)
        }
        if (pose != BossPose.HURT && pose != BossPose.ROAR && boss is ElderGuardian && pose < BossPose.EMERGE) BubbleScene.ripple(boss.position(), if (pose == BossPose.SINK) pose.hitTick else if (pose >= BossPose.FREEZE) GuardianPoses.land(pose).toInt() else pose.hitTick + 4)
        if (pose == BossPose.HURT) {
            boss.hurtDuration = 10
            boss.hurtTime = 10
        }
    }

    fun reset() {
        playing.clear()
        RaidDummies.reset()
    }

    /** Какое движение идёт и сколько тиков. */
    fun current(entity: Entity, partialTick: Float): Pair<BossPose, Double>? {
        val current = playing[entity.id] ?: return null
        val t = (entity.tickCount + partialTick - current.start).toDouble()
        return if (t >= 0 && t < current.pose.length) current.pose to t else null
    }

    /** Сколько тиков босс уже умирает; null — он жив. */
    fun perish(entity: Entity, partialTick: Float = 0f): Double? = current(entity, partialTick)?.takeIf { it.first == BossFinale.pose(entity) }?.second

    /** Сдвиг вперёд и вверх в блоках, наклон к цели и крен в градусах, растяжение по высоте. */
    private class Motion {
        var forward = 0.0
        var up = 0.0
        var pitch = 0.0
        var roll = 0.0
        var spin = 0.0
        var stretch = 1.0
        var size = 1.0
    }

    @JvmStatic
    fun apply(entity: Entity, partialTick: Float, poseStack: PoseStack) {
        entity as LivingEntity
        val current = playing[entity.id]
        val motion = Motion()
        val time = (entity.tickCount + partialTick).toDouble()
        // В сцене у Дракона остаётся ИИ: его держит сервер
        val inBattle = ((entity as? Mob)?.isNoAi == true || entity is EnderDragon) && CobblemonClient.battle != null
        if (inBattle && entity.isAlive) breathe(entity, time, motion)
        val lone = entity is EnderDragon && entity.isNoAi && RaidDummies.straighten(entity)
        if (lone) motion.up += RaidDummies.HOVER
        // Дракон летит в сторону, обратную своему углу
        var forward = Vec3.directionFromRotation(0f, if (lone) entity.yBodyRot + 180 else entity.yBodyRot)
        if (current != null) {
            val t = time - current.start
            if (t < 0 || t >= current.pose.length || !entity.isAlive && current.pose != BossFinale.pose(entity)) {
                playing.remove(entity.id)
                if (current.pose == BossPose.SONIC && entity is Warden) entity.sonicBoomAnimationState.stop()
            } else {
                val target = entity.level().getEntity(current.target)
                val way = target?.position()?.subtract(entity.position())
                val distance = way?.horizontalDistance() ?: 6.0
                if (way != null && distance > 0.1) forward = Vec3(way.x / distance, 0.0, way.z / distance)
                play(entity, current.pose, t, distance, motion)
            }
        } else if (!inBattle && !lone) {
            return
        }

        poseStack.translate(forward.x * motion.forward, motion.up, forward.z * motion.forward)
        // Летающие наклоняются вокруг середины, стоящий Варден — вокруг ног
        val pivot = if (entity is Warden) 0.0 else entity.bbHeight / 2.0
        poseStack.translate(0.0, pivot, 0.0)
        val radians = (PI / 180).toFloat()
        poseStack.mulPose(Quaternionf().rotationAxis(motion.pitch.toFloat() * radians, forward.z.toFloat(), 0f, -forward.x.toFloat()))
        poseStack.mulPose(Quaternionf().rotationAxis(motion.roll.toFloat() * radians, forward.x.toFloat(), 0f, forward.z.toFloat()))
        poseStack.mulPose(Quaternionf().rotationY(motion.spin.toFloat() * radians))
        val wide = (motion.size / Math.sqrt(motion.stretch)).toFloat()
        poseStack.scale(wide, (motion.size * motion.stretch).toFloat(), wide)
        poseStack.translate(0.0, -pivot, 0.0)
    }

    /** Покой между ходами. */
    private fun breathe(entity: LivingEntity, time: Double, motion: Motion) {
        when (entity) {
            is Warden -> {
                motion.stretch = 1 + 0.022 * sin(time * 0.13)
                motion.roll = 1.6 * sin(time * 0.065)
            }
            is WitherBoss -> {
                motion.up = 0.25 + 0.22 * sin(time * 0.09)
                motion.forward = 0.12 * sin(time * 0.045)
                motion.roll = 3.5 * sin(time * 0.06)
                motion.pitch = 2.5 * sin(time * 0.09 + 1)
            }
            is ElderGuardian -> {
                motion.up = 0.2 * sin(time * 0.08)
                motion.roll = 5 * sin(time * 0.05)
                motion.stretch = 1 + 0.03 * sin(time * 0.16)
            }
            is EnderDragon -> {
                motion.up = 0.3 * sin(time * 0.07)
                motion.roll = 2.5 * sin(time * 0.045)
            }
        }
    }

    private fun play(entity: LivingEntity, pose: BossPose, t: Double, distance: Double, motion: Motion) {
        val hit = pose.hitTick.toDouble()
        val end = pose.length.toDouble()
        val big = if (entity is EnderDragon) 2.0 else 1.0
        when (pose) {
            BossPose.ROAR -> {
                val rise = smooth(0.0, hit, t) * (1 - smooth(end - 8, end, t))
                val shake = if (t in hit..end - 6) 1.0 else 0.0
                motion.size *= 1 + 0.14 * rise
                motion.pitch += -14 * smooth(0.0, hit - 3, t) * (1 - smooth(hit - 3, hit + 2, t)) + 12 * smooth(hit - 3, hit + 2, t) * (1 - smooth(end - 8, end, t))
                motion.roll += shake * 4 * sin(t * 2.6)
                if (entity !is Warden) motion.up += 0.9 * rise * big
            }
            BossPose.SHOOT -> {
                val charge = smooth(0.0, hit - 4, t) * (1 - smooth(hit - 1.5, hit + 1, t))
                val recoil = kick(t - hit, 5.0)
                motion.forward += (-0.8 * charge + 1.3 * recoil) * big
                motion.pitch += -20 * charge + 24 * recoil
                motion.stretch *= 1 - 0.1 * charge + 0.12 * recoil
                motion.roll += charge * charge * 2.2 * sin(t * 3.1)
            }
            BossPose.LUNGE -> {
                val crouch = smooth(0.0, 6.0, t) * (1 - smooth(6.0, 9.0, t))
                val dash = smooth(7.0, hit, t) * (1 - smooth(hit + 3, end, t))
                val reach = (distance - 1.6 - entity.bbWidth / 2 * 0.6).coerceIn(1.0, 14.0)
                val back = smooth(hit + 3, end, t)
                motion.forward += -0.7 * crouch * big + reach * dash
                motion.up += if (t < hit) 1.2 * sin(PI * ((t - 7) / (hit - 7)).coerceIn(0.0, 1.0)) else 0.8 * sin(PI * back)
                motion.pitch += -12 * crouch + 28 * dash * (1 - back)
                motion.stretch *= 1 - 0.2 * crouch + 0.1 * dash
            }
            BossPose.SLAM -> {
                val crouch = smooth(0.0, 4.0, t) * (1 - smooth(4.0, 7.0, t))
                val air = ((t - 5) / (hit - 5)).coerceIn(0.0, 1.0)
                val squash = kick(t - hit, 4.0)
                motion.up += 2.6 * big * sin(PI * Math.pow(air, 1.5)).coerceAtLeast(0.0)
                motion.pitch += -10 * sin(PI * air) + 10 * squash
                motion.stretch *= 1 - 0.22 * crouch - 0.28 * squash
            }
            BossPose.AURA -> {
                val rise = smooth(0.0, 10.0, t) * (1 - smooth(end - 8, end, t))
                motion.size *= 1 + 0.09 * rise + 0.05 * rise * sin(t * 0.9)
                if (entity is Warden) motion.stretch *= 1 + 0.06 * rise else {
                    motion.up += 0.7 * rise * big
                    motion.spin += 360 * smooth(4.0, end - 6, t)
                }
            }
            // Кости двигает WardenPoses, здесь только прыжок, шаг и вдох
            BossPose.POUND -> {
                val land = WardenPoses.land(pose)
                motion.up += 0.6 * sin(PI * ((t - hit + 9) / 9).coerceIn(0.0, 1.0)) + 1.3 * sin(PI * ((t - land + 11) / 11).coerceIn(0.0, 1.0))
                motion.stretch *= 1 - 0.1 * kick(t - hit, 4.0) - 0.16 * kick(t - land, 5.0)
            }
            BossPose.CLAMP -> {
                val land = WardenPoses.land(pose)
                motion.forward += 0.8 * smooth(land - 3, land, t) * (1 - smooth(land + 8, end, t)) - 0.4 * smooth(land - 15, land - 6, t) * (1 - smooth(land - 3, land, t))
            }
            BossPose.HEART -> {
                val beats = kick(t - hit + 34, 3.0) + kick(t - hit + 22, 3.0) + kick(t - hit + 10, 3.0)
                motion.size *= 1 + 0.045 * beats + 0.16 * smooth(hit - 4, hit, t) * (1 - smooth(hit + 16, end, t))
            }
            // Головы и позвоночник двигает WitherPoses
            BossPose.VORTEX -> {
                val land = WitherPoses.land(pose)
                val gather = smooth(0.0, hit - 8, t) * (1 - smooth(hit - 2, hit, t)) + smooth(land - 14, land - 5, t) * (1 - smooth(land - 2, land, t))
                val burst = smooth(hit - 2, hit + 1, t) * (1 - smooth(land - 14, land - 5, t)) + smooth(land - 2, land, t) * (1 - smooth(land + 12, end, t))
                motion.roll += burst * 1.4 * sin(t * 3.3) * (1 - smooth(land, land + 6, t))
                motion.forward += -0.5 * gather + 0.6 * burst
                motion.pitch += -12 * gather + 13 * burst
                motion.roll += gather * gather * 1.8 * sin(t * 2.7)
            }
            BossPose.SPIT -> {
                val back = smooth(0.0, hit - 6, t) * (1 - smooth(hit - 4, hit, t))
                val land = WitherPoses.land(pose)
                val spit = smooth(hit - 4, hit, t) * (1 - smooth(land + 8, end, t))
                motion.forward += -0.7 * back + 1.0 * spit
                motion.up += 0.4 * back
                motion.pitch += -20 * back + 22 * spit * (1 - 0.5 * smooth(hit + 6, hit + 14, t)) + 14 * kick(t - land, 5.0)
            }
            BossPose.UPROOT -> {
                val dig = smooth(0.0, 9.0, t) * (1 - smooth(11.0, 18.0, t))
                val land = WitherPoses.land(pose)
                val cock = smooth(land - 18, land - 9, t) * (1 - smooth(land - 7, land - 1, t))
                val pull = smooth(11.0, 18.0, t) * (1 - smooth(land - 7, land - 1, t))
                val slam = smooth(land - 7, land - 1, t) * (1 - smooth(land + 10, end, t))
                motion.up += -0.35 * dig + 0.9 * pull + 0.1 * slam + 0.35 * cock
                motion.pitch += 24 * dig - 18 * pull + 26 * slam - 12 * cock
                motion.forward += 0.3 * dig - 0.5 * pull + 0.8 * slam
                motion.roll += pull * 2.2 * sin(t * 2.4)
            }
            BossPose.WEAVE -> {
                val fold = smooth(0.0, 9.0, t) * (1 - smooth(hit - 3, hit, t))
                val land = WitherPoses.land(pose)
                val open = smooth(hit - 3, hit + 1, t) * (1 - smooth(land + 8, end, t))
                val push = smooth(hit + 8, land - 8, t) * (1 - smooth(land - 7, land - 2, t))
                motion.roll += push * 1.8 * sin(t * 3.0)
                motion.pitch += 14 * push + 12 * kick(t - land, 5.0)
                motion.forward += -0.4 * fold + 0.8 * open + 0.5 * push
                motion.pitch += 8 * fold - 16 * open
                motion.up += 0.55 * fold + 0.3 * open
                motion.size *= 1 - 0.05 * fold + 0.08 * open
            }
            BossPose.CROWN -> {
                val rise = smooth(4.0, 24.0, t) * (1 - smooth(end - 12, end, t))
                val beat = kick(t - hit, 5.0)
                motion.up += 0.6 * rise - 0.35 * beat
                motion.pitch += -8 * rise * (1 - smooth(hit - 3, hit, t)) + 8 * beat
                motion.size *= 1 + 0.12 * smooth(hit - 2, hit + 2, t) * (1 - smooth(end - 10, end, t))
            }
            // Шипы, глаз и хвост двигает GuardianPoses
            BossPose.FREEZE -> {
                val charge = smooth(0.0, hit - 4, t) * (1 - smooth(hit - 2, hit, t))
                val fire = smooth(hit - 2, hit + 1, t) * (1 - smooth(hit + 24, hit + 32, t))
                motion.forward += -0.8 * charge - 0.7 * fire + 0.9 * kick(t - GuardianPoses.land(pose), 5.0)
                motion.pitch += -20 * charge + 6 * fire + 14 * kick(t - GuardianPoses.land(pose), 5.0)
                motion.stretch *= 1 - 0.1 * charge
                motion.roll += fire * 1.6 * sin(t * 3.3)
            }
            BossPose.TIDE -> {
                val land = GuardianPoses.land(pose)
                val rise = smooth(0.0, 14.0, t) * (1 - smooth(hit + 6, hit + 12, t))
                val slam = smooth(hit + 6, hit + 12, t) * (1 - smooth(land, end, t))
                motion.up += 1.5 * rise
                motion.roll += 720 * smooth(1.0, hit + 8, t)
                motion.pitch += -18 * rise + 24 * slam
                motion.forward += -0.5 * rise + 0.9 * slam
                motion.stretch *= 1 - 0.22 * kick(t - hit - 11, 4.0)
            }
            BossPose.GAZE -> {
                val land = GuardianPoses.land(pose)
                val stare = smooth(0.0, hit, t) * (1 - smooth(land + 4, end, t))
                val snap = kick(t - land, 5.0)
                motion.forward += 0.7 * stare - 0.7 * snap
                motion.roll += 14 * stare * (1 - smooth(land - 4, land, t)) + 2.0 * smooth(land - 18, land - 2, t) * (1 - smooth(land - 1, land + 1, t)) * sin(t * 3.0)
                motion.size *= 1 - 0.05 * stare + 0.14 * snap
            }
            BossPose.VOLLEY -> {
                val ready = smooth(0.0, 16.0, t) * (1 - smooth(GuardianPoses.land(pose), end, t))
                motion.up += 0.6 * ready
                motion.pitch += -8 * ready * (1 - smooth(hit - 2, hit + 2, t))
                for (i in GuardianPoses.GEMS.indices) {
                    val recoil = kick(t - GuardianPoses.launch(i, hit), 2.0)
                    motion.forward -= 0.4 * recoil
                    motion.roll += (if (i % 2 == 0) 9 else -9) * recoil
                }
            }
            // Шею, пасть и крылья двигает DragonPoses
            BossPose.UNLEASH -> {
                val land = DragonPoses.land(pose)
                val back = smooth(0.0, hit - 7, t) * (1 - smooth(hit - 5, hit, t))
                val out = smooth(hit - 5, hit, t) * (1 - smooth(hit + 16, hit + 24, t))
                val lead = smooth(hit + 16, hit + 25, t) * (1 - smooth(land - 5, land, t))
                motion.forward += -1.6 * back + 1.3 * out + 0.9 * kick(t - land, 6.0)
                motion.up += 0.8 * back + 0.9 * lead - 0.8 * kick(t - land, 6.0)
                motion.pitch += -10 * back + 7 * out - 6 * lead + 10 * kick(t - land, 6.0)
                motion.roll += out * 0.8 * sin(t * 3.0)
            }
            BossPose.BLAZE -> {
                val land = DragonPoses.land(pose)
                val back = smooth(0.0, hit - 6, t) * (1 - smooth(hit - 4, hit, t))
                val thin = smooth(hit - 4, hit, t) * (1 - smooth(land - 13, land - 7, t))
                val breath = smooth(land - 13, land - 6, t) * (1 - smooth(land - 5, land - 2, t))
                val full = smooth(land - 5, land - 2, t) * (1 - smooth(land + 11, end, t))
                motion.forward += -1.2 * back + 0.4 * thin - 2.0 * breath + 1.6 * full
                motion.up += 0.6 * back + 1.3 * breath - 0.4 * full
                motion.pitch += -9 * back + 3 * thin - 14 * breath + 9 * full
                motion.roll += full * 1.1 * sin(t * 3.1) * (1 - smooth(land + 8, land + 14, t))
                motion.size *= 1 + 0.04 * breath
            }
            BossPose.STARE -> {
                val land = DragonPoses.land(pose)
                val gaze = smooth(0.0, 14.0, t) * (1 - smooth(land - 5, land, t))
                val strain = smooth(land - 20, land - 9, t) * (1 - smooth(land - 5, land - 3, t))
                motion.up += 0.9 * gaze + 0.5 * strain - 0.9 * kick(t - land, 7.0)
                motion.forward += -0.5 * gaze + 1.2 * kick(t - land, 7.0)
                motion.pitch += -6 * gaze - 4 * strain + 12 * kick(t - land, 7.0)
                motion.roll += strain * 1.2 * sin(t * 3.2)
            }
            BossPose.HURL -> {
                val land = DragonPoses.land(pose)
                val tuck = smooth(0.0, hit - 8, t) * (1 - smooth(hit - 5, hit, t))
                val fling = smooth(hit - 5, hit, t) * (1 - smooth(land - 6, land, t))
                motion.up += -0.7 * tuck + 1.2 * fling - 1.1 * kick(t - land, 6.0)
                motion.forward += -0.9 * tuck + 0.5 * fling + 0.9 * kick(t - land, 6.0)
                motion.pitch += 9 * tuck - 11 * fling + 13 * kick(t - land, 6.0)
            }
            BossPose.SONIC -> if (entity is Warden) {
                sonicBoom(entity, t)
                // Отдача луча: Вардена отталкивает и трясёт, пока грудь открыта
                val fire = smooth(hit - 1, hit + 1, t) * (1 - smooth(hit + SonicShape.HOLD, hit + SonicShape.HOLD + 6, t))
                motion.forward += -0.45 * fire + 0.5 * kick(t - WardenPoses.land(pose), 5.0)
                motion.roll += fire * 1.3 * sin(t * 3.3)
            }
            // Колени и руки двигает WardenPoses
            BossPose.PERISH -> {
                val kneel = BossFinale.KNEEL.toDouble()
                val last = BossFinale.END.toDouble()
                val torn = smooth(hit - 3, hit + 1, t)
                motion.forward -= 0.8 * smooth(0.0, 4.0, t) * (1 - 0.5 * smooth(6.0, kneel, t))
                motion.pitch -= 9 * kick(t - 1, 4.0)
                motion.roll += 5 * sin(t * 0.55) * smooth(2.0, 6.0, t) * (1 - smooth(kneel - 6, kneel, t))
                motion.stretch *= 1 - 0.1 * kick(t - kneel, 4.0)
                // Последние удары сердца сотрясают всё тело
                for (beat in BossFinale.BEATS) {
                    val push = kick(t - beat, 2.6)
                    motion.size *= 1 + 0.05 * push
                    motion.roll += 2.4 * push * sin(t * 2.9)
                }
                // Сердце тянет тело за собой вверх
                motion.up += 0.9 * smooth(hit, last - 4, t)
                motion.roll += torn * (0.8 + 1.6 * smooth(hit, last, t)) * sin(t * 3.4)
                motion.size *= 1 + 0.12 * kick(t - hit, 5.0) + 0.07 * smooth(last - 8, last, t)
                if (t >= last) motion.size = 0.001
            }
            // Головы и хвост двигает WitherPoses. С каждой погасшей головой Иссушитель оседает, потом свет поднимает его
            BossPose.EXTINGUISH -> {
                val last = BossFinale.WITHER_END.toDouble()
                val rise = smooth(hit, last - 6, t)
                var sag = 0.0
                for ((i, head) in BossFinale.HEADS.withIndex()) {
                    val push = kick(t - head, 5.0)
                    val strain = smooth(head - 9.0, head - 1.0, t) * (1 - smooth(head - 1.0, head + 1.0, t))
                    sag += smooth(head.toDouble(), head + 7.0, t) / 3
                    motion.roll += (if (i == 0) 13 else if (i == 1) -13 else 0) * push + strain * 2.2 * sin(t * 3.0)
                    motion.pitch += (if (i == 2) 16 else 6) * push - 7 * strain
                    motion.up += 0.25 * strain
                }
                // Покой между ходами держал его чуть выше
                motion.up += 0.25 * (1 - smooth(0.0, 8.0, t)) - 0.45 * sag * (1 - rise) + 1.7 * rise
                motion.forward -= 0.9 * smooth(0.0, 4.0, t) * (1 - 0.6 * smooth(8.0, 40.0, t))
                motion.pitch += -10 * kick(t - 1, 4.0) + 20 * sag * (1 - smooth(hit - 2, hit + 6, t)) - 10 * rise
                motion.roll += smooth(hit, last, t) * 2.6 * sin(t * 3.4)
                motion.size *= 1 + 0.1 * kick(t - hit, 5.0) + 0.14 * smooth(last - 12, last, t)
                if (t >= last) motion.size = 0.001
            }
            // Глаз и шипы двигает GuardianPoses, путь тела общий с GuardianFinale
            BossPose.SINK -> {
                val last = BossFinale.GUARDIAN_END.toDouble()
                val rest = BossFinale.REST.toDouble()
                val swell = smooth(hit, last, t)
                motion.up += GuardianFinale.lift(t)
                motion.forward -= 0.9 * smooth(0.0, 5.0, t)
                motion.pitch += -16 * kick(t - 1, 5.0) - 24 * smooth(30.0, 46.0, t) * (1 - smooth(56.0, rest, t)) + 9 * smooth(56.0, rest, t)
                motion.roll += 7 * sin(t * 0.17) * (1 - smooth(50.0, rest, t)) + 24 * smooth(36.0, rest, t) + 5 * kick(t - rest, 3.0)
                motion.stretch *= 1 - 0.1 * kick(t - rest, 3.5)
                for (blink in BossFinale.BLINKS) motion.size *= 1 - 0.025 * kick(t - blink, 4.0)
                motion.roll += swell * 2.4 * sin(t * 3.4)
                motion.size *= 1 + 0.05 * kick(t - hit, 5.0) + 0.14 * swell
                if (t >= last) motion.size = 0.001
            }
            // Шею, пасть и крылья двигает DragonPoses, путь тела общий с DragonFinale. Свет изнутри и тающую шкуру рисует сама игра
            BossPose.SHATTER -> {
                val last = BossFinale.DRAGON_END.toDouble()
                motion.up += DragonFinale.lift(t)
                motion.forward += DragonFinale.forward(t)
                motion.pitch += DragonFinale.pitch(t) - 14 * kick(t - 1, 4.0)
                motion.roll += 40 * smooth(5.0, 24.0, t) * (1 - smooth(30.0, 38.0, t)) + 9 * sin(t * 0.7) * kick(t - 1, 9.0)
                motion.roll += smooth(hit, last, t) * 2.4 * sin(t * 3.4)
                motion.spin += 360 * smooth(DragonFinale.DASH, hit - 1, t)
                motion.stretch *= 1 + 0.12 * smooth(DragonFinale.DASH, 46.0, t) * (1 - smooth(50.0, hit, t))
                motion.size *= 1 + 0.12 * kick(t - hit, 5.0) + 0.1 * smooth(last - 14, last, t)
                if (t >= last) motion.size = 0.001
                if (entity is EnderDragon) entity.dragonDeathTime = if (t < hit) 0 else 1 + (158 * (t - hit) / (last - hit)).toInt().coerceAtMost(160)
            }
            // Кости Вардена двигает ванильная анимация (RaidDummies), здесь только дрожь земли под ним
            BossPose.EMERGE -> {
                val cry = smooth(hit - 22, hit - 14, t) * (1 - smooth(end - 14, end, t))
                when (entity) {
                    is WitherBoss -> {
                        val rise = smooth(4.0, 62.0, t)
                        motion.up += -4.4 * (1 - rise) + 0.7 * sin(PI * smooth(30.0, 80.0, t))
                        motion.spin += 540 * (1 - smooth(4.0, 70.0, t))
                        motion.size *= 1 + 0.12 * cry
                        motion.pitch -= 8 * cry
                    }
                    is EnderDragon -> {
                        val left = 1 - smooth(0.0, 66.0, t)
                        motion.up += 15 * left
                        motion.forward -= 10 * left
                        motion.pitch += 22 * left * smooth(0.0, 20.0, t) - 12 * kick(t - 62, 8.0)
                        motion.roll += 16 * sin(t * 0.09) * left
                    }
                    is ElderGuardian -> {
                        val rise = smooth(4.0, 66.0, t)
                        motion.up += -3.6 * (1 - rise)
                        motion.spin += 720 * (1 - smooth(4.0, 76.0, t))
                        motion.size *= 1 + 0.16 * cry
                    }
                    else -> motion.roll += 0.8 * sin(t * 3.1) * (1 - smooth(60.0, hit, t))
                }
                if (entity !is Warden) motion.roll += 2.5 * cry * sin(t * 2.6)
            }
            BossPose.SOAR -> {
                val up = smooth(0.0, hit, t)
                motion.up += SKY * up + 0.5 * up * sin(t * 0.42 + 2)
                motion.forward -= 3 * up
                motion.pitch += -22 * smooth(0.0, 8.0, t) * (1 - smooth(12.0, hit, t)) + 10 * up
                motion.roll += 7 * up * sin(t * 0.08)
            }
            BossPose.DIVE -> {
                val fall = Math.pow((t / hit).coerceIn(0.0, 1.0), 1.7)
                val back = smooth(hit + 5, end, t)
                val reach = (distance - 9.0).coerceIn(0.0, 14.0)
                motion.up += SKY * (1 - fall) - 0.6 * kick(t - hit, 4.0)
                motion.forward += (-3 * (1 - fall) + reach * fall) * (1 - back)
                motion.pitch += 34 * smooth(0.0, 4.0, t) * (1 - smooth(hit - 2, hit + 4, t)) - 12 * kick(t - hit - 2, 5.0)
            }
            BossPose.SETTLE -> if (entity is EnderDragon) {
                motion.up += SKY * (1 - smooth(0.0, end - 3, t))
                motion.forward -= 3 * (1 - smooth(0.0, end - 3, t))
            } else {
                val knock = kick(t, 5.0)
                motion.forward -= 0.5 * knock
                motion.pitch -= 12 * knock
                motion.roll += 8 * knock * sin(t * 1.4)
            }
            // Сгибается, раздувает грудь и дрожит всё сильнее; руки разводит WardenPoses
            BossPose.CHARGE -> {
                val grow = smooth(0.0, hit, t)
                if (entity is WitherBoss) motion.up += 0.7 * grow
                // Страж со своими шипами не отступает, а медленно крутится
                if (entity is ElderGuardian) motion.roll += 10 * grow * sin(t * 0.12)
                motion.forward -= 0.35 * grow
                motion.pitch -= 7 * grow
                motion.size *= 1 + 0.05 * grow + 0.035 * grow * sin(t * 0.55)
                motion.roll += 1.1 * grow * sin(t * 2.9)
            }
            BossPose.HURT -> {
                val knock = exp(-t / 4.0) * (1 - exp(-t * 1.5)) * 1.4
                motion.forward -= 0.9 * knock * big
                motion.pitch -= 16 * knock
                motion.roll += 9 * exp(-t / 4.5) * sin(t * 2.2)
                motion.stretch *= 1 - 0.09 * knock * cos(t * 0.8)
            }
        }
    }

    /** Ставит ванильную анимацию на нужный кадр: быстрый замах, выстрел в обычном темпе, пауза с раскрытой грудью. */
    private fun sonicBoom(warden: Warden, t: Double) {
        val frame = when {
            t < 22 -> t * 1.5
            t < 28 -> 33 + (t - 22)
            t < 66 -> 39 + (t - 28) * 9 / 38
            else -> 48 + (t - 66) * 12 / 22
        }
        // Модель сама прибавит к этому долю тика, поэтому вычитаем её
        val partial = t - Math.floor(t)
        warden.sonicBoomAnimationState.start(warden.tickCount)
        warden.sonicBoomAnimationState.fastForward(1, (frame - partial).toFloat())
    }

    /** Как высоко ждёт Дракон перед пике. */
    private const val SKY = 8.0

    private fun smooth(from: Double, to: Double, t: Double): Double {
        val x = ((t - from) / (to - from)).coerceIn(0.0, 1.0)
        return x * x * (3 - 2 * x)
    }

    /** Резкий толчок в момент 0, который гаснет за несколько раз по [fade] тиков. */
    private fun kick(t: Double, fade: Double): Double = if (t <= -1) 0.0 else if (t < 0) t + 1 else exp(-t / fade)
}
