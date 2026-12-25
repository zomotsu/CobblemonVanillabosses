package com.zomotsu.bossesmod.client

import com.zomotsu.bossesmod.client.SolidEffects.BONE
import com.zomotsu.bossesmod.client.SolidEffects.CRACK
import com.zomotsu.bossesmod.client.SolidEffects.CREEP
import com.zomotsu.bossesmod.client.SolidEffects.Pen
import com.zomotsu.bossesmod.client.SolidEffects.STAIN
import com.zomotsu.bossesmod.client.SolidEffects.STONE
import com.zomotsu.bossesmod.client.SolidEffects.Shape
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

// Геометрия атак Вардена: скалк, глубинный сланец и рёбра, как у него самого

/** Земля под точкой, чуть выше плиток боевой сцены. Если земли рядом нет — высота самой точки. */
internal fun ground(at: Vec3, near: Entity): Vec3 {
    val hit = near.level().clip(ClipContext(at.add(0.0, 1.2, 0.0), at.add(0.0, -4.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, near))
    return Vec3(at.x, (if (hit.type == HitResult.Type.MISS) at.y else hit.location.y) + 0.05, at.z)
}

/** Пятно из плиток: расползается от середины и к [end] втягивается обратно. */
internal class Stain(val center: Vec3, val radius: Double, val count: Int, val phase: Double, val start: Double, val end: Double, val row: Int = STAIN) {
    fun draw(pen: Pen, t: Double) {
        for (i in 0 until count) {
            val far = Math.sqrt(i / count.toDouble()) * radius
            val angle = phase + i * 2.4
            val grown = smooth(start + far, start + far + 4.0, t) * (1 - smooth(end - 12.0 - far * 2, end - 2.0 - far * 2, t))
            if (grown < 0.03) continue
            val half = (0.42 - far * 0.1).coerceAtLeast(0.2) * grown
            val spot = center.add(sin(angle) * far, i * 0.002, cos(angle) * far)
            pen.lightAt(spot.add(0.0, 0.3, 0.0))
            pen.tile(spot, Vec3(0.0, 0.0, half), Vec3(half, 0.0, 0.0), if (row == STAIN) i * 0.25f else (i % 2) * 0.5f, 0.5f, row)
        }
    }
}

/** Ломаная по земле от [from] к [to]. */
private class Trail(near: Entity, from: Vec3, to: Vec3, step: Double, jitter: Double) {
    val points: List<Vec3>
    private val sides: List<Vec3>

    init {
        val way = to.subtract(from).multiply(1.0, 0.0, 1.0)
        val count = Math.ceil(way.length() / step).toInt().coerceIn(2, 40)
        val side = Vec3(way.z, 0.0, -way.x).normalize()
        val random = near.random
        points = (0..count).map { i ->
            val off = if (i == 0 || i == count) 0.0 else (if (i % 2 == 0) 1 else -1) * jitter * (0.4 + random.nextDouble() * 0.6)
            ground(from.lerp(to, i / count.toDouble()).add(side.scale(off)), near)
        }
        sides = points.indices.map { i ->
            val along = points[minOf(i + 1, count)].subtract(points[maxOf(i - 1, 0)])
            Vec3(along.z, 0.0, -along.x).normalize()
        }
    }

    val size get() = points.size - 1
    fun side(i: Int) = sides[i]

    /** Рисует до доли [head]; [width] — полуширина в точке. */
    fun draw(pen: Pen, head: Double, row: Int, width: (Int) -> Double) {
        val shown = head * size
        for (i in 0 until size) {
            if (i >= shown) return
            val part = (shown - i).coerceAtMost(1.0)
            val tip = if (part < 1) 0.05 else width(i + 1)
            pen.lightAt(points[i].add(0.0, 0.3, 0.0))
            pen.strip(points[i], sides[i].scale(width(i)), points[i].lerp(points[i + 1], part), sides[i + 1].scale(tip), i * 0.5f, row)
        }
    }

    fun at(part: Double): Vec3 {
        val place = part.coerceIn(0.0, 0.9999) * size
        return points[place.toInt()].lerp(points[place.toInt() + 1], place - place.toInt())
    }
}

/**
 * Звуковой удар Вардена. До [hit] на груди крутится воронка; потом три ленты спиралью тянутся к цели, на [land]
 * сжимаются на ней и рвутся, начиная от груди. Под целью остаётся пятно скалка.
 */
class SonicShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 28) {
    private val phase = boss.random.nextDouble() * 2 * PI
    private val stain by lazy { Stain(ground(target.position(), target), 1.7, 13, phase, land.toDouble(), end.toDouble()) }

