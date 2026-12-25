package com.zomotsu.bossesmod.client

import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.battle.BossPose
import com.zomotsu.bossesmod.battle.DragonScene
import com.zomotsu.bossesmod.client.SolidEffects.HORN
import com.zomotsu.bossesmod.client.SolidEffects.PINK
import com.zomotsu.bossesmod.client.SolidEffects.PULSE
import com.zomotsu.bossesmod.client.SolidEffects.Pen
import com.zomotsu.bossesmod.client.SolidEffects.RIM
import com.zomotsu.bossesmod.client.SolidEffects.SCALE
import com.zomotsu.bossesmod.client.SolidEffects.Shape
import com.zomotsu.bossesmod.client.SolidEffects.Sheet
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.Display
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Гибель Эндер Дракона. Он срывается вниз, последним рывком взмывает к луне, и его прошивает свет. На
 * [BossFinale.DRAGON_END] от него остаётся созвездие: звёзды стоят там, где были крылья, шея и хвост, потом уходят в небо,
 * а часть падает к игроку. Луну за ним раскалывает [DragonScene.shatter].
 */
class DragonFinale(boss: LivingEntity) : Shape(boss, BossFinale.DRAGON_END + 104, Sheet.DRAGON) {
    override val outlives get() = true

    private val up = Vec3(0.0, 1.0, 0.0)
    private val phase = boss.random.nextDouble() * 2 * PI
    private val hit = BossPose.SHATTER.hitTick.toDouble()
    private val last = BossFinale.DRAGON_END.toDouble()
    private val base = boss.position()
    private val viewer = Minecraft.getInstance().player?.position() ?: base.add(0.0, 0.0, 20.0)
    /** К игроку и вбок. */
    private val front = viewer.subtract(base).multiply(1.0, 0.0, 1.0).let { if (it.length() < 0.5) Vec3(0.0, 0.0, 1.0) else it.normalize() }
    private val side = Vec3(-front.z, 0.0, front.x)
    /** Бой идёт на островке: за Драконом висит луна. */
    private val staged = !boss.level().getEntitiesOfClass(Display.BlockDisplay::class.java, boss.boundingBox.inflate(34.0)).isEmpty()

    init {
        // Под землю он не проваливается
        val level = boss.level()
        drop = (1..DEPTH.toInt()).firstOrNull { !level.getBlockState(boss.blockPosition().below(it)).getCollisionShape(level, boss.blockPosition().below(it)).isEmpty }
            ?.let { it - 1.0 } ?: DEPTH
    }

    /** Середина тела. */
    fun center(t: Double): Vec3 = base.add(front.scale(forward(t))).add(0.0, 3.6 + lift(t), 0.0)

    private val heart = center(last)
    private val head = Math.toRadians(-pitch(last)).let { front.scale(cos(it)).add(up.scale(sin(it))) }
    private val back = Math.toRadians(-pitch(last)).let { up.scale(cos(it)).subtract(front.scale(sin(it))) }

    /** Место звезды на теле: вдоль хребта, вбок и над спиной. */
    private fun place(along: Double, wide: Double, high: Double) = heart.add(head.scale(along)).add(side.scale(wide)).add(back.scale(high))

    private val stars: List<Vec3>
    private val lines: List<Pair<Int, Int>>

    init {
        val points = ArrayList<Vec3>()
        val links = ArrayList<Pair<Int, Int>>()
        fun star(along: Double, wide: Double, high: Double, from: Int?): Int {
            points.add(place(along, wide, high))
            if (from != null) links.add(from to points.size - 1)
            return points.size - 1
        }
        val chest = star(1.2, 0.0, 0.0, null)
        var neck = chest
        for ((along, high) in listOf(2.8 to 0.7, 4.2 to 0.9, 5.4 to 0.5)) neck = star(along, 0.0, high, neck)
        // Голова: рога и морда
        for (hand in intArrayOf(-1, 1)) {
            val horn = star(5.9, 0.75 * hand, 1.1, neck)
            links.add(horn to star(7.6, 0.4 * hand, 0.0, null))
        }
        links.add(points.size - 1 to points.size - 3)
        var tail = star(-1.6, 0.0, 0.0, chest)
        val hips = tail
        for (i in 1..6) tail = star(-1.6 - i * 1.35, 0.9 * sin(i * 0.9), -0.35 * i, tail)
        for (hand in intArrayOf(-1, 1)) {
            val elbow = star(1.9, 4.0 * hand, 1.6, chest)
            val tip = star(0.6, 8.4 * hand, 2.6, elbow)
            var web = hips
            for ((along, wide) in listOf(-2.3 to 2.9, -2.9 to 5.2, -1.9 to 7.2)) {
                val finger = star(along, wide * hand, 0.8 + wide * 0.16, elbow)
                links.add(web to finger)
                web = finger
            }
            links.add(web to tip)
        }
        stars = points
        lines = links
    }

