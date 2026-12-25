package com.zomotsu.bossesmod.client

import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.battle.BossPose
import com.zomotsu.bossesmod.client.SolidEffects.BONE
import com.zomotsu.bossesmod.client.SolidEffects.CRACK
import com.zomotsu.bossesmod.client.SolidEffects.CREEP
import com.zomotsu.bossesmod.client.SolidEffects.ECHO
import com.zomotsu.bossesmod.client.SolidEffects.GLARE
import com.zomotsu.bossesmod.client.SolidEffects.Pen
import com.zomotsu.bossesmod.client.SolidEffects.RIBBON
import com.zomotsu.bossesmod.client.SolidEffects.STAIN
import com.zomotsu.bossesmod.client.SolidEffects.STONE
import com.zomotsu.bossesmod.client.SolidEffects.Shape
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.util.Mth
import net.minecraft.client.Minecraft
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

private val UP = Vec3(0.0, 1.0, 0.0)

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

/** Глыбы, которые сила Вардена отрывает от пола: висят, дрожат, а от удара разлетаются и падают. */
private class Floaters(val center: Vec3, val near: Double, val far: Double, val count: Int, val phase: Double) {
    private fun out(i: Int): Vec3 {
        val angle = phase + i * 2.4
        return Vec3(sin(angle), 0.0, cos(angle))
    }

    private fun held(i: Int, up: Double, t: Double): Vec3 =
        center.add(out(i).scale(near + (far - near) * seed(i))).add(0.0, up * (0.4 + 1.7 * seed(i, 23)) + 0.07 * sin(t * 0.7 + i) * up, 0.0)

    /** [up] от 0 до 1 — насколько поднялись; [age] — тиков после удара, до него меньше нуля. */
    fun draw(pen: Pen, t: Double, up: Double, age: Double, power: Double = 1.0) {
        if (up < 0.02 && age < 0 || age > 48) return
        for (i in 0 until count) {
            val rise = smooth(0.35 * seed(i, 11), 0.35 * seed(i, 11) + 0.65, up)
            val left = 1 - smooth(24.0 + 14 * seed(i), 32.0 + 14 * seed(i), age)
            if (rise < 0.03 || left < 0.03) continue
            val size = (0.13 + 0.17 * seed(i, 17)) * left * rise.coerceAtMost(1.0)
            var at = held(i, rise, t)
            var spin = i + t * 0.04
            if (age >= 0) {
                val from = at
                val lift = (0.12 + 0.2 * seed(i, 23)) * power
                at = thrown(from, center.y + size * 0.6, out(i).scale((0.1 + 0.14 * seed(i)) * power).add(0.0, lift, 0.0), age)
                spin = tumble(i, from, center.y, lift, age)
            }
            chunk(pen, at, size, spin, if (i % 4 == 0) ECHO else if (i % 4 == 1) STONE else STAIN)
        }
    }
}

/** Светящиеся трещины, разбегающиеся по полу от [center]. */
private class Burst(near: Entity, center: Vec3, count: Int, reach: Double, phase: Double) {
    private val trails = (0 until count).map { i ->
        val angle = phase + 2 * PI * i / count
        val far = reach * (0.65 + 0.35 * seed(i))
        Trail(near, center, center.add(sin(angle) * far, 0.0, cos(angle) * far), 0.5, 0.24)
    }

    fun draw(pen: Pen, age: Double, life: Double) {
        if (age < 0 || age > life) return
        val left = 1 - smooth(life * 0.6, life, age)
        for (trail in trails) trail.draw(pen, smooth(0.0, 5.0, age), CRACK) { i -> (0.62 - 0.42 * i / trail.size) * left }
    }
}

/**
 * Звуковой удар Вардена. До [hit] на груди крутится воронка; потом грудь держит белый луч, вокруг него три ленты, а
 * обручи звука один за другим надеваются на цель. Луч гаснет, обручи сжимаются в тишине и на [land] рвутся.
 */
class SonicShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 48) {
    private val phase = boss.random.nextDouble() * 2 * PI
    private val floor by lazy { ground(target.position(), target) }
    private val stain by lazy { Stain(floor, 3.4, 44, phase, hit + 3.0, end.toDouble()) }
    private val burst by lazy { Burst(target, floor, 8, 5.0, phase) }
    private val around by lazy { Floaters(floor, 1.3, 3.4, 20, phase) }
    private val home = Floaters(ground(boss.position(), boss), 1.6, 3.0, 12, phase + 1)

    private fun goal(partial: Float): Vec3 = target.getPosition(partial).add(0.0, target.bbHeight / 2.0, 0.0)

    /** Сколько ленты уже оторвалось от груди. */
    fun torn(t: Double) = smooth(hit + HOLD - 3.0, hit + HOLD + 7.0, t)

    /** Изогнутая ось: выходит из груди туда, куда та смотрит, и проходит сквозь цель. */
    private inner class Axis(partial: Float) {
        val spot = BossBones.chest(boss)
        val goal = goal(partial)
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
        val squeeze = 1 - 0.45 * smooth(hit + 5.0, hit + 9.0, t) + 0.1 * sin(t * 0.9)
        val body = 0.34 + 0.42 * smooth(0.0, 0.3, s)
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
        // Пол вокруг Вардена поднимает вдох, вокруг цели — сам звук
        val blast = t - land
        home.draw(pen, t, smooth(3.0, hit - 2.0, t), t - hit, 0.8)
        if (t < hit) return
        beam(pen, axis, t)
        ribbons(pen, axis, t)
        stain.draw(pen, t)
        around.draw(pen, t, smooth(hit + 3.0, hit + HOLD + 2.0, t), blast, 1.3)
        hoops(pen, axis, t)
        burst.draw(pen, blast, 44.0)
        pillar(pen, floor, blast, GLARE, 1.3, 8.0)
    }

    private fun beam(pen: Pen, axis: Axis, t: Double) {
        val head = smooth(hit - 0.5, hit + 2.5, t)
        val open = smooth(hit - 0.5, hit + 1.5, t) * (1 - smooth(hit + HOLD - 2.0, hit + HOLD + 2.0, t))
        if (open < 0.03) return
        val pieces = 16
        for (i in 0 until pieces) {
            val a = i / pieces.toDouble() * head * 0.93
            val b = (i + 1) / pieces.toDouble() * head * 0.93
            val way = axis.way(a)
            val (side, up) = frame(way)
            // По лучу бегут утолщения, как звуковые волны
            val wide = 0.5 * open * (1 + 0.3 * sin(a * 22 - t * 1.5))
            pen.lightAt(axis.at(a))
            pen.bar(axis.at(a), axis.at(b), side.scale(cos(t * 0.4)).add(up.scale(sin(t * 0.4))), wide, wide, i * 0.25f, GLARE)
        }
    }

    /** Обручи звука: летят по лучу, раскрываются и остаются крутиться вокруг цели. */
    private fun hoops(pen: Pen, axis: Axis, t: Double) {
        val blast = t - land
        for (k in 0 until HOOPS) {
            val start = hit + 1.0 + k * 5
            val s = ((t - start) / 8).coerceIn(0.0, 1.0)
            if (s <= 0 || blast > 13) continue
            val rest = Vec3(sin(phase + k * 1.3) * 0.75, if (k % 2 == 0) 1.0 else 0.35, cos(phase + k * 1.3) * 0.75).yRot((t * 0.07 * (if (k % 2 == 0) 1 else -1)).toFloat())
            val stay = smooth(0.7, 1.0, s)
            val tilt = axis.way(s).lerp(rest, stay).normalize()
            val shut = 1 - 0.62 * smooth(land - 9.0, land - 1.0, t)
            val radius = Mth.lerp(s, 0.45, axis.wrap * 1.15 + k * 0.13) * shut + if (blast > 0) 4.6 * (1 - Math.pow(1 - blast / 13, 2.0)) else 0.0
            val left = if (blast > 0) 1 - blast / 13 else 1.0
            // Обруч дрожит перед тем, как лопнуть
            val shiver = 0.05 * smooth(land - 12.0, land.toDouble(), t) * sin(t * 5 + k)
            val at = axis.at(s).lerp(axis.goal, stay)
            if (clear(at, 1.2) < 0.05) continue
            wheel(pen, at, tilt, radius + shiver, 0.24 * left, 0.1 * left, t * 0.2 + k, if (k % 2 == 0) GLARE else RIBBON, 20)
        }
    }