    private fun goal(partial: Float): Vec3 = target.getPosition(partial).add(0.0, target.bbHeight / 2.0, 0.0)

    /** Сколько ленты уже оторвалось от груди. */
    fun torn(t: Double) = smooth(land + 3.0, land + 14.0, t)

    /** Изогнутая ось: выходит из груди туда, куда та смотрит, и проходит сквозь цель. */
    private inner class Axis(partial: Float) {
        val spot = BossBones.chest(boss)
        private val goal = goal(partial)
        private val far = goal.subtract(spot.at)
        val length = far.length().coerceAtLeast(0.5)
        val wrap = (maxOf(target.bbWidth, target.bbHeight) * 0.5 + 0.3).coerceIn(0.7, 2.2)
        private val end = goal.add(far.normalize().scale(wrap * 0.55))
        private val bend = spot.at.add(spot.way.scale(length * 0.4))

        fun at(s: Double): Vec3 {
            val r = 1 - s
            return spot.at.scale(r * r).add(bend.scale(2 * r * s)).add(end.scale(s * s))
        }

        fun way(s: Double): Vec3 = bend.subtract(spot.at).scale(1 - s).add(end.subtract(bend).scale(s)).normalize()
    }

    private fun strand(axis: Axis, k: Int, s: Double, t: Double): Pair<Vec3, Vec3> {
        val way = axis.way(s)
        val side = way.cross(if (Math.abs(way.y) > 0.95) Vec3(1.0, 0.0, 0.0) else Vec3(0.0, 1.0, 0.0)).normalize()
        val up = side.cross(way)
        val angle = phase + k * 2 * PI / 3 + s * 2 * PI * (axis.length / 6.0).coerceIn(1.2, 3.0) - t * 0.42
        val squeeze = 1 - 0.62 * smooth(land - 0.5, land + 2.0, t) + 0.2 * smooth(land + 2.0, land + 5.0, t)
        val body = 0.1 + 0.5 * smooth(0.0, 0.3, s)
        val radius = body + (axis.wrap * squeeze - body) * smooth(0.55, 0.88, s)
        val out = side.scale(cos(angle)).add(up.scale(sin(angle)))
        return axis.at(s).add(out.scale(radius)) to out
    }

