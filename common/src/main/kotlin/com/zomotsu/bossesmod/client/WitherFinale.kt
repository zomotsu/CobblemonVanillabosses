package com.zomotsu.bossesmod.client

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.battle.BossPose
import com.zomotsu.bossesmod.client.SolidEffects.CHARRED
import com.zomotsu.bossesmod.client.SolidEffects.DIRE
import com.zomotsu.bossesmod.client.SolidEffects.VOID
import com.zomotsu.bossesmod.client.SolidEffects.Pen
import com.zomotsu.bossesmod.client.SolidEffects.SAND
import com.zomotsu.bossesmod.client.SolidEffects.SOUL
import com.zomotsu.bossesmod.client.SolidEffects.SPIKE
import com.zomotsu.bossesmod.client.SolidEffects.Shape
import com.zomotsu.bossesmod.client.SolidEffects.Sheet
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.client.renderer.LevelRenderer
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.core.BlockPos
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Гибель Иссушителя. Из каждой погасшей головы уходит в небо душа; потом из трещин бьёт свет, он стягивает к телу пепел и
 * кости, и на [BossFinale.WITHER_END] разрывает его. Блоки мира целы: на землю падают осколки и три пустых черепа.
 */
class WitherFinale(boss: LivingEntity) : Shape(boss, BossFinale.WITHER_END + 56, Sheet.WITHER) {
    override val outlives get() = true

    private val up = Vec3(0.0, 1.0, 0.0)
    private val phase = boss.random.nextDouble() * 2 * PI
    private val hit = BossPose.EXTINGUISH.hitTick.toDouble()
    private val last = BossFinale.WITHER_END.toDouble()
    private val floor = ground(boss.position(), boss)
    private val stain = Stain(floor, 5.6, 110, phase, hit, end.toDouble(), SAND)
    private var chest = boss.position().add(0.0, 2.2, 0.0)
    /** Пасти: правая, левая, средняя — в том порядке, в каком гаснут. */
    private var mouths = listOf(chest, chest, chest)
    private var ways = listOf(up, up, up)

    override fun draw(pen: Pen, t: Double, partial: Float) {
        if (t < last) {
            chest = BossBones.chest(boss).at
            val heads = BossBones.heads(boss).let { listOf(it[1], it[2], it[0]) }
            mouths = heads.map { it.at }
            ways = heads.map { it.way }
        }
        for (i in 0..2) soul(pen, mouths[i], i, t - BossFinale.HEADS[i])
        stain.draw(pen, t)
        if (t in hit..last) {
            val pull = smooth(hit, last - 2, t)
            pen.tint = VIOLET
            rays(pen, chest, 0.6 + 2.6 * pull, 9, phase + t * 0.05, DIRE, 0.09 + 0.05 * pull)
            // Из запрокинутых пастей свет бьёт в небо
            for ((i, mouth) in mouths.withIndex()) beam(pen, mouth, ways[i], t, pull)
            pen.tint = -1
            gather(pen, t, pull)
        }
        val blast = t - last
        if (blast < 0) return
        // Тьма вырывается шаром, его тут же прошивает свет, и он лопается
        pen.tint = VIOLET
        if (blast < 8) {
            val size = 2.7 * smooth(-1.0, 4.0, blast) * (1 - smooth(5.5, 8.0, blast))
            pen.lightAt(chest)
            pen.ball(chest, size, t * 0.3, VOID)
            rays(pen, chest, size * 1.9, 15, phase + t * 0.1, DIRE, 0.22)
        }
        pillar(pen, floor, blast - 2, DIRE, 1.2, 17.0, 20.0)
        pen.tint = -1
        for (k in 0 until 8) {
            val angle = phase + k * PI / 4
            pillar(pen, floor.add(sin(angle) * 3.4, 0.0, cos(angle) * 3.4), blast - 4 - k % 2 * 3, SOUL, 0.24, 7.0, 14.0)
        }
        debris(pen, floor, boss.bbHeight * 1.2, 62, 1.35, 0.26, blast - 2, phase) { if (it % 4 == 0) CHARRED else if (it % 4 == 1) SAND else SPIKE }
        if (blast in 1.0..18.0) {
            val part = 1 - Math.pow(1 - blast / 18, 2.0)
            pen.tint = VIOLET
            wheel(pen, floor.add(0.0, 0.3, 0.0), up, 1.2 + 10.0 * part, 0.2 * (1 - blast / 18), 0.12, phase, DIRE, 34)
            pen.tint = -1
            wheel(pen, chest, Vec3(0.35, 1.0, -0.2).normalize(), 1.0 + 6.0 * part, 0.3 * (1 - blast / 18), 0.1, phase, SOUL, 30)
        }
    }

