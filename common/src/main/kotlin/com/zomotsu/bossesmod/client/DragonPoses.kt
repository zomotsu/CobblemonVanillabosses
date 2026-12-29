package com.zomotsu.bossesmod.client

import com.cobblemon.mod.common.client.CobblemonClient
import com.zomotsu.bossesmod.battle.BossPose
import com.zomotsu.bossesmod.battle.MoveStyle
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.client.model.geom.ModelPart
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import kotlin.math.exp
import kotlin.math.sin

/**
 * Движения костей Эндер Дракона: пять позвонков шеи, голова, челюсть, крылья и хвост. Модель собирает их сама при
 * рисовании, поэтому поправки вставляет DragonModelMixin. Наклон всего тела — в BossAnimations.
 */
object DragonPoses {

    /** Наклон позвонков от тела к голове и самой головы, вниз — плюс. */
    private class Spine(vararg val neck: Double, val head: Double)

    /** Шея отведена назад, как у змеи перед броском. */
    private val REAR = Spine(-58.0, -62.0, -38.0, 8.0, 36.0, head = 30.0)
    /** Шея вытянута к цели. */
    private val THRUST = Spine(6.0, 2.0, 4.0, 14.0, 22.0, head = 24.0)
    /** Голова поджата к груди. */
    private val TUCK = Spine(-46.0, -14.0, 34.0, 62.0, 74.0, head = 82.0)
    /** Голова задрана к небу. */
    private val HIGH = Spine(-34.0, -48.0, -52.0, -40.0, -24.0, head = -26.0)
    /** Голова поднята и смотрит на цель сверху. */
    private val LOFTY = Spine(-44.0, -52.0, -30.0, 2.0, 26.0, head = 34.0)

    private val neck = DoubleArray(5)
    private var head = 0.0
    private var yaw = 0.0
    private var roll = 0.0
    private var jaw = 0.0
    /** Насколько пасть и крылья слушаются атаки, а не обычного взмаха. */
    private var jawed = 0.0
    private var winged = 0.0
    /** Крылья: вверх, загиб концов вниз и вперёд, в градусах. */
    private var lift = 0.0
    private var curl = 0.0
    private var sweep = 0.0
    private var tail = 0.0
    private var shake = 0.0

    /** Тик удара по цели. */
    fun land(pose: BossPose): Double = pose.hitTick + when (pose) {
        BossPose.UNLEASH -> MoveStyle.SERPENT
        BossPose.BLAZE -> MoveStyle.BLAZE
        BossPose.STARE -> MoveStyle.CRYSTALS
        else -> MoveStyle.COMET
    }.landAfter(0.0).toDouble()

    private fun kick(t: Double, fade: Double): Double = if (t <= -1) 0.0 else if (t < 0) t + 1 else exp(-t / fade)

    private fun bend(spine: Spine, weight: Double) {
        for (i in neck.indices) neck[i] += spine.neck[i] * weight
        head += spine.head * weight
    }

    private fun wings(weight: Double, up: Double, tips: Double, ahead: Double = 0.0) {
        val w = weight.coerceIn(0.0, 1.0)
        winged = maxOf(winged, w)
        lift += up * w
        curl += tips * w
        sweep += ahead * w
    }