    /** Место на ленте для частиц. */
    fun strandPoint(k: Int, s: Double): Vec3 = strand(Axis(1f), k, s, age.toDouble()).first

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val axis = Axis(partial)
        pen.lightAt(axis.spot.at)
        funnel(pen, axis, t)
        if (t >= hit) ribbons(pen, axis, t)
        if (t >= land) stain.draw(pen, t)
    }

    private fun funnel(pen: Pen, axis: Axis, t: Double) {
        // Пока Варден согнут, воронка мала, иначе ушла бы в пол; с раскрытием груди она распахивается
        val open = (0.6 * smooth(1.0, hit - 5.0, t) + 0.4 * smooth(hit - 1.5, hit + 1.5, t)) * (1 - 0.55 * smooth(hit + 2.0, hit + 7.0, t)) * (1 - smooth(land + 1.0, land + 5.0, t))
        if (open < 0.02) return
        val way = axis.spot.way
        val side = way.cross(Vec3(0.0, 1.0, 0.0)).normalize()
        val up = side.cross(way)
        val pieces = 10
        for (arm in 0 until 5) {
            fun point(i: Int): Pair<Vec3, Vec3> {
                val q = i / pieces.toDouble()
                val angle = phase + arm * 2 * PI / 5 + q * 2.0 - t * (0.3 + 0.25 * open)
                val out = side.scale(cos(angle)).add(up.scale(sin(angle)))
                val radius = 0.16 + 1.25 * open * Math.pow(q, 1.25)
                return axis.spot.at.add(way.scale(0.05 + 1.05 * open * q)).add(out.scale(radius)) to out
            }
            for (i in 0 until pieces) {
                val (from, out) = point(i)
                pen.bar(from, point(i + 1).first, out, (0.12 + 0.5 * i / pieces) * open.coerceAtLeast(0.3) * (if (i == pieces - 1) 0.5 else 1.0), 0.05, i * 0.25f)
            }
        }
        // Тёмное сердце воронки
        val size = 0.34 * open * (1 + 0.12 * sin(t * 1.3))
        val turn = side.scale(cos(t * 0.3)).add(up.scale(sin(t * 0.3)))
        val heart = axis.spot.at.add(way.scale(0.1))
        pen.bar(heart.subtract(way.scale(size / 2)), heart.add(way.scale(size / 2)), turn, size, size, 0f, STAIN)
    }

    private fun ribbons(pen: Pen, axis: Axis, t: Double) {
        val head = Math.pow(((t - hit) / (land - hit)).coerceIn(0.0, 1.0), 0.85)
        val tail = torn(t)
        if (tail >= 1 || head <= 0.01) return
        val pieces = (axis.length * 4.5).toInt().coerceIn(24, 64)
        for (k in 0 until 3) for (i in 0 until pieces) {
            val a = i / pieces.toDouble()
            val b = (i + 1) / pieces.toDouble()
            if (a >= head || b <= tail) continue
            val from = a.coerceAtLeast(tail)
            val to = b.coerceAtMost(head)
            // Острые концы; после удара куски ещё и расходятся
            val point = ((head - a) / 0.12).coerceIn(0.15, 1.0) * ((b - tail) / 0.15).coerceIn(0.1, 1.0)
            val swell = 1 + 0.35 * sin(a * 16 - t * 1.4).coerceAtLeast(0.0)
            val (start, out) = strand(axis, k, from, t)
            val gap = 1 - 0.3 * smooth(land + 3.0, land + 12.0, t)
            pen.lightAt(start)
            pen.bar(start, start.lerp(strand(axis, k, to, t).first, gap), out, 0.36 * point * swell, 0.1, i * 0.25f)
        }
    }
}

/**
 * Землетрясение: из-под кулаков к цели бежит трещина, по краям встают плиты, и вокруг цели смыкаются каменные
 * когти. Потом всё осыпается.
 */
class FissureShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 32) {
    private val phase = boss.random.nextDouble() * 2 * PI
    private var trail: Trail? = null
    private var leads = emptyList<Trail>()
    private var center = Vec3.ZERO

    /** Кулаки уже в земле: отсюда и пойдёт трещина. */
    private fun open(): Trail = trail ?: run {
        val fists = BossBones.fists(boss)
        val way = target.position().subtract(boss.position()).multiply(1.0, 0.0, 1.0).normalize()
        val middle = fists[0].lerp(fists[1], 0.5)
        val start = Vec3(middle.x, boss.y, middle.z).add(way.scale(0.7))
        center = ground(target.position(), target)
        leads = fists.map { Trail(boss, Vec3(it.x, boss.y, it.z), start, 0.4, 0.1) }
        Trail(boss, start, target.position(), 0.62, 0.42).also { trail = it }
    }

    fun head(t: Double) = ((t - hit) / (land - 4.0 - hit)).coerceIn(0.0, 1.0)

    fun headPoint(): Vec3 = open().at(head(age.toDouble()))

