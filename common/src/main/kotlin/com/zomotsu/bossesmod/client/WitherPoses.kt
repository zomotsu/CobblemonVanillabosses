package com.zomotsu.bossesmod.client

import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.battle.BossPose
import com.zomotsu.bossesmod.battle.MoveStyle
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.client.model.geom.ModelPart
import net.minecraft.util.Mth
import kotlin.math.exp
import kotlin.math.sin

/** Движения костей Иссушителя: три головы, плечи, рёбра и хвост позвоночника. Наклон всего тела — в BossAnimations. */
object WitherPoses {

    private val PARTS = listOf("shoulders", "ribcage", "tail", "center_head", "right_head", "left_head")

    fun fits(root: ModelPart) = PARTS.all(root::hasChild)

    /** Тик удара по цели. */
    fun land(pose: BossPose): Double = pose.hitTick + when (pose) {
        BossPose.VORTEX -> MoveStyle.HOLE
        BossPose.SPIT -> MoveStyle.SKULL
        BossPose.UPROOT -> MoveStyle.ROOTS
        BossPose.WEAVE -> MoveStyle.SPHERE
        else -> MoveStyle.CROWN
    }.landAfter(0.0).toDouble()

    private fun rad(degrees: Double) = (degrees * Mth.DEG_TO_RAD).toFloat()

