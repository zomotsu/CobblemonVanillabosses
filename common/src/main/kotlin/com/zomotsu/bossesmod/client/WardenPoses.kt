package com.zomotsu.bossesmod.client

import com.zomotsu.bossesmod.battle.BossPose
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.client.model.geom.ModelPart
import net.minecraft.util.Mth

/** Движения костей Вардена в его атаках. Кладутся поверх позы покоя, поэтому начинаются и кончаются плавно. */
object WardenPoses {

    private fun rad(degrees: Double) = (degrees * Mth.DEG_TO_RAD).toFloat()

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
        when (pose) {
            // Заносит обе руки над головой и вбивает кулаки в землю
            BossPose.POUND -> {
                val raise = smooth(0.0, hit - 7, t) * (1 - smooth(hit - 4, hit, t))
                val slam = smooth(hit - 4, hit, t) * (1 - smooth(hit + 14, end, t))
                body.xRot += rad(-22 * raise + 50 * slam)
                body.y += (3 * slam).toFloat()
                head.xRot += rad(-15 * raise - 32 * slam)
                for (part in listOf(right, left)) arm(part, part === right, (raise + slam).coerceAtMost(1.0), (-168 * raise - 68 * slam) / (raise + slam).coerceAtLeast(0.01), 0.0, 10 * raise)
            }
            // Разводит руки, как раскрытую пасть, и смыкает их вместе с рёбрами у цели
            BossPose.CLAMP -> {
                val open = smooth(3.0, hit - 11, t) * (1 - smooth(hit + 13, end, t))
                val wide = smooth(hit - 7, hit - 3, t)
                val close = smooth(hit - 3, hit, t)
                body.xRot += rad(open * (-14 * (1 - close) + 26 * close))
                head.xRot += rad(open * (-18 * (1 - close) + 14 * close))
                for (part in listOf(right, left)) arm(part, part === right, open, -84.0, Mth.lerp(close, 54.0 + 14 * wide, -24.0), 0.0)
            }
            // Бьёт себя в грудь правой, потом левой, и распахивается с рёвом
            BossPose.HEART -> {
                val ready = smooth(0.0, 7.0, t) * (1 - smooth(hit + 11, end, t))
                val flare = smooth(hit - 4, hit, t) * (1 - smooth(hit + 10, end - 2, t))
                body.xRot += rad(18 * ready * (1 - flare) - 24 * flare)
                head.xRot += rad(20 * ready * (1 - flare) - 38 * flare)
                for (part in listOf(right, left)) {
                    val beat = bump(if (part === right) hit - 16 else hit - 8, t)
                    arm(
                        part, part === right, ready, Mth.lerp(flare, -78.0 + 14 * beat, -35.0),
                        Mth.lerp(flare, Mth.lerp(beat, 20.0, -52.0), 0.0), 72 * flare
                    )
                }
            }
            else -> Unit
        }
    }
}