    /** Созвездие чуть раздаётся от взрыва, а потом уходит вверх. */
    private fun drift(at: Vec3, age: Double, i: Int): Vec3 {
        val away = at.subtract(heart)
        val leave = smooth(54.0, 104.0, age)
        return heart.add(away.scale(0.75 + 0.35 * (1 - Math.pow(1 - (age / 9).coerceIn(0.0, 1.0), 3.0)) + 0.5 * leave))
            .add(0.0, 9 * leave * leave * (0.7 + 0.6 * seed(i)) + 0.12 * sin(age * 0.12 + i), 0.0)
    }

    private fun star(pen: Pen, at: Vec3, size: Double, t: Double, i: Int) {
        if (size < 0.04) return
        val beam = size * (1 + 0.25 * sin(t * 0.45 + i * 1.9))
        pen.lightAt(at)
        // Четырёхлучевая звезда лицом к игроку
        pen.gem(at, up, beam * 2.3, size * 0.4, PI / 4, PULSE)
        pen.gem(at, side, beam * 1.7, size * 0.4, PI / 4, PULSE)
    }

    override fun draw(pen: Pen, t: Double, partial: Float) {
        if (staged) crack(pen, t)
        if (t < last) {
            wake(pen, t)
            if (t > hit) {
                val swell = smooth(hit, last, t)
                rays(pen, center(t), 2.0 + 7.0 * swell, 11, phase + t * 0.03, PULSE, 0.12 + 0.12 * swell)
            }
            return
        }
        val age = t - last
        burst(pen, age, t)
        val shown = smooth(0.0, 3.0, age) * (1 - smooth(78.0, 102.0, age))
        val places = stars.mapIndexed { i, at -> drift(at, age, i) }
        for ((i, at) in places.withIndex()) star(pen, at, (if (i % 3 == 0) 0.62 else 0.46) * shown * (1 + 1.2 * (1 - smooth(0.0, 8.0, age))), t, i)
        // Линии созвездия протягиваются от груди к кончикам
        for ((k, line) in lines.withIndex()) {
            val from = places[line.first]
            val to = places[line.second]
            val born = 3.0 + stars[line.first].distanceTo(heart) * 0.9
            val drawn = smooth(born, born + 5, age)
            val width = 0.13 * (1 - smooth(48.0, 64.0, age))
            if (drawn < 0.02 || width < 0.01) continue
            pen.lightAt(from)
            pen.bar(from, from.lerp(to, drawn), front, width, width, k * 0.13f, RIM)
            // Мелкие звёзды вдоль линии
            for (j in 0..1) {
                val s = 0.25 + 0.5 * seed(k * 2 + j)
                if (drawn < s) continue
                star(pen, from.lerp(to, s).add(back.scale(0.5 * (seed(k + j, 23) - 0.5))), 0.2 * shown * (1 - smooth(50.0, 74.0, age)), t, k + j * 7)
            }
        }
        for (i in 0 until FALLING) falling(pen, i, age, t)
    }

    /** Трещина по луне: растёт из середины, пока Дракон ещё держится, и вспыхивает, когда та раскалывается. */
    private fun crack(pen: Pen, t: Double) {
        val grown = smooth(hit + 4, last - 2, t)
        val gone = smooth(last + 1, last + 13, t)
        if (grown <= 0 || gone >= 1) return
        val moon = base.subtract(front.scale(DragonScene.MOON_BEHIND - 0.6)).add(0.0, DragonScene.MOON_UP - DragonScene.DRAGON_ABOVE + DragonScene.CELL / 2, 0.0)
        val wide = (0.12 + 0.3 * grown + 2.0 * smooth(last - 1, last + 3, t)) * (1 - gone)
        val rows = DragonScene.MOON_ROWS
        fun knot(row: Int): Vec3 = moon.add(side.scale(DragonScene.seam(row) * DragonScene.CELL)).add(0.0, (row - 0.5) * DragonScene.CELL, 0.0)
        for (row in -rows..rows) {
            val shown = smooth(0.0, 0.25, grown * 1.25 - Math.abs(row) / rows.toDouble())
            if (shown < 0.05) continue
            pen.lightAt(moon)
            pen.bar(knot(row), knot(row + 1), front, wide * shown, 0.1, row * 0.17f, PULSE)
        }
    }