    private fun funnel(pen: Pen, axis: Axis, t: Double) {
        // Пока Варден согнут, воронка мала, иначе ушла бы в пол; с раскрытием груди она распахивается
        val open = (0.6 * smooth(1.0, hit - 5.0, t) + 0.55 * smooth(hit - 1.5, hit + 1.5, t)) * (1 - 0.3 * smooth(hit + 2.0, hit + 7.0, t)) * (1 - smooth(hit + HOLD - 1.0, hit + HOLD + 5.0, t))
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
        // Сердце воронки: тёмное, пока копит, белое, когда бьёт
        val size = 0.36 * open * (1 + 0.12 * sin(t * 1.3))
        val turn = side.scale(cos(t * 0.3)).add(up.scale(sin(t * 0.3)))
        val heart = axis.spot.at.add(way.scale(0.1))
        pen.bar(heart.subtract(way.scale(size / 2)), heart.add(way.scale(size / 2)), turn, size, size, 0f, if (t > hit - 4) GLARE else STAIN)
    }

    private fun ribbons(pen: Pen, axis: Axis, t: Double) {
        val head = Math.pow(((t - hit) / 7).coerceIn(0.0, 1.0), 0.85)
        val tail = torn(t)
        if (tail >= 1 || head <= 0.01) return
        val pieces = (axis.length * 4.5).toInt().coerceIn(24, 64)
        for (k in 0 until 3) for (i in 0 until pieces) {
            val a = i / pieces.toDouble()
            val b = (i + 1) / pieces.toDouble()
            if (a >= head || b <= tail) continue
            val from = a.coerceAtLeast(tail)
            val to = b.coerceAtMost(head)
            // Острые концы; под конец куски ещё и расходятся
            val point = ((head - a) / 0.12).coerceIn(0.15, 1.0) * ((b - tail) / 0.15).coerceIn(0.1, 1.0)
            val swell = 1 + 0.35 * sin(a * 16 - t * 1.4).coerceAtLeast(0.0)
            val (start, out) = strand(axis, k, from, t)
            val gap = 1 - 0.3 * tail
            pen.lightAt(start)
            pen.bar(start, start.lerp(strand(axis, k, to, t).first, gap), out, 0.42 * point * swell, 0.12, i * 0.25f)
        }
    }

    companion object {
        /** Сколько тиков грудь держит луч. */
        const val HOLD = 24
        const val HOOPS = 5
    }
}

/**
 * Землетрясение: из-под кулаков к цели бежит трещина, по краям встают плиты и окружают цель. Второй удар кулаков на
 * [land]: плиты падают на неё, а снизу вырываются каменные шипы.
 */
class FissureShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 50) {
    private val phase = boss.random.nextDouble() * 2 * PI
    private var trail: Trail? = null
    private var leads = emptyList<Trail>()
    private var center = Vec3.ZERO
    private val under by lazy { Burst(target, center, 9, 5.2, phase) }
    private val fists by lazy { Burst(boss, leads.first().points.first().lerp(leads.last().points.first(), 0.5), 7, 3.4, phase + 1) }
    private val floaters by lazy { Floaters(center, 1.6, 3.8, 16, phase) }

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

    fun head(t: Double) = ((t - hit) / RUN).coerceIn(0.0, 1.0)

    fun headPoint(): Vec3 = open().at(head(age.toDouble()))

    fun pathPoint(part: Double): Vec3 = open().at(part)