    /**
     * Голова отворачивается от своих дел к позе атаки. [down] — вниз, [inward] — к середине (у средней не нужно),
     * [ahead] и [up] — сдвиг в пикселях модели.
     */
    private fun head(part: ModelPart, hand: Int, weight: Double, down: Double, inward: Double = 0.0, ahead: Double = 0.0, up: Double = 0.0, tilt: Double = 0.0) {
        val w = weight.coerceIn(0.0, 1.0).toFloat()
        part.xRot = Mth.lerp(w, part.xRot, 0f) + rad(down)
        part.yRot = Mth.lerp(w, Mth.wrapDegrees(part.yRot * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD, 0f) + rad(inward * hand)
        part.zRot += rad(tilt * hand)
        part.z -= ahead.toFloat()
        part.y -= up.toFloat()
    }

    fun apply(root: ModelPart, pose: BossPose?, t: Double) {
        val shoulders = root.getChild("shoulders")
        val ribs = root.getChild("ribcage")
        val tail = root.getChild("tail")
        val middle = root.getChild("center_head")
        // Правая голова смотрит внутрь при повороте влево, левая — вправо
        val sides = listOf(root.getChild("right_head") to -1, root.getChild("left_head") to 1)
        // Игра не возвращает на место то, чего сама не двигает
        shoulders.resetPose()
        for (part in listOf(middle, sides[0].first, sides[1].first)) {
            val home = part.initialPose
            part.setPos(home.x, home.y, home.z)
            part.zRot = 0f
        }
        for (part in listOf(ribs, tail)) { part.yRot = 0f; part.zRot = 0f }
        if (pose == null) return
        val hit = pose.hitTick.toDouble()
        val end = pose.length.toDouble()
        val land = land(pose)
        when (pose) {
            BossPose.VORTEX -> {
                // Собрал, выбросил и держит, снова вдохнул в тишине и взорвал
                val gather = smooth(0.0, hit - 8, t) * (1 - smooth(hit - 2, hit, t)) + smooth(land - 14, land - 5, t) * (1 - smooth(land - 2, land, t))
                val burst = smooth(hit - 2, hit + 1, t) * (1 - smooth(land - 14, land - 5, t)) + smooth(land - 2, land, t) * (1 - smooth(land + 12, end, t))
                head(middle, 0, gather + burst, 14 * gather - 12 * burst, ahead = -1.5 * gather + 3 * burst, up = 1.5 * gather)
                for ((part, hand) in sides) head(part, hand, gather + burst, 4 * gather - 8 * burst, 46 * gather - 24 * burst, 3 * gather + burst, tilt = 14 * gather - 16 * burst)
                tail.xRot += rad(34 * gather - 40 * burst)
                ribs.xRot += rad(6 * gather - 8 * burst)
            }
            BossPose.SPIT -> {
                val back = smooth(0.0, hit - 6, t) * (1 - smooth(hit - 4, hit, t))
                val spit = smooth(hit - 4, hit, t) * (1 - smooth(land + 8, end, t))
                // Иссушитель жуёт вместе со своим черепом
                val chew = smooth(hit + SkullShape.FLIGHT, hit + SkullShape.FLIGHT + 4, t) * (1 - smooth(land, land + 4, t)) * 9 * sin(t * 1.7) + 26 * smooth(land - 7, land - 2, t) * (1 - smooth(land - 2, land + 1, t))
                head(middle, 0, back + spit, -34 * back + 6 * spit - chew, ahead = -3 * back + 5 * spit, up = 1.5 * back)
                for ((part, hand) in sides) head(part, hand, back + spit, -26 * back - 6 * spit - chew * 0.6, 34 * back - 12 * spit, -spit, tilt = -10 * back + 12 * spit)
                tail.xRot += rad(30 * back - 52 * spit)
            }
            BossPose.UPROOT -> {
                val dig = smooth(0.0, 9.0, t) * (1 - smooth(11.0, 18.0, t))
                val pull = smooth(11.0, 18.0, t) * (1 - smooth(land - 7, land - 1, t))
                val slam = smooth(land - 7, land - 1, t) * (1 - smooth(land + 10, end, t))
                val all = dig + pull + slam
                head(middle, 0, all, 40 * dig - 42 * pull + 14 * slam, ahead = 2 * dig - pull + 3 * slam, up = -1.5 * dig + 1.5 * pull)
                // Боковые головы смотрят каждая на свой корень
                for ((part, hand) in sides) head(part, hand, all, 52 * dig - 30 * pull + 16 * slam, -26 * dig - 34 * pull + 16 * slam, 2 * dig + slam, tilt = 12 * dig - 20 * pull)
                tail.xRot += rad(-44 * dig + 38 * pull - 48 * slam)
                ribs.xRot += rad(-8 * dig + 8 * pull)
            }
            BossPose.WEAVE -> {
                val fold = smooth(0.0, 9.0, t) * (1 - smooth(hit - 3, hit, t))
                val open = smooth(hit - 3, hit + 1, t) * (1 - smooth(land + 8, end, t))
                head(middle, 0, fold + open, 58 * fold - 26 * open, ahead = 4 * fold, up = 1.5 * open)
                for ((part, hand) in sides) head(part, hand, fold + open, 40 * fold - 18 * open, 50 * fold - 34 * open, 3 * fold, tilt = 16 * fold - 22 * open)
                tail.xRot += rad(-34 * fold + 30 * open)
                ribs.xRot += rad(10 * fold - 10 * open)
            }
            BossPose.CROWN -> {
                val rise = smooth(4.0, 22.0, t) * (1 - smooth(hit - 3, hit, t))
                val rule = smooth(hit - 3, hit, t) * (1 - smooth(end - 12, end, t))
                head(middle, 0, rise + rule, -44 * rise + 12 * rule, up = 2 * rise + rule)
                for ((part, hand) in sides) head(part, hand, rise + rule, -38 * rise + 8 * rule, 24 * rise - 26 * rule, up = 1.5 * rise + 2 * rule, tilt = -14 * rise + 12 * rule)
                tail.xRot += rad(20 * rise - 14 * rule)
            }
            // Боковые головы сходятся к средней и дрожат: между ними копится удар
            BossPose.CHARGE -> {
                val gather = smooth(0.0, hit, t)
                val pant = sin(t * 0.55)
                head(middle, 0, gather, 16.0 + 4 * pant, ahead = -1.5, up = 1.5)
                for ((part, hand) in sides) head(part, hand, gather, 6.0 + 5 * pant, 48.0 + 3 * sin(t * 1.9), 3.0, tilt = 16.0)
                tail.xRot += rad(gather * (30 + 5 * pant))
                ribs.xRot += rad(7 * gather)
            }
            // Выходит из песка душ с опущенными головами и вскидывает их
            BossPose.EMERGE -> {
                val low = 1 - smooth(50.0, 74.0, t)
                val cry = smooth(hit - 22, hit - 14, t) * (1 - smooth(end - 14, end, t))
                head(middle, 0, low + cry, 46 * low - 34 * cry)
                for ((part, hand) in sides) head(part, hand, low + cry, 40 * low - 24 * cry, 20 * low - 30 * cry, tilt = -14 * cry)
                tail.xRot += rad(-24 * low + 22 * cry)
            }
            // Головы задираются и по одной падают без сил; потом свет изнутри запрокидывает все три
            BossPose.EXTINGUISH -> {
                val arch = smooth(hit - 2, hit + 5, t)
                var sag = 0.0
                for ((i, part) in listOf(sides[0].first, sides[1].first, middle).withIndex()) {
                    val last = BossFinale.HEADS[i].toDouble()
                    val hand = if (i == 2) 0 else sides[i].second
                    val strain = smooth(last - 9, last - 2, t) * (1 - smooth(last - 1, last + 2, t))
                    val drop = smooth(last - 1, last + 5, t)
                    val dead = drop * (1 - arch)
                    sag += drop / 3
                    // Упала и качнулась
                    val swing = 9 * exp(-(t - last - 5).coerceAtLeast(0.0) / 5) * sin((t - last) * 0.8) * dead
                    head(part, hand, strain + drop, -34 * strain + 52 * dead + swing - 38 * arch + 3 * arch * sin(t * 2.9 + i),
                        12 * dead - 26 * arch, dead, -2.5 * dead + 1.5 * arch, 20 * dead - 14 * arch)
                }
                tail.xRot += rad(-16 * sag * (1 - arch) + 34 * arch + 4 * arch * sin(t * 2.2))
                ribs.xRot += rad(-6 * sag * (1 - arch) + 8 * arch)
            }
            else -> Unit
        }
    }
}