    override fun draw(pen: Pen, t: Double, partial: Float) {
        if (t < hit) return
        val trail = open()
        val head = head(t)
        val left = 1 - smooth(end - 13.0, end - 1.0, t)
        for (lead in leads) lead.draw(pen, smooth(hit.toDouble(), hit + 2.0, t), CRACK) { 0.45 * left }
        trail.draw(pen, head, CRACK) { i -> (0.95 - 0.25 * i / trail.size) * left * smooth(-0.5, 2.5, head * trail.size - i) }
        // Плиты вздыбились по краям
        for (i in 1 until trail.size) for (hand in intArrayOf(-1, 1)) {
            val risen = smooth(0.0, 1.8, head * trail.size - i) * left
            if (risen < 0.03) continue
            val seed = Math.floorMod(i * 7 + hand * 3, 5) / 5.0
            val out = trail.side(i).scale(hand.toDouble())
            val foot = trail.points[i].add(out.scale(0.42)).add(0.0, -0.12, 0.0)
            pen.lightAt(foot.add(0.0, 0.5, 0.0))
            pen.bar(foot, foot.add(out.scale(0.12 + 0.22 * seed)).add(0.0, (0.42 + 0.55 * seed) * risen, 0.0), out, 0.42 + 0.22 * seed, 0.2, i * 0.25f, STONE)
        }
        claws(pen, t)
    }

    private fun claws(pen: Pen, t: Double) {
        val grown = smooth(land - 7.0, land - 1.0, t)
        if (grown < 0.02) return
        val close = smooth(land - 3.0, land + 0.5, t)
        val radius = (target.bbWidth / 2 + 0.75).coerceIn(1.0, 2.4)
        val height = (target.bbHeight * 0.95 + 0.5).coerceIn(1.4, 3.4)
        val count = 7
        for (k in 0 until count) {
            // Осыпаются по одному
            val sink = smooth(land + 11.0 + k, land + 19.0 + k, t)
            if (sink >= 0.99) continue
            val angle = phase + 2 * PI * k / count
            val out = Vec3(sin(angle), 0.0, cos(angle))
            val tall = height * (0.8 + 0.2 * (k % 3) / 2.0)
            fun point(q: Double): Vec3 {
                val lean = 0.95 * close * Math.pow(q, 1.6) - 0.25 * (1 - close) * q
                return center.add(out.scale(radius * (1 - lean))).add(0.0, tall * (q * grown - (1 - grown) * 0.3 - 1.1 * sink) - 0.1, 0.0)
            }
            val pieces = 6
            for (i in 0 until pieces) {
                val from = point(i / pieces.toDouble())
                val to = point((i + 1) / pieces.toDouble())
                if (to.y < center.y - 0.1) continue
                pen.lightAt(from.add(0.0, 0.5, 0.0))
                val width = 0.52 * (1 - i / pieces.toDouble()) + 0.07
                pen.bar(from, to, out, width, width * 0.8, (i + k) * 0.25f, STONE)
            }
        }
    }
}

/**
 * Хруст: от ног к цели ползёт поросль скалка, из неё по бокам встают рёбра, как у самого Вардена, и смыкаются
 * вместе с его руками.
 */
class RibsShape(boss: LivingEntity, val target: Entity, private val hit: Int) : Shape(boss, hit + 28) {
    private val way = target.position().subtract(boss.position()).multiply(1.0, 0.0, 1.0).normalize()
    private val center = ground(target.position(), target)
    private val trail = Trail(boss, boss.position().add(way.scale(0.4)), target.position(), 0.7, 0.22)
    private val stain = Stain(center.add(0.0, 0.01, 0.0), 1.9, 16, boss.random.nextDouble() * 6, hit - 19.0, end.toDouble())