    override fun draw(pen: Pen, t: Double, partial: Float) {
        if (t < hit) return
        val trail = open()
        val head = head(t)
        val left = 1 - smooth(land + 24.0, land + 38.0, t)
        val blast = t - land
        // Перед вторым ударом трещина разгорается
        val hot = smooth(land - 16.0, land.toDouble(), t) * (1 - smooth(4.0, 20.0, blast))
        if (left > 0.02) {
            for (lead in leads) lead.draw(pen, smooth(hit.toDouble(), hit + 2.0, t), CRACK) { 0.5 * left }
            trail.draw(pen, head, CRACK) { i -> (1.15 - 0.25 * i / trail.size) * left * smooth(-0.5, 2.5, head * trail.size - i) }
            // Белый свет в глубине трещины
            for (i in 0 until trail.size) {
                val lit = smooth(0.0, 1.5, head * trail.size - i) * left * (0.35 + 0.65 * maxOf(hot, 1 - smooth(4.0, 14.0, t - hit - RUN * i / trail.size)))
                if (lit < 0.05) continue
                val from = trail.points[i].add(0.0, 0.03, 0.0)
                pen.lightAt(from)
                pen.bar(from, trail.points[i + 1].add(0.0, 0.03, 0.0), UP, 0.3 * lit, 0.3 * lit, i * 0.25f, GLARE)
            }
        }
        slabs(pen, trail, head * trail.size, left, blast)
        fists.draw(pen, t - hit, 30.0)
        floaters.draw(pen, t, smooth(hit + RUN - 2.0, land - 8.0, t), blast, 1.4)
        ring(pen, t, blast)
        spikes(pen, blast)
        under.draw(pen, blast, 44.0)
        pillar(pen, center, blast, GLARE, 1.2, 7.0, 10.0)
        debris(pen, center, 1.6, 34, 1.25, 0.24, blast, phase) { if (it % 5 == 0) ECHO else STONE }
    }

    /** Плиты вздыбились по краям трещины; от второго удара подпрыгивают. */
    private fun slabs(pen: Pen, trail: Trail, head: Double, left: Double, blast: Double) {
        for (i in 1 until trail.size) for (hand in intArrayOf(-1, 1)) {
            val risen = smooth(0.0, 1.8, head - i) * left
            if (risen < 0.03) continue
            val seed = seed(i * 2 + hand, 23)
            val out = trail.side(i).scale(hand.toDouble())
            val along = Vec3(-out.z, 0.0, out.x)
            val axis = UP.add(out.scale(0.35 + 0.5 * seed)).normalize()
            val tall = (0.42 + 0.5 * seed) * risen
            val jump = if (blast > 0) 0.35 * sin(PI * (blast / 9).coerceAtMost(1.0)) else 0.0
            val at = trail.points[i].add(out.scale(0.5)).add(axis.scale(tall * 0.75)).add(0.0, jump, 0.0)
            val half = (0.24 + 0.12 * seed) * clear(at)
            if (half < 0.03) continue
            pen.lightAt(at.add(0.0, 0.5, 0.0))
            pen.box(at, along.scale(half * 1.15), axis.scale(tall * clear(at)), along.cross(axis).scale(half * 0.6), i % 2 * 0.5f, STONE)
        }
    }

    /** Кольцо плит вокруг цели: встают, расходятся в тишине и захлопываются. */
    private fun ring(pen: Pen, t: Double, blast: Double) {
        if (blast > 1.5) return
        val radius = (target.bbWidth / 2 + 1.0).coerceIn(1.3, 2.5)
        val tall = (target.bbHeight * 0.55 + 0.35).coerceIn(0.9, 1.9)
        val count = 9
        for (k in 0 until count) {
            val risen = smooth(hit + RUN - 4.0 + k % 3 * 2, hit + RUN + 4.0 + k % 3 * 2, t)
            if (risen < 0.03) continue
            val angle = phase + 2 * PI * k / count
            val out = Vec3(sin(angle), 0.0, cos(angle))
            val lean = 0.2 + 0.3 * smooth(land - 14.0, land - 5.0, t) - 1.0 * smooth(land - 4.0, land.toDouble(), t)
            val axis = UP.add(out.scale(lean)).normalize()
            val side = Vec3(out.z, 0.0, -out.x)
            val high = tall * (0.75 + 0.35 * seed(k)) * risen
            val shiver = 0.04 * smooth(land - 14.0, land - 5.0, t) * sin(t * 5 + k)
            val at = center.add(out.scale(radius + shiver)).add(axis.scale(high * 0.85))
            // Плиты перед камерой ниже: цель и босса должно быть видно
            val near = clear(at, 2.6)
            if (near < 0.05) continue
            pen.lightAt(at.add(out).add(0.0, 0.5, 0.0))
            pen.box(at, side.scale(0.5 * near), axis.scale(high * near), side.cross(axis).scale(0.2 * near), k % 2 * 0.5f, STONE)
        }
    }