    /** Поза этого кадра; зовётся перед рисованием модели. */
    @JvmStatic
    fun begin(entity: Entity, partialTick: Float) {
        neck.fill(0.0)
        head = 0.0; yaw = 0.0; roll = 0.0; jaw = 0.0; jawed = 0.0; winged = 0.0; lift = 0.0; curl = 0.0; sweep = 0.0; tail = 0.0; shake = 0.0
        val (pose, t) = BossAnimations.current(entity, partialTick) ?: return
        val hit = pose.hitTick.toDouble()
        val end = pose.length.toDouble()
        when (pose) {
            BossPose.ROAR -> {
                val rise = smooth(0.0, hit, t) * (1 - smooth(end - 8, end, t))
                bend(HIGH, 0.75 * rise)
                jawed = rise; jaw = 52.0 * smooth(hit - 3, hit, t)
                wings(rise, 42.0, -8.0, 14.0)
                shake = 5 * sin(t * 2.6) * smooth(hit - 2, hit, t) * rise
            }
            BossPose.HURT -> {
                val knock = kick(t, 4.0)
                bend(TUCK, 0.45 * knock)
                yaw = 26 * knock
                jawed = knock; jaw = 30.0
                tail = -16 * knock
            }
            BossPose.SHOOT -> {
                val back = smooth(0.0, hit - 4, t) * (1 - smooth(hit - 3, hit, t))
                val out = smooth(hit - 3, hit, t) * (1 - smooth(hit + 6, end, t))
                bend(REAR, back); bend(THRUST, out)
                jawed = back + out; jaw = 14 * back + 46 * out
                wings(back + out, 44 * back - 6 * out, 10.0)
            }
            // Змей рвётся из пасти: она раскрыта, пока не выйдет хвост, потом голова ведёт его и кивает на удар
            BossPose.UNLEASH -> {
                val land = land(pose)
                val back = smooth(0.0, hit - 7, t) * (1 - smooth(hit - 5, hit, t))
                val out = smooth(hit - 5, hit, t) * (1 - smooth(hit + 16, hit + 24, t))
                val lead = smooth(hit + 16, hit + 25, t) * (1 - smooth(land - 5, land, t))
                val strike = smooth(land - 5, land, t) * (1 - smooth(land + 10, end, t))
                bend(REAR, 1.05 * back); bend(THRUST, out); bend(LOFTY, 1.1 * lead); bend(THRUST, 1.2 * strike)
                jawed = back + out + lead + strike
                jaw = 26 * back * smooth(2.0, hit - 8, t) + 60 * out + 8 * lead + 48 * strike * (1 - smooth(land + 4, land + 12, t))
                shake = 2.4 * sin(t * 2.9) * out
                wings(back + out + lead + strike, 50 * back + 14 * out + 46 * lead - 26 * strike, -6 * back + 14 * out - 4 * lead + 26 * strike, 12 * back + 10 * lead)
                tail = -14 * back + 12 * out - 12 * lead + 16 * strike
            }
            // Тонкая струя, вдох в тишине, потом полная пасть огня
            BossPose.BLAZE -> {
                val land = land(pose)
                val back = smooth(0.0, hit - 6, t) * (1 - smooth(hit - 4, hit, t))
                val thin = smooth(hit - 4, hit, t) * (1 - smooth(land - 13, land - 7, t))
                val breath = smooth(land - 13, land - 6, t) * (1 - smooth(land - 5, land - 2, t))
                val full = smooth(land - 5, land - 2, t) * (1 - smooth(land + 11, end, t))
                bend(REAR, 0.9 * back); bend(THRUST, 0.85 * thin); bend(REAR, 1.15 * breath); bend(THRUST, 1.15 * full)
                jawed = back + thin + breath + full
                jaw = 18 * back + 26 * thin + 4 * breath + 66 * full * (1 - smooth(land + 9, land + 18, t))
                yaw = 5 * sin(t * 0.42) * thin
                shake = 1.6 * sin(t * 3.1) * thin + 3.4 * sin(t * 2.7) * full * (1 - smooth(land + 8, land + 14, t))
                wings(back + thin + breath + full, 40 * back + 20 * thin + 56 * breath - 10 * full, 6 * back + 10 * thin - 10 * breath + 18 * full, 10 * back + 16 * breath - 12 * full)
                tail = -12 * back - 18 * breath + 16 * full
            }
            // Держит цель взглядом, крылья сводит вокруг неё и хлопает ими
            BossPose.STARE -> {
                val land = land(pose)
                val gaze = smooth(0.0, 14.0, t) * (1 - smooth(land - 5, land, t))
                val clap = smooth(land - 5, land, t) * (1 - smooth(land + 10, end, t))
                val strain = smooth(land - 20, land - 9, t) * (1 - smooth(land - 5, land - 3, t))
                bend(LOFTY, 1.0 * gaze + 0.25 * strain); bend(THRUST, 1.1 * clap)
                jawed = gaze + clap
                jaw = 2 * gaze + 44 * clap * (1 - smooth(land + 5, land + 13, t))
                roll = 7 * sin(t * 0.16) * gaze * (1 - strain)
                shake = 2.2 * sin(t * 3.0) * strain
                wings(gaze + clap, 26 * gaze + 26 * strain - 34 * clap, 4 * gaze - 12 * strain + 34 * clap, 30 * gaze + 14 * strain + 26 * clap)
                tail = -10 * gaze - 8 * strain + 16 * clap
            }
            // Обмяк и падает, взмывает со сложенными крыльями, распахивается и кричит в небо
            BossPose.SHATTER -> {
                val dash = DragonFinale.DASH
                val limp = smooth(2.0, 12.0, t) * (1 - smooth(dash - 8, dash, t))
                val fly = smooth(dash - 8, dash, t) * (1 - smooth(hit - 5, hit, t))
                val torn = smooth(hit - 5, hit, t)
                bend(HIGH, 0.5 * kick(t - 1, 5.0)); bend(TUCK, 0.55 * limp); bend(THRUST, 0.9 * fly); bend(HIGH, 0.7 * torn)
                jawed = maxOf(kick(t - 1, 6.0), limp, fly, torn)
                jaw = 44 * kick(t - 1, 6.0) + 10 * limp + 26 * fly + 58 * torn
                shake = 4 * sin(t * 2.8) * torn
                roll = 14 * sin(t * 0.3) * limp
                // В падении крылья задирает ветром, на рывке бьют часто
                wings(1.0, 62 * limp + fly * (14 + 34 * sin(t * 0.85)) + torn * (24 + 7 * sin(t * 1.9)), -24 * limp + fly * 12 * sin(t * 0.85 - 1) - 10 * torn, -14 * limp - 26 * fly + 6 * torn)
                tail = 16 * limp - 10 * fly + 9 * sin(t * 0.9) * torn
            }
            // Слетает с вышины и встречает землю крыльями
            BossPose.EMERGE -> {
                val fly = 1 - smooth(52.0, 70.0, t)
                val cry = smooth(hit - 22, hit - 14, t) * (1 - smooth(end - 14, end, t))
                bend(THRUST, 0.8 * fly); bend(HIGH, 0.75 * cry)
                jawed = maxOf(fly, cry); jaw = 6 * fly + 54 * cry
                shake = 5 * sin(t * 2.6) * cry
                wings(maxOf(1 - smooth(72.0, 84.0, t), cry), 26 * fly * sin(t * 0.5) + 44 * smooth(50.0, 60.0, t) * (1 - smooth(68.0, 80.0, t)) + 40 * cry, -6.0, 16 * cry)
                tail = -12 * fly + 8 * cry
            }
            // Держится в вышине частыми взмахами и смотрит вниз
            BossPose.SOAR -> {
                val up = smooth(0.0, hit, t)
                bend(LOFTY, 1.2 * up)
                jawed = up; jaw = 8 + 6 * sin(t * 0.2)
                wings(up, 18 + 32 * sin(t * 0.42), 14 * sin(t * 0.42 - 1.1), 6.0)
                tail = 10 * sin(t * 0.21)
            }
            // Складывает крылья, падает и распахивает их над самой целью
            BossPose.DIVE -> {
                val fall = 1 - smooth(hit - 4, hit, t)
                val strike = smooth(hit - 4, hit, t) * (1 - smooth(hit + 6, end, t))
                bend(THRUST, 1.1 * fall + 1.2 * strike)
                jawed = fall + strike; jaw = 34 * fall + 58 * strike
                wings(fall + strike, 58 * fall - 14 * strike, -20 * fall + 20 * strike, -34 * fall + 18 * strike)
                tail = -14 * fall + 16 * strike
            }
            BossPose.SETTLE -> wings(1 - smooth(hit, end, t), 40.0, -8.0)
            // Копит шар у груди, швыряет его вверх, следит за ним и обрушивает кивком
            else -> if (pose == BossPose.HURL) {
                val land = land(pose)
                val tuck = smooth(0.0, hit - 8, t) * (1 - smooth(hit - 5, hit, t))
                val fling = smooth(hit - 5, hit, t) * (1 - smooth(land - 6, land, t))
                val slam = smooth(land - 6, land, t) * (1 - smooth(land + 9, end, t))
                bend(TUCK, 0.8 * tuck); bend(HIGH, 0.55 * fling + 0.35 * kick(t - hit, 5.0)); bend(THRUST, 1.5 * slam)
                jawed = tuck + fling + slam
                jaw = 40 * tuck + 34 * fling * (1 - 0.6 * smooth(hit + 6, hit + 14, t)) + 40 * slam * (1 - smooth(land + 5, land + 12, t))
                shake = 1.8 * sin(t * 3.0) * tuck
                wings(tuck + fling + slam, 18 * tuck + 48 * fling - 30 * slam, 26 * tuck - 8 * fling + 28 * slam, 24 * tuck + 6 * fling)
                tail = 14 * tuck - 14 * fling + 18 * slam
            }
        }
        jawed = jawed.coerceIn(0.0, 1.0)
    }