    fun headPoint(): Vec3 = trail.at(head(age.toDouble()))
    fun head(t: Double) = ((t - 3) / (hit - 18.0)).coerceIn(0.0, 1.0)

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val left = 1 - smooth(end - 14.0, end - 2.0, t)
        trail.draw(pen, head(t), CREEP) { i -> 0.55 * left * smooth(-0.5, 2.0, head(t) * trail.size - i) }
        stain.draw(pen, t)
        val rise = smooth(hit - 17.0, hit - 7.0, t) * (1 - smooth(hit + 12.0, hit + 22.0, t))
        if (rise < 0.02) return
        val side = Vec3(way.z, 0.0, -way.x)
        val deep = (target.bbWidth / 2 + 0.7).coerceIn(1.0, 2.3)
        val height = (target.bbHeight + 0.6).coerceIn(1.5, 3.4)
        val gap = (target.bbWidth * 0.3 + 0.2).coerceIn(0.38, 0.75)
        val shut = smooth(hit - 3.0, hit.toDouble(), t)
        val tilt = Math.toRadians(Mth.lerp(shut, 40.0 + 14 * smooth(hit - 7.0, hit - 3.0, t), -7.0) + 3 * sin(t * 0.7) * (1 - shut))
        val pieces = 7
        for (hand in intArrayOf(-1, 1)) for (i in -2..2) {
            val base = center.add(way.scale((i + hand * 0.25) * gap)).add(side.scale(hand * deep))
            val tall = height * (1 - 0.09 * i * i)
            fun point(q: Double): Vec3 {
                val inward = deep * 1.08 * (1 - cos(q * PI / 2))
                val up = tall * sin(q * PI / 2)
                return base.add(side.scale(-hand * (inward * cos(tilt) - up * sin(tilt))))
                    .add(0.0, inward * sin(tilt) + up * cos(tilt) - tall * 1.15 * (1 - rise), 0.0)
            }
            for (k in 0 until pieces) {
                val from = point(k / pieces.toDouble())
                val to = point((k + 1) / pieces.toDouble())
                if (to.y < center.y - 0.1) continue
                pen.lightAt(from.add(0.0, 0.5, 0.0))
                val width = 0.34 * (1 - 0.75 * k / pieces)
                pen.bar(from, to, side, width, width * 0.7, k * 0.25f, BONE)
            }
        }
    }
}

/** Усиление: жилы скалка поднимаются с земли по телу к груди и гонят к ней пульс. */
class HeartShape(boss: LivingEntity, private val hit: Int) : Shape(boss, hit + 24) {
    private val phase = boss.random.nextDouble() * 2 * PI
    private val floor = ground(boss.position(), boss)
    private val stain = Stain(floor, 2.6, 26, phase, 0.0, end.toDouble())

    override fun draw(pen: Pen, t: Double, partial: Float) {
        stain.draw(pen, t)
        val head = smooth(1.0, hit - 15.0, t)
        val tail = smooth(hit + 4.0, hit + 17.0, t)
        val spot = BossBones.chest(boss)
        val goal = spot.at.add(spot.way.scale(0.14))
        fun point(k: Int, s: Double): Pair<Vec3, Vec3> {
            val angle = phase + k * PI / 2.5 + s * 3.0
            val out = Vec3(sin(angle), 0.0, cos(angle))
            val radius = Mth.lerp(smooth(0.0, 0.4, s), 2.0, 1.0)
            val round = Vec3(boss.x, floor.y + (goal.y - floor.y) * Math.pow(s, 1.3), boss.z).add(out.scale(radius))
            return round.lerp(goal, smooth(0.72, 1.0, s)) to out
        }
        val pieces = 22
        for (k in 0 until 5) for (i in 0 until pieces) {
            val a = i / pieces.toDouble()
            if (a >= head || a < tail) continue
            var pulse = 0.0
            for (beat in intArrayOf(hit - 16, hit - 8, hit)) {
                val off = a - (t - (beat - 7)) / 7.0
                pulse += exp(-off * off * 45)
            }
            val (from, out) = point(k, a)
            pen.lightAt(from)
            pen.bar(from, point(k, minOf((i + 1) / pieces.toDouble(), head)).first, out, 0.26 + 0.26 * pulse.coerceAtMost(1.0), 0.07, i * 0.25f)
        }
    }
}