    private fun spikes(pen: Pen, blast: Double) {
        if (blast < 0 || blast > 40) return
        for (k in 0 until 9) {
            val grown = smooth(k % 3 * 0.8, 2.5 + k % 3 * 0.8, blast) * (1 - smooth(20.0 + k, 30.0 + k, blast))
            if (grown < 0.03) continue
            val angle = phase + k * 2.4
            val out = Vec3(sin(angle), 0.0, cos(angle))
            val far = target.bbWidth / 2 + 0.25 + 0.55 * seed(k)
            val axis = UP.add(out.scale(0.35 + 0.35 * seed(k))).normalize()
            val tall = (2.6 + 1.3 * seed(k, 23)) * grown
            val at = center.add(out.scale(far)).add(axis.scale(tall * 0.32))
            val near = clear(at)
            pen.lightAt(center.add(0.0, 1.0, 0.0))
            pen.gem(at, axis, tall * near, 0.72 * near * grown, k.toDouble(), if (k % 3 == 0) ECHO else STONE)
        }
    }

    companion object {
        /** За сколько тиков трещина добегает до цели. */
        const val RUN = 18
    }
}

/**
 * Хруст: от ног к цели ползёт поросль скалка, из неё по бокам встают рёбра, как у самого Вардена. Они сжимают цель,
 * распахиваются и на [land] смыкаются вместе с его руками. Потом кости трескаются и осыпаются.
 */
class RibsShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 48) {
    private val phase = boss.random.nextDouble() * 6
    private val way = target.position().subtract(boss.position()).multiply(1.0, 0.0, 1.0).normalize()
    private val center = ground(target.position(), target)
    private val trail = Trail(boss, boss.position().add(way.scale(0.4)), target.position(), 0.7, 0.22)
    private val stain = Stain(center.add(0.0, 0.01, 0.0), 3.0, 36, phase, hit - 6.0, end.toDouble())
    private val burst = Burst(target, center, 8, 4.4, phase)

    fun headPoint(): Vec3 = trail.at(head(age.toDouble()))
    fun head(t: Double) = ((t - 3) / (hit - 7.0)).coerceIn(0.0, 1.0)

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val left = 1 - smooth(end - 16.0, end - 3.0, t)
        trail.draw(pen, head(t), CREEP) { i -> 0.7 * left * smooth(-0.5, 2.0, head(t) * trail.size - i) }
        stain.draw(pen, t)
        val blast = t - land
        burst.draw(pen, blast, 40.0)
        pillar(pen, center, blast, GLARE, 0.9, 6.0, 9.0)
        // Вырванная душа тянется от цели в грудь
        val goal = middle(target, partial)
        val chest = BossBones.chest(boss)
        val head = smooth(3.0, 9.0, blast)
        val tail = smooth(13.0, 20.0, blast)
        if (head - tail > 0.02) for (k in 0..2) {
            fun out(s: Double): Vec3 {
                val angle = k * 2 * PI / 3 + s * 9 - t * 0.6
                return UP.scale(cos(angle)).add(Vec3(way.z, 0.0, -way.x).scale(sin(angle)))
            }
            ribbon(pen, 20, tail, head, if (k == 0) 0.3 else 0.16, 0.1, if (k == 0) GLARE else RIBBON, ::out) { s ->
                curve(goal, goal.lerp(chest.at, 0.5).add(0.0, 1.1, 0.0), chest.at, s).add(out(s).scale(0.3 * sin(PI * s)))
            }
        }
        cage(pen, t)
    }

    private fun cage(pen: Pen, t: Double) {
        val rise = smooth(hit - 7.0, hit + 6.0, t)
        val fall = t - land - BREAK
        if (rise < 0.02 || fall > 40) return
        val side = Vec3(way.z, 0.0, -way.x)
        val deep = (target.bbWidth / 2 + 0.8).coerceIn(1.1, 2.4)
        val height = (target.bbHeight + 0.7).coerceIn(1.7, 3.5)
        val gap = (target.bbWidth * 0.32 + 0.22).coerceIn(0.42, 0.8)
        val now = t.coerceAtMost(land + BREAK.toDouble())
        val squeeze = smooth(hit + 8.0, hit + 18.0, now)
        val wide = smooth(land - 15.0, land - 6.0, now)
        val shut = smooth(land - 3.0, land.toDouble(), now)
        // Сжали, распахнулись, захлопнулись
        val open = Mth.lerp(shut, Mth.lerp(wide, Mth.lerp(squeeze, 40.0, 13.0), 54.0), -9.0)
        val tilt = Math.toRadians(open + 2.5 * sin(now * 1.1) * squeeze * (1 - shut))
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
                var from = point(k / pieces.toDouble())
                var to = point((k + 1) / pieces.toDouble())
                if (to.y < center.y - 0.1) continue
                var width = 0.5 * (1 - 0.72 * k / pieces)
                if (fall > 0) {
                    // Кость распалась на куски: каждый падает и лежит
                    val n = (i + 2) * 14 + (hand + 1) * 4 + k
                    width *= 1 - smooth(20.0 + 12 * seed(n), 28.0 + 12 * seed(n), fall)
                    val middle = from.lerp(to, 0.5)
                    val lift = 0.03 + 0.13 * seed(n, 23)
                    val speed = side.scale(hand * (0.03 + 0.09 * seed(n))).add(way.scale(0.1 * (seed(n, 11) - 0.5))).add(0.0, lift, 0.0)
                    val at = thrown(middle, center.y + 0.1, speed, fall)
                    val turn = tumble(0, middle, center.y, lift, fall)
                    val half = to.subtract(from).scale(0.46).let { it.scale(cos(turn)).add(side.cross(it).scale(sin(turn))) }.let { if (at.y < center.y + 0.15) Vec3(it.x, 0.0, it.z) else it }
                    from = at.subtract(half)
                    to = at.add(half)
                }
                if (width < 0.02) continue
                pen.lightAt(from.add(0.0, 0.5, 0.0))
                pen.bar(from, to, side, width, width * 0.75, k * 0.25f, BONE)
            }
        }
    }

    companion object {
        /** Через сколько тиков после удара рёбра рассыпаются. */
        const val BREAK = 7
    }
}

