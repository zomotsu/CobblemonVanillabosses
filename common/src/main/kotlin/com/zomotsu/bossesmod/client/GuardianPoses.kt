package com.zomotsu.bossesmod.client

import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.battle.BossPose
import com.zomotsu.bossesmod.battle.MoveStyle
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.client.model.geom.ModelPart
import net.minecraft.util.Mth
import org.joml.Vector3f
import kotlin.math.sin

/** Движения Древнего стража: двенадцать шипов, глаз и хвост. Наклон всего тела — в BossAnimations. */
object GuardianPoses {

    private val X = intArrayOf(0, 0, 1, -1, -1, 1, 1, -1, 0, 0, 1, -1)
    private val Y = intArrayOf(-1, -1, -1, -1, 0, 0, 0, 0, 1, 1, 1, 1)
    private val Z = intArrayOf(1, -1, 0, 0, -1, -1, 1, 1, 1, -1, 0, 0)

    /** Шипы, на которых растут кристаллы, в порядке выстрелов. */
    val GEMS = intArrayOf(1, 4, 5, 2, 3, 7, 6, 0)

    /** Тик, на котором улетает кристалл [i]. */
    fun launch(i: Int, hit: Double) = hit + i * 3.0

    /** Тик удара по цели. */
    fun land(pose: BossPose): Double = pose.hitTick + when (pose) {
        BossPose.FREEZE -> MoveStyle.FREEZE
        BossPose.TIDE -> MoveStyle.TIDE
        BossPose.GAZE -> MoveStyle.CAGE
        else -> MoveStyle.GEMS
    }.landAfter(0.0).toDouble()

    /** Насколько открыт глаз умирающего стража: моргает всё дольше, потом закрывается насовсем. */
    fun open(t: Double): Double {
        var open = 1.0
        for ((i, blink) in BossFinale.BLINKS.withIndex()) {
            val shut = smooth(blink - 3.0, blink.toDouble(), t)
            open *= if (i == BossFinale.BLINKS.size - 1) 1 - shut else 1 - shut * (1 - smooth(blink + 1.0 + i, blink + 4.0 + i, t))
        }
        return open
    }

    fun fits(root: ModelPart): Boolean {
        if (!root.hasChild("head")) return false
        val head = root.getChild("head")
        return head.hasChild("eye") && head.hasChild("tail0") && (0 until 12).all { head.hasChild("spike$it") }
    }

    /** Куда торчит шип, в осях модели. */
    fun way(i: Int): Vector3f = Vector3f(X[i].toFloat(), Y[i].toFloat(), Z[i].toFloat()).normalize()