    /** Без движения модель машет крыльями пять раз в секунду, а без ИИ застывает; в бою дракон парит спокойно. */
    @JvmStatic
    fun flap(entity: Entity, partialTick: Float, usual: Float): Float =
        if (CobblemonClient.battle == null && !BossAnimations.isPerishing(entity) && !RaidDummies.isActor(entity)) usual else (Math.floorMod(entity.tickCount, 2400) + partialTick) * 0.04f

    /** Поправка наклона части шеи [part] (6 — голова) в градусах. */
    @JvmStatic
    fun bend(part: Int): Float = (if (part < 5) neck[part] else head).toFloat()

    @JvmStatic
    fun tail(part: Int): Float = (tail * (0.4 + part / 12.0)).toFloat()

    @JvmStatic
    fun head(head: ModelPart, jaw: ModelPart) {
        head.yRot += ((yaw + shake) * Mth.DEG_TO_RAD).toFloat()
        head.zRot += ((roll + shake) * Mth.DEG_TO_RAD).toFloat()
        jaw.xRot = Mth.lerp(jawed, jaw.xRot.toDouble(), this.jaw * Mth.DEG_TO_RAD).toFloat()
    }

    @JvmStatic
    fun wings(left: ModelPart, leftTip: ModelPart, right: ModelPart, rightTip: ModelPart) {
        if (winged <= 0) return
        // Половина обычного взмаха остаётся, чтобы крылья не застывали
        left.zRot = Mth.lerp(winged, left.zRot.toDouble(), left.zRot * 0.3 - lift * Mth.DEG_TO_RAD).toFloat()
        leftTip.zRot = Mth.lerp(winged, leftTip.zRot.toDouble(), leftTip.zRot * 0.3 + curl * Mth.DEG_TO_RAD).toFloat()
        left.yRot += (sweep * Mth.DEG_TO_RAD).toFloat()
        right.zRot = -left.zRot
        rightTip.zRot = -leftTip.zRot
        right.yRot = -left.yRot
    }
}