/**
 * Усиление: жилы скалка поднимаются с земли по телу к груди и гонят к ней пульс. С каждым ударом сердца от пола
 * отрываются глыбы, кружат вокруг Вардена и на [hit] врезаются в него бронёй.
 */
class HeartShape(boss: LivingEntity, private val hit: Int) : Shape(boss, hit + 46) {
    private val phase = boss.random.nextDouble() * 2 * PI
    private val floor = ground(boss.position(), boss)
    private val stain = Stain(floor, 3.6, 46, phase, 0.0, end.toDouble())
    private val burst = Burst(boss, floor, 9, 4.8, phase)

    override fun draw(pen: Pen, t: Double, partial: Float) {
        stain.draw(pen, t)
        veins(pen, t)
        val blast = t - hit
        orbit(pen, t, blast)
        burst.draw(pen, blast, 36.0)
        if (blast >= 0) {
            for (k in 0 until 8) {
                val angle = phase + 2 * PI * k / 8
                pillar(pen, floor.add(sin(angle) * 2.0, 0.0, cos(angle) * 2.0), blast - k % 2 * 2, GLARE, 0.42, 5.5, 13.0)
            }
            debris(pen, floor, boss.bbHeight * 0.9, 30, 1.2, 0.2, blast, phase) { if (it % 3 == 0) ECHO else STAIN }
        }
        // Каждый удар сердца пускает по полу и телу волну
        for (beat in WardenPoses.beats(hit)) {
            val age = t - beat
            if (age < 0 || age > 12) continue
            val last = beat == hit
            val part = 1 - Math.pow(1 - age / 12, 2.0)
            wheel(pen, floor.add(0.0, 0.25, 0.0), UP, 1.0 + (if (last) 5.5 else 2.6) * part, (if (last) 0.5 else 0.3) * (1 - age / 12), 0.14, phase, GLARE, 26)
        }
    }