    /** Рывок вверх: за телом остаются закрученные ленты света. */
    private fun wake(pen: Pen, t: Double) {
        val head = smooth(DASH, hit, t)
        val tail = smooth(DASH + 7, hit + 16, t)
        if (head <= tail || head <= 0) return
        val low = center(DASH)
        val high = center(hit)
        for (k in 0 until 4) {
            fun out(s: Double): Vec3 {
                val angle = phase + k * PI / 2 + s * 5.5
                return side.scale(cos(angle)).add(front.scale(sin(angle)))
            }
            ribbon(pen, 24, tail, head, if (k % 2 == 0) 0.55 else 0.3, 0.14, if (k % 2 == 0) PULSE else PINK, ::out) { s ->
                low.lerp(high, s).add(out(s).scale(1.2 + 2.6 * (1 - s))).subtract(0.0, 1.5, 0.0)
            }
        }
    }

    private fun burst(pen: Pen, age: Double, t: Double) {
        if (age < 9) {
            rays(pen, heart, 13.0 * smooth(-1.0, 4.0, age) * (1 - smooth(5.0, 9.0, age)), 22, phase + t * 0.08, PULSE, 0.42)
        }
        if (age in 0.0..24.0) {
            val part = 1 - Math.pow(1 - age / 24, 3.0)
            val thin = 1 - age / 24
            wheel(pen, heart, front, 1.0 + 11.0 * part, 0.55 * thin, 0.14, phase, PULSE, 44)
            wheel(pen, heart, up.add(side.scale(0.35)).normalize(), 1.0 + 11.0 * part, 0.4 * thin, 0.12, -phase, RIM, 44)
            wheel(pen, heart, up.subtract(side.scale(0.5)).normalize(), 1.0 + 9.0 * part, 0.35 * thin, 0.12, phase, PINK, 36)
        }
        // Чешуя и рога сыплются в пустоту
        if (age < 46) for (i in 0 until 54) {
            val from = stars[i % stars.size]
            val out = from.subtract(heart).normalize().scale(0.25 + 0.3 * seed(i)).add(0.0, 0.12 + 0.32 * seed(i, 23), 0.0)
            val at = thrown(from, base.y - 60, out, age)
            chunk(pen, at, (0.22 + 0.3 * seed(i, 17)) * (1 - smooth(30.0, 46.0, age)), i + age * 0.22, if (i % 5 == 0) HORN else if (i % 7 == 0) PINK else SCALE)
        }
    }

    /** Звёзды, которые падают на островок. */
    private fun falling(pen: Pen, i: Int, age: Double, t: Double) {
        val born = 7.0 + 34 * seed(i, 29)
        val s = (age - born) / 19
        if (s <= 0 || s >= 1.35) return
        val from = stars[i * 5 % stars.size]
        val angle = i * 2.4 + phase
        val spot = viewer.add(front.scale(-8.0)).add(Vec3(cos(angle), 0.0, sin(angle)).scale(1.0 + 3.4 * seed(i, 41))).add(0.0, 0.25, 0.0)
        fun road(q: Double) = curve(from, from.lerp(spot, 0.45).add(0.0, 5.0 + 3 * seed(i), 0.0), spot, q.coerceIn(0.0, 1.0).let { it * it * (2 - it) })
        val fade = (1 - smooth(1.0, 1.35, s)) * clear(road(s), 3.0)
        star(pen, road(s), 0.34 * smooth(0.0, 0.2, s) * fade, t, i)
        if (s < 1.2) ribbon(pen, 10, (s - 0.22).coerceIn(0.0, 1.0), s.coerceAtMost(1.0), 0.1 * fade, 0.05, RIM, { up }) { q -> road(q) }
    }

    companion object {
        private const val DEPTH = 10.0
        private const val FALLING = 22
        /** Рывок вверх. */
        const val DASH = 38.0

        /** Насколько глубоко он падает, прежде чем взмыть. */
        private var drop = DEPTH

        fun lift(t: Double): Double = -drop * smooth(5.0, 26.0, t).let { it * it } * (1 - smooth(DASH, 55.0, t)) + 3.2 * smooth(DASH + 3, 57.0, t) + 0.8 * smooth(56.0, 92.0, t)

        fun forward(t: Double): Double = -1.6 * smooth(0.0, 4.0, t) - 1.4 * smooth(DASH, 56.0, t)

        /** Вниз — плюс. */
        fun pitch(t: Double): Double = 38 * smooth(4.0, 20.0, t) * (1 - smooth(29.0, DASH, t)) - 74 * smooth(31.0, DASH + 3, t) + 22 * smooth(52.0, 62.0, t)
    }
}