    fun apply(root: ModelPart, pose: BossPose?, t: Double) {
        val head = root.getChild("head")
        val eye = head.getChild("eye")
        // Игра не возвращает на место то, чего сама не двигает
        eye.xScale = 1f
        eye.yScale = 1f
        for (i in 0 until 12) head.getChild("spike$i").let { it.xScale = 1f; it.yScale = 1f; it.zScale = 1f }
        if (pose == null || pose < BossPose.FREEZE) return
        val hit = pose.hitTick.toDouble()
        val end = pose.length.toDouble()
        val land = land(pose)
        val weight = smooth(0.0, 4.0, t) * (1 - smooth(end - 12, end, t))

        /** [out] 1 — шип выдвинут как обычно, 0.45 — спрятан, больше 1 — вытянут. */
        fun spikes(out: (Int) -> Double) {
            for (i in 0 until 12) {
                val part = head.getChild("spike$i")
                val far = (8 * out(i)).toFloat()
                part.x = Mth.lerp(weight.toFloat(), part.x, X[i] * far)
                part.y = Mth.lerp(weight.toFloat(), part.y, 16 + Y[i] * far)
                part.z = Mth.lerp(weight.toFloat(), part.z, Z[i] * far)
            }
        }

        fun tail(degrees: Double) {
            var part = head
            for (i in 0..2) {
                part = part.getChild("tail$i")
                part.yRot = Mth.lerp(weight.toFloat(), part.yRot, (degrees * (0.4 + 0.3 * i) * Mth.DEG_TO_RAD).toFloat())
            }
        }

        fun eye(size: Double) {
            val s = Mth.lerp(weight, 1.0, size).toFloat()
            eye.xScale = s
            eye.yScale = s
            // Глаз растёт от своей середины, а не от точки крепления
            eye.y -= 16 * (s - 1)
        }

        when (pose) {
            // Шипы вытягиваются по одному, с выстрелом все разом вжимаются и дрожат, пока идёт луч
            BossPose.FREEZE -> {
                val fire = smooth(hit - 2, hit + 1, t) * (1 - smooth(hit + 24, hit + 30, t))
                spikes { i -> Mth.lerp(fire, 0.7 + 0.75 * smooth(i * 1.2, i * 1.2 + 5, t) - 0.6 * smooth(hit - 5, hit - 2, t), 0.6 + 0.06 * sin(t * 4 + i * 2)) + 0.7 * smooth(land - 1, land + 1, t) * (1 - smooth(land + 4, land + 16, t)) }
                eye(1 + 0.5 * smooth(4.0, hit, t) + 0.6 * fire)
                tail(16 * sin(t * 0.5) * (1 - fire))
            }
            // В подъёме собирается в комок, с ударом вниз раскрывается, хвост хлещет следом
            BossPose.TIDE -> {
                val burst = smooth(hit + 6, hit + 11, t)
                spikes { Mth.lerp(burst, 0.95 + 0.25 * sin(t * 1.1 + it), 1.4) }
                eye(1 + 0.3 * burst)
                tail(-46 * smooth(0.0, 12.0, t) * (1 - burst) + 52 * burst * (1 - smooth(land - 10, land, t)))
            }
            BossPose.GAZE -> {
                val snap = smooth(land - 1.5, land + 0.5, t)
                spikes { Mth.lerp(snap, 0.5 + 0.03 * sin(t * 1.4 + it), 1.45) }
                eye(1 + 1.0 * smooth(2.0, hit, t) * (1 - 0.7 * snap) + 0.12 * sin(t * 0.9))
                tail(10 * sin(t * 0.25))
            }
            // Шип подаётся внутрь, как только с него сорвался кристалл
            BossPose.VOLLEY -> {
                spikes { i ->
                    val order = GEMS.indexOf(i)
                    val gone = if (order < 0) 0.0 else smooth(-0.5, 1.0, t - launch(order, hit)) * (1 - 0.6 * smooth(3.0, 9.0, t - launch(order, hit)))
                    1.35 * smooth(-2.0, 14.0, t) - 0.75 * gone
                }
                eye(1 + 0.25 * smooth(2.0, 10.0, t) + 0.5 * smooth(land - 12, land, t))
                tail(20 * sin(t * 0.4))
            }
            // Шипы вытянуты до предела и дрожат: сейчас его лучше не трогать
            BossPose.CHARGE -> {
                val out = smooth(0.0, hit, t)
                spikes { i -> 0.45 + 1.3 * out + 0.07 * sin(t * 1.7 + i * 2) * out }
                eye(1 - 0.35 * out + 0.05 * sin(t * 0.8))
                tail(8 * sin(t * 0.9))
            }
            // Поднимается со дна клубком и раскрывается
            BossPose.EMERGE -> {
                val open = smooth(70.0, 82.0, t)
                spikes { Mth.lerp(open, 0.4, 1.0 + 0.45 * (1 - smooth(hit, end - 12, t))) }
                eye(0.15 + 0.85 * smooth(44.0, 60.0, t) + 0.6 * open * (1 - smooth(hit, end - 12, t)))
                tail(30 * sin(t * 0.35) * (1 - open))
            }
            // Моргает всё дольше, потом глаз остаётся закрытым. Шип дрожит, вылезает и отваливается: дальше его рисует GuardianFinale
            BossPose.SINK -> {
                spikes { i ->
                    val left = GuardianFinale.falls(i) - t
                    0.95 - 0.2 * smooth(6.0, 30.0, t) + 0.35 * (1 - smooth(0.0, 6.0, left)) + (if (left < 7) 0.05 * sin(t * 4 + i) else 0.0)
                }
                for (i in 0 until 12) if (t >= GuardianFinale.falls(i)) head.getChild("spike$i").let { it.xScale = 0f; it.yScale = 0f; it.zScale = 0f }
                val open = open(t)
                eye(1 + 0.35 * smooth(0.0, 5.0, t) * (1 - smooth(20.0, 37.0, t)))
                val tall = eye.yScale
                eye.yScale = (tall * open).toFloat()
                eye.y += 16 * (tall - eye.yScale)
                tail(22 * sin(t * 0.2) * (1 - smooth(30.0, 60.0, t)))
            }
            else -> Unit
        }
    }
}