    private fun orbit(pen: Pen, t: Double, blast: Double) {
        if (blast > 0) return
        val count = 18
        for (i in 0 until count) {
            // По шесть глыб на каждый удар
            val born = WardenPoses.beats(hit)[i % 3]
            val up = smooth(born.toDouble(), born + 9.0, t)
            if (up < 0.03) continue
            val slam = smooth(hit - 5.0, hit.toDouble(), t)
            val angle = phase + i * 2 * PI / count + (t - born) * 0.09
            val radius = Mth.lerp(slam, 2.3 + 0.5 * seed(i), 0.6)
            val high = up * boss.bbHeight * (0.15 + 0.8 * seed(i, 23)) + 0.1 * sin(t * 0.4 + i)
            chunk(pen, Vec3(boss.x + sin(angle) * radius, floor.y + high, boss.z + cos(angle) * radius), 0.17 + 0.16 * seed(i, 17), angle * 1.5 + i, if (i % 3 == 0) ECHO else STAIN)
        }
    }

    private fun veins(pen: Pen, t: Double) {
        val head = smooth(1.0, 13.0, t)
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
            for (beat in WardenPoses.beats(hit)) {
                val off = a - (t - (beat - 7)) / 7.0
                pulse += exp(-off * off * 45)
            }
            val (from, out) = point(k, a)
            pen.lightAt(from)
            pen.bar(from, point(k, minOf((i + 1) / pieces.toDouble(), head)).first, out, 0.28 + 0.3 * pulse.coerceAtMost(1.0), 0.09, i * 0.25f, if (pulse > 0.5) GLARE else RIBBON)
        }
    }
}

/**
 * Гибель Вардена. Сердце вырывается из груди и бьётся над телом на жилах, из тела рвётся свет; на [BossFinale.END] сердце
 * лопается, и Варден рассыпается глыбами, которые ложатся на землю.
 */
class PerishShape(boss: LivingEntity) : Shape(boss, BossFinale.END + 48) {
    override val outlives get() = true

    private val phase = boss.random.nextDouble() * 2 * PI
    private val hit = BossPose.PERISH.hitTick
    private val last = BossFinale.END
    private val floor = ground(boss.position(), boss)
    private val knees = Burst(boss, floor, 6, 2.6, phase)
    private val torn = Burst(boss, floor, 9, 5.0, phase + 1)
    private val ruin = Burst(boss, floor, 13, 8.0, phase + 2)
    private val floaters = Floaters(floor, 1.8, 4.6, 26, phase)
    private var chest = boss.position().add(0.0, 1.6, 0.0)

    /** Где сердце: вылетает из груди вверх и вперёд. */
    fun heart(t: Double): Vec3 {
        val out = smooth(hit.toDouble(), hit + 12.0, t)
        val way = Vec3.directionFromRotation(0f, boss.yBodyRot)
        val over = Vec3(boss.x, floor.y + 3.75, boss.z).add(way.scale(0.7))
        return chest.lerp(over, out).add(0.0, 0.12 * sin(t * 0.35) * out, 0.0)
    }