    /** Луч из пасти: дрожит и к концу бьёт всё выше. */
    private fun beam(pen: Pen, mouth: Vec3, way: Vec3, t: Double, pull: Double) {
        val reach = 1.5 + 9 * pull
        val aim = way.add(0.0, 0.5, 0.0).normalize()
        val turn = Vec3(cos(t * 0.3), 0.0, sin(t * 0.3))
        pen.lightAt(mouth)
        for (i in 0 until 6) {
            val a = i / 6.0
            val width = (0.12 + 0.2 * pull) * (1 + 0.15 * sin(t * 2.5 + i)) * (1 - 0.75 * a)
            pen.bar(mouth.add(aim.scale(reach * a)), mouth.add(aim.scale(reach * (a + 1 / 6.0))), turn, width, width, i * 0.25f, DIRE)
        }
    }

    /** Душа вырывается из пасти и, закручиваясь, уходит вверх. */
    private fun soul(pen: Pen, mouth: Vec3, i: Int, age: Double) {
        if (age < 0 || age > 26) return
        val head = smooth(0.0, 17.0, age)
        val tail = smooth(6.0, 26.0, age)
        for (k in 0..1) {
            fun out(s: Double): Vec3 {
                val angle = phase + i * 2 + k * PI + s * 9 + age * 0.12
                return Vec3(cos(angle), 0.0, sin(angle))
            }
            ribbon(pen, 26, tail, head, if (k == 0) 0.42 else 0.24, 0.12, SOUL, ::out) { s ->
                mouth.add(0.0, 9.0 * s * s + 1.2 * s, 0.0).add(out(s).scale((0.15 + 0.75 * s) * smooth(0.0, 0.15, s)))
            }
        }
    }

    /** Пепел и кости срываются с пола и по спирали летят в грудь. */
    private fun gather(pen: Pen, t: Double, pull: Double) {
        for (i in 0 until 34) {
            val born = hit + 18 * seed(i)
            val s = ((t - born) / 13).coerceIn(0.0, 1.0)
            if (s <= 0 || s >= 1) continue
            val angle = phase + i * 2.4 + s * s * 5
            val away = (3.2 + 3.4 * seed(i, 23)) * (1 - s * s)
            val at = Vec3(boss.x + sin(angle) * away, floor.y + 0.2 + (chest.y - floor.y - 0.2) * Math.pow(s, 1.4), boss.z + cos(angle) * away)
            chunk(pen, at, (0.12 + 0.17 * seed(i, 17)) * smooth(0.0, 0.2, s) * (1 - 0.6 * s), i + t * 0.3, if (i % 3 == 0) SPIKE else if (i % 3 == 1) SAND else CHARRED)
        }
    }

    private companion object {
        /** Лиловый отсвет на белом. */
        val VIOLET = 0xFFDDB0FF.toInt()
    }

    override fun models(buffers: MultiBufferSource, stack: PoseStack, t: Double, partial: Float) {
        val age = t - last - 1
        if (age < 0) return
        val left = 1 - smooth(end - last - 14, end - last - 2, age)
        if (left < 0.03) return
        for ((i, from) in mouths.withIndex()) {
            val size = (if (i == 2) 2.0 else 1.6) * left
            val angle = phase + i * 2.1
            val push = 0.13 + 0.03 * i
            val lift = 0.34 + 0.05 * i
            val at = thrown(from, floor.y, Vec3(sin(angle) * push, lift, cos(angle) * push), age)
            val full = tumble(0, from, floor.y, lift, 1000.0)
            val turn = tumble(0, from, floor.y, lift, age) / full
            stack.pushPose()
            stack.translate(at.x, at.y + size * 0.25, at.z)
            stack.mulPose(Axis.YP.rotation((angle + 2.6 * turn).toFloat()))
            // На земле череп лежит, чуть завалившись
            stack.mulPose(Axis.XP.rotation((4 * PI * turn).toFloat()))
            stack.mulPose(Axis.ZP.rotation((0.35 * turn * (i - 1)).toFloat()))
            stack.scale(-size.toFloat(), -size.toFloat(), size.toFloat())
            stack.translate(0f, 0.25f, 0f)
            SkullShape.render(buffers, stack, LevelRenderer.getLightColor(boss.level(), BlockPos.containing(at.add(0.0, 0.5, 0.0))), 0xFFB8B4BC.toInt())
            stack.popPose()
        }
    }
}
