package com.zomotsu.bossesmod.client

import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.battle.BossPose
import com.zomotsu.bossesmod.battle.MoveStyle
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.client.model.geom.ModelPart
import net.minecraft.util.Mth
import kotlin.math.sin

/** Движения костей Вардена в его атаках. Кладутся поверх позы покоя, поэтому начинаются и кончаются плавно. */
object WardenPoses {

    private fun rad(degrees: Double) = (degrees * Mth.DEG_TO_RAD).toFloat()

    /** Тик удара по цели. */
    fun land(pose: BossPose): Double = pose.hitTick + when (pose) {
        BossPose.SONIC -> MoveStyle.SONIC
        BossPose.POUND -> MoveStyle.FISSURE
        BossPose.CLAMP -> MoveStyle.RIBS
        else -> MoveStyle.HEART
    }.landAfter(0.0).toDouble()

    /** Удары сердца: три кулаком в грудь и последний, на [hit]. */
    fun beats(hit: Int) = intArrayOf(hit - 34, hit - 22, hit - 10, hit)

    /** Толчок с вершиной в [at]. */
    private fun bump(at: Double, t: Double) = smooth(at - 4, at, t) * (1 - smooth(at, at + 5, t))

    /** Ведёт руку к углам, заданным для правой; левая повторяет их зеркально. [weight] 0 — рука живёт своей позой. */
    private fun arm(part: ModelPart, right: Boolean, weight: Double, x: Double, out: Double, away: Double) {
        val w = weight.toFloat()
        val hand = if (right) 1 else -1
        part.xRot = Mth.lerp(w, part.xRot, rad(x))
        part.yRot = Mth.lerp(w, part.yRot, rad(out * hand))
        part.zRot = Mth.lerp(w, part.zRot, rad(away * hand))
    }

    fun apply(root: ModelPart, pose: BossPose, t: Double) {
        val bone = root.getChild("bone")
        val body = bone.getChild("body")
        if (!body.hasChild("head") || !body.hasChild("right_arm") || !body.hasChild("left_arm")) return
        val head = body.getChild("head")
        val right = body.getChild("right_arm")
        val left = body.getChild("left_arm")
        val hit = pose.hitTick.toDouble()
        val end = pose.length.toDouble()
        val land = land(pose)
        when (pose) {
            // Заносит обе руки над головой и вбивает кулаки в землю, потом ещё раз
            BossPose.POUND -> {
                val raise = smooth(0.0, hit - 7, t) * (1 - smooth(hit - 4, hit, t)) + smooth(land - 24, land - 10, t) * (1 - smooth(land - 4, land, t))
                val slam = smooth(hit - 4, hit, t) * (1 - smooth(land - 24, land - 10, t)) + smooth(land - 4, land, t) * (1 - smooth(land + 14, end, t))
                body.xRot += rad(-22 * raise + 50 * slam)
                body.y += (3 * slam).toFloat()
                head.xRot += rad(-15 * raise - 32 * slam)
                for (part in listOf(right, left)) arm(part, part === right, (raise + slam).coerceAtMost(1.0), (-168 * raise - 68 * slam) / (raise + slam).coerceAtLeast(0.01), 0.0, 10 * raise)
            }
            // Руки повторяют рёбра у цели: сжимают, распахиваются и смыкаются
            BossPose.CLAMP -> {
                val open = smooth(3.0, hit - 4, t) * (1 - smooth(land + 14, end, t))
                val squeeze = smooth(hit + 8, hit + 18, t) * (1 - smooth(land - 15, land - 6, t))
                val wide = smooth(land - 15, land - 6, t)
                val close = smooth(land - 3, land, t)
                body.xRot += rad(open * ((-14 - 10 * wide + 16 * squeeze) * (1 - close) + 26 * close))
                head.xRot += rad(open * (-18 * (1 - close) + 14 * close))
                for (part in listOf(right, left)) arm(part, part === right, open, -84.0, Mth.lerp(close, 54.0 + 18 * wide - 44 * squeeze + 2.5 * squeeze * sin(t * 1.4), -24.0), 0.0)
            }
            // Бьёт себя в грудь правой, левой, правой и распахивается с рёвом
            BossPose.HEART -> {
                val ready = smooth(0.0, 9.0, t) * (1 - smooth(hit + 18, end, t))
                val flare = smooth(hit - 4, hit, t) * (1 - smooth(hit + 17, end - 2, t))
                body.xRot += rad(18 * ready * (1 - flare) - 24 * flare)
                head.xRot += rad(20 * ready * (1 - flare) - 38 * flare)
                for (part in listOf(right, left)) {
                    val beat = if (part === right) bump(hit - 34, t) + bump(hit - 10, t) else bump(hit - 22, t)
                    arm(
                        part, part === right, ready, Mth.lerp(flare, -78.0 + 14 * beat, -35.0),
                        Mth.lerp(flare, Mth.lerp(beat, 20.0, -52.0), 0.0), 72 * flare
                    )
                }
            }
            // Падает на колени, хватается за грудь, а когда сердце вырывается, выгибается и повисает за ним
            BossPose.PERISH -> {
                val down = smooth(BossFinale.KNEEL - 9.0, BossFinale.KNEEL.toDouble(), t)
                val clutch = smooth(26.0, 36.0, t) * (1 - smooth(hit - 5, hit, t))
                val arch = smooth(hit - 5, hit, t)
                val limp = smooth(hit + 6, hit + 18, t)
                var throb = 0.0
                for (beat in BossFinale.BEATS) throb += bump(beat.toDouble(), t)
                bone.y += (9.5 * down).toFloat()
                for ((name, hand) in listOf("right_leg" to 1, "left_leg" to -1)) if (bone.hasChild(name)) {
                    val leg = bone.getChild(name)
                    leg.xRot = Mth.lerp(down.toFloat(), leg.xRot, rad(74.0 - 30 * arch + 6 * hand * limp))
                    leg.zRot += rad(5.0 * hand * down)
                }
                body.xRot += rad(-16 * smooth(0.0, 4.0, t) * (1 - down) + 30 * down * (1 - arch) - 7 * throb * (1 - arch) - 34 * arch)
                head.xRot += rad(-20 * smooth(0.0, 4.0, t) * (1 - down) + 26 * down * (1 - arch) - 10 * throb * (1 - arch) - 40 * arch + 14 * limp)
                head.zRot += rad(8 * sin(t * 0.9) * clutch)
                // Правая держится за грудь, левая упирается в землю
                arm(right, true, smooth(6.0, 16.0, t), Mth.lerp(arch, Mth.lerp(clutch, -14.0, -72.0), 18.0), Mth.lerp(clutch, 0.0, -42.0), 8 + 78 * arch - 22 * limp)
                arm(left, false, smooth(6.0, 16.0, t), Mth.lerp(arch, Mth.lerp(down, -14.0, -46.0), 18.0), 6 * down * (1 - arch), 14 + 72 * arch - 22 * limp)
            }
            // Грудь вперёд, руки назад: копит звуковой удар
            BossPose.CHARGE -> {
                val open = smooth(0.0, hit, t)
                body.xRot += rad(-15 * open + 2.5 * open * sin(t * 0.55))
                head.xRot += rad(-24 * open)
                for (part in listOf(right, left)) arm(part, part === right, open, 34.0 + 4 * sin(t * 0.55), -10.0, 46.0)
            }
            else -> Unit
        }
    }
}