    override fun draw(pen: Pen, t: Double, partial: Float) {
        if (t < last) chest = BossBones.chest(boss).let { it.at.add(it.way.scale(0.1)) }
        knees.draw(pen, t - BossFinale.KNEEL, 70.0)
        torn.draw(pen, t - hit, 40.0)
        ruin.draw(pen, t - last, 40.0)
        // Чем ближе конец, тем выше поднимаются глыбы вокруг
        floaters.draw(pen, t, 0.45 * smooth(36.0, hit.toDouble(), t) + 0.75 * smooth(hit.toDouble(), hit + 14.0, t), t - last, 1.2)
        if (t in hit.toDouble()..last.toDouble()) {
            val at = heart(t)
            val grow = smooth(hit.toDouble(), hit + 5.0, t)
            cords(pen, at, t)
            // Белый свет сердца отдаёт цветом скалка
            pen.tint = 0xFF7EF7EC.toInt()
            voxels(pen, at, t, grow)
            rays(pen, at, 3.4 * smooth(last - 12.0, last.toDouble(), t), 16, t * 0.12, GLARE, 0.09)
            pen.tint = -1
        }
        // Из трещин тела бьёт свет
        rays(pen, chest, 0.9 * smooth(50.0, 70.0, t) * (1 - smooth(hit.toDouble(), hit + 4.0, t)) + 2.2 * smooth(last - 9.0, last.toDouble(), t) * (if (t < last) 1.0 else 0.0), 13, phase + t * 0.03, GLARE, 0.08)
        val blast = t - hit
        if (blast >= 0) pillar(pen, floor, blast, GLARE, 0.7, 6.0, 12.0)
        val over = t - last
        if (over >= 0) {
            val burst = Vec3(boss.x, floor.y + 3.75, boss.z)
            debris(pen, floor, boss.bbHeight * 1.2, 54, 1.15, 0.27, over, phase) { if (it % 5 == 0) BONE else if (it % 5 == 1) ECHO else if (it % 5 == 2) STONE else STAIN }
            debris(pen, floor.add(0.0, 0.02, 0.0), 5.4, 22, 1.5, 0.13, over, phase + 2) { ECHO }
            pillar(pen, floor, over, GLARE, 1.7, 16.0, 22.0)
            for (k in 0 until 6) {
                val angle = phase + 2 * PI * k / 6
                pillar(pen, floor.add(sin(angle) * 2.6, 0.0, cos(angle) * 2.6), over - 2 - k % 3 * 2, GLARE, 0.4, 7.0, 14.0)
            }
            if (over in 1.0..16.0) for (k in 0..1) {
                val part = 1 - Math.pow(1 - over / 16, 2.0)
                wheel(pen, if (k == 0) burst else floor.add(0.0, 0.3, 0.0), if (k == 0) Vec3(0.3, 1.0, 0.2).normalize() else UP, 1.2 + (if (k == 0) 4.5 else 9.0) * part, 0.3 * (1 - over / 16), 0.1, phase, GLARE, 32)
            }
        }
    }

    /** Жилы от сердца к груди: натягиваются и дрожат. */
    private fun cords(pen: Pen, at: Vec3, t: Double) {
        val pieces = 9
        for (k in 0 until 4) {
            val turn = phase + k * PI / 2
            val out = Vec3(sin(turn), 0.0, cos(turn))
            fun point(i: Int): Vec3 {
                val s = i / pieces.toDouble()
                val bend = sin(PI * s) * (0.35 + 0.08 * sin(t * 1.7 + k * 2 + s * 5))
                return chest.lerp(at.subtract(0.0, 0.35, 0.0), s).add(out.scale(bend))
            }
            pen.lightAt(at)
            for (i in 0 until pieces) pen.bar(point(i), point(i + 1), out, 0.13, 0.08, i * 0.25f, if ((t * 0.9 - i + k).toInt().mod(6) == 0) GLARE else RIBBON)
        }
    }

    private fun voxels(pen: Pen, at: Vec3, t: Double, grow: Double) {
        var throb = 0.0
        for (beat in BossFinale.LOOSE_BEATS) if (t >= beat - 1) throb = maxOf(throb, exp(-Math.abs(t - beat) / 1.8))
        val size = 0.105 * grow * (1 + 0.28 * throb + 0.35 * smooth(last - 5.0, last.toDouble(), t))
        // Всегда лицом к тому, кто смотрит, только чуть покачивается
        val look = Minecraft.getInstance().gameRenderer.mainCamera.position.subtract(at)
        val spin = Math.atan2(look.z, look.x) - PI / 2 + 0.35 * sin(t * 0.16)
        val a = Vec3(cos(spin), 0.0, sin(spin))
        val c = Vec3(-sin(spin), 0.0, cos(spin))
        pen.lightAt(at)
        for ((y, line) in HEART.withIndex()) for ((x, mark) in line.withIndex()) {
            if (mark == '.') continue
            val deep = if (mark == '#') 2.0 else 1.15
            val spot = at.add(a.scale((x - 3) * size * 2)).add(0.0, (2.5 - y) * size * 2, 0.0)
            pen.box(spot, a.scale(size), UP.scale(size), c.scale(size * deep), (x + y) % 2 * 0.5f, if (mark == '#') (if (throb > 0.45) GLARE else ECHO) else STAIN)
        }
    }

    private companion object {
        /** Сердце спереди: край и середина. */
        val HEART = listOf(".oo.oo.", "o##o##o", "o#####o", ".o###o.", "..o#o..", "...o...")
    }
}
