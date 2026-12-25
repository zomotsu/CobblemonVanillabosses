package com.zomotsu.bossesmod.client

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import com.zomotsu.bossesmod.client.SolidEffects.BREATH
import com.zomotsu.bossesmod.client.SolidEffects.EMBERS
import com.zomotsu.bossesmod.client.SolidEffects.FLARE
import com.zomotsu.bossesmod.client.SolidEffects.HORN
import com.zomotsu.bossesmod.client.SolidEffects.PALE
import com.zomotsu.bossesmod.client.SolidEffects.PINK
import com.zomotsu.bossesmod.client.SolidEffects.PLATE
import com.zomotsu.bossesmod.client.SolidEffects.PULSE
import com.zomotsu.bossesmod.client.SolidEffects.Pen
import com.zomotsu.bossesmod.client.SolidEffects.RIM
import com.zomotsu.bossesmod.client.SolidEffects.SCALE
import com.zomotsu.bossesmod.client.SolidEffects.Shape
import com.zomotsu.bossesmod.client.SolidEffects.Sheet
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.client.Minecraft
import net.minecraft.client.model.geom.ModelLayers
import net.minecraft.client.model.geom.ModelPart
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import org.joml.Quaternionf
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Геометрия атак Эндер Дракона: чешуя, пламя, кристаллы Края, сталь и дыхание дракона

private val UP = Vec3(0.0, 1.0, 0.0)

private fun flat(from: Vec3, to: Vec3): Vec3 = to.subtract(from).multiply(1.0, 0.0, 1.0).normalize()

/** Направление [i] из [count], равномерно разбросанных по шару. */
private fun spread(i: Int, count: Int, turn: Double): Vec3 {
    val y = 1 - 2 * (i + 0.5) / count
    val out = Math.sqrt(1 - y * y)
    return Vec3(cos(i * 2.39996 + turn) * out, y, sin(i * 2.39996 + turn) * out)
}

/** Кольца, разлетающиеся от удара в разных плоскостях. */
private fun burst(pen: Pen, at: Vec3, age: Double, reach: Double, turn: Double, row: (Int) -> Int) {
    if (age < 0 || age > 14) return
    val part = 1 - Math.pow(1 - age / 14, 2.0)
    for (k in 0..2) wheel(pen, at, Vec3(sin(k * 2.1) * 1.1, 0.8, cos(k * 2.1) * 1.1).normalize(), 0.5 + reach * part, 0.34 * (1 - age / 14), 0.12, turn, row(k), 22)
}

/** Огонёк на земле: кристалл пламени, который дрожит и тянется вверх. */
private fun flame(pen: Pen, at: Vec3, tall: Double, t: Double, i: Int, row: Int) {
    if (tall < 0.05) return
    val height = tall * (0.8 + 0.3 * sin(t * 0.9 + i * 1.7))
    val lean = Vec3(0.18 * sin(t * 0.5 + i), 1.0, 0.18 * cos(t * 0.43 + i * 2)).normalize()
    pen.gem(at.add(lean.scale(height * 0.42)), lean, height, tall * 0.55, t * 0.12 + i, row)
}

/** Дорога по точкам: плавная кривая, по которой можно идти на заданное расстояние. */
private class Road(marks: List<Vec3>) {
    private val points = ArrayList<Vec3>()
    private val far = ArrayList<Double>()
    val length get() = far.last()

    init {
        for (i in 0 until marks.size - 1) {
            val a = marks[maxOf(i - 1, 0)]
            val b = marks[i]
            val c = marks[i + 1]
            val d = marks[minOf(i + 2, marks.size - 1)]
            for (k in 0 until 8) {
                val s = k / 8.0
                points.add(
                    b.scale(2.0).add(c.subtract(a).scale(s)).add(a.scale(2.0).subtract(b.scale(5.0)).add(c.scale(4.0)).subtract(d).scale(s * s))
                        .add(b.scale(3.0).subtract(a).subtract(c.scale(3.0)).add(d).scale(s * s * s)).scale(0.5)
                )
            }
        }
        points.add(marks.last())
        far.add(0.0)
        for (i in 1 until points.size) far.add(far[i - 1] + points[i].distanceTo(points[i - 1]))
    }

    fun at(distance: Double): Vec3 {
        val d = distance.coerceIn(0.0, length)
        val i = far.binarySearch(d).let { if (it >= 0) it else -it - 2 }.coerceIn(0, points.size - 2)
        return points[i].lerp(points[i + 1], ((d - far[i]) / (far[i + 1] - far[i]).coerceAtLeast(1e-6)).coerceIn(0.0, 1.0))
    }
}

/**
 * Драконий пульс: из пасти вырывается чешуйчатый змей, обвивает цель кольцом, встаёт над ней, замирает и на [land]
 * бьёт головой вниз; тело льётся следом в воронку.
 */
class SerpentShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 48, Sheet.DRAGON) {
    private val phase = boss.random.nextDouble() * 6
    private val lean = if (boss.random.nextBoolean()) 1.0 else -1.0
    private val floor = ground(target.position(), target)
    private val scar = Stain(floor, 3.6, 50, phase, land - 1.0, end.toDouble(), EMBERS)
    private var road: Road? = null
    /** Где на дороге змей замирает перед ударом. */
    private var rest = 0.0

    private fun road(): Road = road ?: run {
        val mouth = BossBones.chest(boss).at
        val goal = middle(target, 1f)
        val way = flat(mouth, goal)
        val side = Vec3(-way.z, 0.0, way.x).scale(lean)
        val wide = (target.bbWidth / 2 + 1.7).coerceIn(2.1, 3.1)
        val marks = arrayListOf(mouth, mouth.lerp(goal, 0.22).add(side.scale(1.5)).add(0.0, 0.9, 0.0), mouth.lerp(goal, 0.55).add(side.scale(2.9)).add(0.0, 1.5, 0.0))
        for (i in 0..7) {
            val angle = -0.25 + i * 0.72
            marks.add(goal.add(side.scale(cos(angle) * wide)).add(way.scale(sin(angle) * wide)).add(0.0, 0.45 - 0.85 * sin(angle), 0.0))
        }
        // Поднимается со стороны босса, чтобы игрок видел его голову
        marks.add(goal.add(way.scale(-wide * 0.9)).add(side.scale(-0.3)).add(0.0, 2.6, 0.0))
        marks.add(goal.add(way.scale(-wide * 0.6)).add(0.0, 4.2, 0.0))
        rest = Road(marks).length
        marks.add(goal.add(way.scale(-0.6)).add(0.0, 4.9, 0.0))
        marks.add(goal.add(way.scale(-0.1)).add(0.0, 2.6, 0.0))
        marks.add(Vec3(goal.x, floor.y, goal.z))
        Road(marks).also { road = it }
    }

    /** Сколько прошла голова. */
    private fun gone(t: Double): Double {
        val road = road()
        val run = ((t - hit) / (land - 12.0 - hit)).coerceIn(0.0, 1.0)
        // Выскакивает быстро, к вершине замедляется, пятится и бьёт
        val out = rest * (1 - Math.pow(1 - run, 1.5)) - 0.9 * smooth(land - 12.0, land - 4.0, t)
        return Mth.lerp(Math.pow(((t - land + 4) / 4).coerceIn(0.0, 1.0), 1.6), out, road.length) + (t - land).coerceAtLeast(0.0) * 1.7
    }

    private fun place(d: Double, t: Double): Vec3 {
        val road = road()
        val along = road.at((d + 0.2).coerceAtMost(road.length)).subtract(road.at(d - 0.2)).normalize()
        val sway = 0.2 * sin(d * 1.1 - t * 0.55) * smooth(0.0, 3.0, d) * smooth(0.0, 2.5, road.length - d)
        return road.at(d).add(along.cross(UP).scale(sway))
    }

    fun head(t: Double): Vec3 = if (t < hit) BossBones.chest(boss).at else place(gone(t).coerceAtMost(road().length), t)

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val blast = t - land
        scar.draw(pen, t)
        pillar(pen, floor, blast, PULSE, 1.5, 9.0)
        burst(pen, middle(target, partial), blast, 5.0, t * 0.1) { if (it == 0) PULSE else RIM }
        debris(pen, floor, 1.8, 44, 1.4, 0.24, blast, phase) { if (it % 3 == 0) SCALE else if (it % 3 == 1) PALE else HORN }
        if (t < hit) return gather(pen, t)
        val road = road()
        val front = gone(t)
        val back = (front - BODY).coerceAtLeast(0.0)
        if (back >= road.length) return
        val step = 0.5
        var d = Math.ceil(back / step) * step
        // Пока хвост в пасти, начало тела держится за неё
        val pull = if (front < BODY + 2) BossBones.chest(boss).at.subtract(road.at(0.0)) else Vec3.ZERO
        fun spot(s: Double) = place(s, t).add(pull.scale(1 - smooth(0.0, 5.0, s)))
        while (d < minOf(front, road.length)) {
            val next = minOf(d + step, front, road.length)
            val from = spot(d)
            val to = spot(next)
            val left = front - d
            val width = 0.98 * smooth(-0.8, 5.0, BODY - left) * Mth.lerp(smooth(0.0, 2.5, left), 0.8, 1.0) * (1 + 0.06 * sin(d * 1.6 - t * 0.9))
            val along = to.subtract(from)
            if (along.lengthSqr() > 1e-5 && width > 0.04) {
                val way = along.normalize()
                val out = way.cross(UP).normalize().cross(way).normalize()
                pen.lightAt(from)
                val index = (d / step).toInt()
                // Два бруска крест-накрест делают тело круглым
                pen.bar(from, to.add(way.scale(0.06)), out, width, width * 0.66, index * 0.25f, SCALE)
                pen.bar(from, to.add(way.scale(0.05)), out, width * 0.7, width * 0.94, index * 0.25f, SCALE)
                // По телу к голове бегут обручи силы; брюхо светится
                val glow = 1 - Math.abs(Mth.frac(d / 5.0 - t * 0.12) - 0.5) * 9
                if (glow > 0) pen.bar(from, from.add(way.scale(0.22)), out, width * (1.02 + 0.12 * glow), width * (0.98 + 0.12 * glow), 0f, PULSE)
                pen.bar(from.subtract(out.scale(width * 0.44)), to.subtract(out.scale(width * 0.44)), out, width * 0.42, width * 0.12, 0f, RIM)
                val size = width * clear(from, 1.6)
                if (size > 0.2) pen.gem(from.add(out.scale(width * 0.55)).subtract(way.scale(width * 0.1)), out.subtract(way.scale(0.7)).normalize(), size * 0.85, size * 0.34, 0.0, HORN)
            }
            d += step
        }
        if (front < road.length) skull(pen, front, t)
    }

    /** Чешуя стягивается из воздуха в пасть. */
    private fun gather(pen: Pen, t: Double) {
        val mouth = BossBones.chest(boss)
        val grown = smooth(2.0, hit - 4.0, t)
        val at = mouth.at.add(mouth.way.scale(0.35))
        pen.lightAt(at)
        pen.ball(at, 0.52 * grown * (1 + 0.1 * sin(t * 2.1)), t * 0.3, PULSE)
        val (side, up) = frame(mouth.way)
        for (k in 0 until 3) {
            fun out(q: Double): Vec3 {
                val angle = phase + k * 2 * PI / 3 + q * 3.6 - t * 0.34
                return side.scale(cos(angle)).add(up.scale(sin(angle)))
            }
            val head = smooth(1.0 + k * 3, 9.0 + k * 3, t)
            val tail = smooth(hit - 9.0, hit + 0.0, t)
            ribbon(pen, 14, tail * head, head, 0.42, 0.24, SCALE, { mouth.way }) { q -> at.add(out(q).scale(2.9 * Math.pow(1 - q, 1.2))).add(mouth.way.scale(0.9 * sin(PI * q))) }
        }
        for (k in 0..1) {
            val q = Mth.frac(t * 0.09 + k * 0.5)
            wheel(pen, at, mouth.way, 2.4 * (1 - q), 0.2 * sin(PI * q) * grown, 0.08, t * 0.1, RIM)
        }
    }

    /** Голова змея из кубов, как у самого дракона: череп, морда, челюсть, рога и глаза. */
    private fun skull(pen: Pen, front: Double, t: Double) {
        val at = place(front, t)
        val road = road()
        val near = clear(at, 2.0)
        if (near < 0.1) return
        val goal = middle(target, 1f)
        var way = road.at(front + 0.01).subtract(road.at(front - 0.8)).normalize()
        // Встав над целью, смотрит на неё
        way = way.lerp(goal.subtract(at).normalize(), 0.9 * smooth(land - 17.0, land - 9.0, t)).normalize()
        val side = way.cross(UP).normalize()
        val up = side.cross(way)
        val k = 1.25 * near * smooth(-1.0, 4.0, t - hit)
        fun spot(f: Double, s: Double, u: Double) = at.add(way.scale(f * k)).add(side.scale(s * k)).add(up.scale(u * k))
        fun cube(center: Vec3, along: Vec3, f: Double, s: Double, u: Double, row: Int) = pen.box(center, along.scale(f * k), side.scale(s * k), along.cross(side).scale(u * k), 0f, row)
        pen.lightAt(at.add(0.0, 0.5, 0.0))
        val open = 0.35 + 0.55 * smooth(land - 12.0, land - 6.0, t) + 0.12 * sin(t * 0.8)
        cube(spot(0.25, 0.0, 0.05), way, 0.5, 0.48, 0.42, SCALE)
        cube(spot(1.05, 0.0, 0.0), way, 0.42, 0.35, 0.18, SCALE)
        cube(spot(1.3, 0.0, 0.24), way, 0.1, 0.22, 0.08, HORN)
        val down = way.scale(cos(open)).subtract(up.scale(sin(open)))
        cube(spot(0.55, 0.0, -0.3).add(down.scale(0.45 * k)), down, 0.46, 0.33, 0.1, SCALE)
        pen.ball(spot(0.6, 0.0, -0.18), 0.24 * k * (1 + 0.6 * smooth(land - 12.0, land - 6.0, t)), t * 0.4, PULSE)
        for (hand in intArrayOf(-1, 1)) {
            pen.gem(spot(-0.45, hand * 0.38, 0.6), way.scale(-1.0).add(up.scale(0.55)).add(side.scale(hand * 0.3)).normalize(), 1.25 * k, 0.3 * k, 0.0, HORN)
            cube(spot(0.62, hand * 0.44, 0.16), way, 0.13, 0.07, 0.08, PULSE)
            pen.gem(spot(1.3, hand * 0.26, -0.28), up.scale(-1.0), 0.34 * k, 0.14 * k, 0.0, HORN)
        }
    }

    companion object {
        /** Длина змея в блоках. */
        const val BODY = 17.0
    }
}

/**
 * Огнемёт: из пасти бьёт тонкая струя и держит цель в огненных витках. Струя обрывается, дракон вдыхает, и к [land]
 * на цель обрушивается конус пламени с лиловой каймой. На камне остаётся тлеющее пятно. У драконьих атак огонь лиловый.
 */
class BlazeShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int, violet: Boolean) : Shape(boss, land + 50, Sheet.DRAGON) {
    private val hot = if (violet) PULSE else FLARE
    private val phase = boss.random.nextDouble() * 6
    private val floor = ground(target.position(), target)
    private val scar = Stain(floor, 4.0, 60, phase, hit + 8.0, end.toDouble(), EMBERS)

    private fun mouth() = BossBones.chest(boss).let { it.at.add(it.way.scale(0.15)) }

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val blast = t - land
        val mouth = mouth()
        val goal = middle(target, partial)
        scar.draw(pen, t)
        pillar(pen, floor, blast, hot, 1.7, 7.0)
        burst(pen, goal, blast, 4.6, t * 0.1) { if (it == 0) hot else RIM }
        debris(pen, floor, 1.6, 34, 1.3, 0.22, blast, phase) { if (it % 3 == 0) PALE else EMBERS }
        smoulder(pen, t)
        if (t < hit) return kindle(pen, mouth, t)
        jet(pen, mouth, goal, t)
        coils(pen, goal, t)
        cone(pen, mouth, goal, t)
    }

    /** Язычки пламени закручиваются в пасть, между челюстями растёт огненный ком. */
    private fun kindle(pen: Pen, mouth: Vec3, t: Double) {
        val way = BossBones.chest(boss).way
        val (side, up) = frame(way)
        val grown = smooth(2.0, hit - 3.0, t)
        pen.lightAt(mouth)
        pen.ball(mouth, 0.5 * grown * (1 + 0.12 * sin(t * 2.3)), t * 0.4, hot)
        for (i in 0 until 14) {
            val q = Mth.frac(t * 0.07 + seed(i))
            val angle = phase + i * 2.4 + q * 3.2
            val out = side.scale(cos(angle)).add(up.scale(sin(angle)))
            pen.gem(mouth.add(out.scale(2.6 * (1 - q))).add(way.scale(0.7 * sin(PI * q))), out.add(way.scale(0.6)).normalize(), 0.75 * sin(PI * q) * grown, 0.3 * sin(PI * q) * grown, t * 0.2 + i, if (i % 3 == 0) RIM else hot)
        }
        for (k in 0..1) {
            val q = Mth.frac(t * 0.08 + k * 0.5)
            wheel(pen, mouth, way, 2.2 * (1 - q), 0.18 * sin(PI * q) * grown, 0.08, -t * 0.1, RIM)
        }
    }

    private fun jet(pen: Pen, mouth: Vec3, goal: Vec3, t: Double) {
        val head = smooth(hit - 1.0, hit + 5.0, t)
        val tail = smooth(land - 14.0, land - 8.0, t)
        if (head - tail < 0.02) return
        val way = goal.subtract(mouth).normalize()
        val (side, up) = frame(way)
        val wide = 0.3 + 0.1 * smooth(hit + 5.0, hit + 16.0, t)
        fun line(s: Double) = mouth.lerp(goal, s).add(up.scale(0.12 * sin(s * 9 - t * 1.3))).add(side.scale(0.12 * cos(s * 8 - t * 1.1)))
        ribbon(pen, 14, tail, head, wide * (1.5 + 0.15 * sin(t * 2.7)), wide * 1.2, hot, { up }, ::line)
        for (k in 0..2) {
            fun out(s: Double): Vec3 {
                val angle = phase + k * 2 * PI / 3 + s * 13 - t * 0.95
                return side.scale(cos(angle)).add(up.scale(sin(angle)))
            }
            ribbon(pen, 26, tail, head, 0.24, 0.1, if (k == 0) hot else RIM, ::out) { s -> line(s).add(out(s).scale(0.3 + 0.38 * s)) }
        }
        for (i in 0 until 18) {
            val s = Mth.frac(t * 0.085 + seed(i))
            if (s > head || s < tail) continue
            val angle = i * 2.4 + s * 5
            chunk(pen, line(s).add(side.scale(cos(angle)).add(up.scale(sin(angle))).scale(0.15 + 0.5 * s)), 0.12 + 0.2 * s, t * 0.3 + i, if (i % 3 == 0) RIM else hot)
        }
    }

    /** Огонь обвивает цель; в тишине он прижимается к ней и темнеет до лилового. */
    private fun coils(pen: Pen, goal: Vec3, t: Double) {
        val grown = smooth(hit + 4.0, hit + 16.0, t) * (1 - smooth(land - 3.0, land - 0.5, t))
        if (grown < 0.03) return
        val hush = smooth(land - 14.0, land - 8.0, t)
        val wrap = (target.bbWidth / 2 + 0.65).coerceIn(0.9, 2.3) * (1 - 0.25 * hush)
        val tall = (target.bbHeight + 0.8).coerceIn(1.4, 3.6)
        for (k in 0 until 5) {
            fun out(q: Double): Vec3 {
                val angle = phase + k * 2 * PI / 5 + q * 4.2 - t * (0.42 - 0.2 * hush)
                return Vec3(sin(angle), 0.0, cos(angle))
            }
            ribbon(pen, 15, 0.0, grown, (0.42 - 0.18 * hush) * grown, 0.12, if (k % 2 == 0 && hush < 0.6) hot else RIM, ::out) { q ->
                Vec3(goal.x, floor.y + 0.1 + tall * q, goal.z).add(out(q).scale(wrap * (1.15 - 0.55 * q)))
            }
        }
    }

    /** Полный выдох: комья огня летят конусом, внутри горячие, по краю лиловые. */
    private fun cone(pen: Pen, mouth: Vec3, goal: Vec3, t: Double) {
        val start = land - 4.0
        if (t < start || t > land + 17) return
        val far = goal.distanceTo(mouth)
        val way = goal.subtract(mouth).normalize()
        val (side, up) = frame(way)
        val stop = land + 9.0
        val speed = 1 / 5.0
        fun wide(s: Double) = 0.25 + 2.3 * Math.pow(s, 1.2)
        for (i in 0 until 110) {
            val since = (t - start) * speed - seed(i, 29)
            if (since < 0) continue
            val s = Mth.frac(since)
            // Вылетевшие после конца выдоха не рисуются
            if (t - s / speed > stop) continue
            val rim = Math.sqrt(seed(i, 17))
            val angle = i * 2.39996 + s * 1.6
            val at = mouth.add(way.scale(far * 1.18 * s)).add(side.scale(cos(angle)).add(up.scale(sin(angle))).scale(wide(s) * rim))
            if (at.y < floor.y) continue
            val size = (0.16 + 0.52 * s) * (1 - smooth(0.82, 1.0, s)) * (1.15 - 0.3 * rim)
            chunk(pen, at, size, t * 0.35 + i, if (rim > 0.86) RIM else hot, 1.0)
        }
        val shown = smooth(start, start + 3.0, t)
        val ended = smooth(stop, stop + 5.0, t)
        for (k in 0 until 9) {
            fun out(s: Double): Vec3 {
                val angle = phase + k * 2 * PI / 9 + s * 1.5 + t * 0.28
                return side.scale(cos(angle)).add(up.scale(sin(angle)))
            }
            // Кайма лиловая, сердцевина горячая
            val rim = if (k % 3 == 0) 1.0 else 0.4 + 0.12 * (k % 3)
            ribbon(pen, 12, ended, shown, if (k % 3 == 0) 0.4 else 0.85, 0.16, if (k % 3 == 0) RIM else hot, ::out) { s -> mouth.add(way.scale(far * s)).add(out(s).scale(wide(s) * rim)) }
        }
        for (k in 0..3) {
            val s = Mth.frac((t - start) * 0.14 + k * 0.25)
            if (t - s / 0.14 > stop || (t - start) * 0.14 < s) continue
            wheel(pen, mouth.add(way.scale(far * s)), way, wide(s) * 1.1, 0.4 * (1 - s * 0.5), 0.12, t * 0.2, if (k % 2 == 0) RIM else hot, 20)
        }
    }

    /** Пятно тлеет: огоньки сперва рыжие, под конец лиловые. */
    private fun smoulder(pen: Pen, t: Double) {
        for (i in 0 until 22) {
            val far = 0.7 + 3.1 * Math.sqrt(seed(i, 23))
            val angle = phase + i * 2.4
            val tall = (0.5 + 0.8 * seed(i, 11)) * smooth(land + 1.0 + far, land + 5.0 + far, t) * (1 - smooth(end - 18.0 + 8 * seed(i), end - 8.0 + 8 * seed(i), t))
            val at = floor.add(sin(angle) * far, 0.0, cos(angle) * far)
            flame(pen, at, tall * clear(at, 1.6), t, i, if (i % 4 == 0 || t > end - 20 + 8 * seed(i, 5)) RIM else hot)
        }
    }
}

/**
 * Психика: дракон рождает взглядом три кристалла Края и ставит вокруг цели. На [hit] лучи из глаз зажигают их, между
 * ними натягивается сеть. Кристаллы разгоняются, замирают и на [land] сходятся в одну точку.
 */
class CrystalsShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 46, Sheet.DRAGON) {
    private val phase = boss.random.nextDouble() * 2 * PI
    private val floor = ground(target.position(), target)
    private val scar = Stain(floor, 3.2, 40, phase, land - 1.0, end.toDouble(), EMBERS)
    private val wide = (target.bbWidth / 2 + 2.2).coerceIn(2.6, 3.4)

    private fun hush(t: Double) = smooth(land - 12.0, land - 8.0, t)

    /** Место кристалла [k]. */
    fun crystal(k: Int, t: Double, partial: Float): Vec3 {
        val goal = middle(target, partial)
        val spun = (t.coerceAtMost(land - 8.0) - hit).coerceAtLeast(0.0)
        val angle = phase + k * 2 * PI / 3 + t.coerceAtMost(land - 8.0) * 0.03 + spun * spun * 0.0062
        val radius = (wide + 0.7 * smooth(land - 12.0, land - 5.0, t)) * (1 - Math.pow(((t - land + 5) / 5).coerceIn(0.0, 1.0), 1.7))
        val rest = goal.add(sin(angle) * radius, 0.35 + 0.22 * sin(t * 0.2 + k * 2) * (1 - hush(t)), cos(angle) * radius)
        val fly = smooth(2.0 + k * 4, 15.0 + k * 4, t)
        if (fly >= 1) return rest
        val eyes = BossBones.eyes(boss)
        val from = eyes[0].lerp(eyes[1], k / 2.0)
        return curve(from, from.lerp(rest, 0.5).add(0.0, 2.4, 0.0), rest, fly)
    }

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val blast = t - land
        val goal = middle(target, partial)
        scar.draw(pen, t)
        pillar(pen, floor, blast, PULSE, 1.5, 9.0)
        for (k in 0..2) {
            val angle = phase + k * 2 * PI / 3
            pillar(pen, floor.add(sin(angle) * 2.2, 0.0, cos(angle) * 2.2), blast - 2 - k * 2, RIM, 0.7, 6.0, 12.0)
        }
        burst(pen, goal, blast, 5.2, t * 0.1) { if (it == 0) PULSE else PINK }
        debris(pen, floor, 2.0, 52, 1.45, 0.22, blast, phase) { if (it % 4 == 0) PALE else if (it % 4 == 1) HORN else PINK }
        if (blast >= 0) return
        val eyes = BossBones.eyes(boss)
        val quiet = hush(t)
        // Глаза разгораются
        val stare = smooth(2.0, hit - 2.0, t) * (1 - quiet)
        for (eye in eyes) pen.ball(eye, 0.2 * stare * (1 + 0.15 * sin(t * 2.2)), t * 0.3, PULSE)
        val places = (0..2).map { crystal(it, t, partial) }
        // Пока кристаллы летят, взгляд тянет их; на hit лучи вспыхивают и держат
        val lit = smooth(hit - 1.0, hit + 3.0, t)
        for ((eye, k) in listOf(0 to 0, 0 to 1, 1 to 1, 1 to 2)) {
            val from = eyes[eye]
            val reach = smooth(3.0 + k * 4, 8.0 + k * 4, t)
            val width = (0.07 + 0.2 * lit * (1 + 0.15 * sin(t * 2.6 + k))) * (1 - quiet)
            if (reach < 0.02 || width < 0.03) continue
            val (a, _) = frame(places[k].subtract(from).normalize())
            ribbon(pen, 12, 0.0, reach, width * 1.9, width * 0.5, RIM, { a }) { s -> from.lerp(places[k], s) }
            ribbon(pen, 12, 0.0, reach, width * 0.7, width * 0.9, PULSE, { a }) { s -> from.lerp(places[k], s) }
        }
        // Сеть между кристаллами и нити к цели
        val net = smooth(hit + 2.0, hit + 9.0, t) * (1 - smooth(land - 2.0, land - 0.5, t))
        if (net > 0.03) for (k in 0..2) {
            val next = places[(k + 1) % 3]
            ribbon(pen, 9, 0.5 - net / 2, 0.5 + net / 2, 0.2, 0.1, RIM, { UP }) { s -> places[k].lerp(next, s).add(0.0, 0.18 * sin(s * 12 + t * 1.2) * sin(PI * s), 0.0) }
            for (twin in 0..1) ribbon(pen, 9, 0.0, net, 0.15, 0.08, if (twin == 0) PULSE else PINK, { UP }) { s ->
                places[k].lerp(goal, s).add(0.0, (0.5 - 0.35 * quiet) * sin(s * 8 - t * 0.9 + twin * PI) * sin(PI * s), 0.0)
            }
        }
        // Руны кольцами вокруг цели
        val held = smooth(hit + 6.0, hit + 14.0, t) * (1 - smooth(land - 3.0, land - 0.5, t))
        val ring = (maxOf(target.bbWidth, target.bbHeight) * 0.5 + 0.7).coerceIn(1.1, 2.3) * (1 - 0.2 * quiet)
        for (k in 0..2) wheel(pen, goal, Vec3(sin(k * 2.1 + t * 0.07), 0.9, cos(k * 2.1 + t * 0.07)).normalize(), ring * (1 + 0.1 * k), 0.34 * held, 0.07, t * (if (k == 1) -0.12 else 0.12), PINK, 16)
        rays(pen, goal, (ring + 1.2) * smooth(land - 16.0, land - 7.0, t) * (1 - smooth(land - 3.0, land - 0.5, t)), 11, phase + t * 0.04, PULSE)
    }

    override fun models(buffers: MultiBufferSource, stack: PoseStack, t: Double, partial: Float) {
        if (t >= land) return
        val model = MODEL ?: Minecraft.getInstance().entityModels.bakeLayer(ModelLayers.END_CRYSTAL).also { MODEL = it }
        val buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE))
        for (k in 0..2) {
            val at = crystal(k, t, partial)
            val size = (1.95 * smooth(2.0 + k * 4, 13.0 + k * 4, t) * (1 + 0.12 * smooth(hit - 1.0, hit + 2.0, t)) * clear(at, 1.8)).toFloat()
            if (size < 0.05f) continue
            val spun = (t - hit).coerceIn(0.0, land - 8.0 - hit)
            val turn = ((t * 0.12 + spun * spun * 0.012) + k).toFloat()
            stack.pushPose()
            stack.translate(at.x, at.y, at.z)
            stack.scale(size, size, size)
            fun part(name: String) = model.getChild(name).render(stack, buffer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY)
            stack.mulPose(Axis.YP.rotation(turn))
            stack.mulPose(TILT)
            part("glass")
            for (inner in listOf("glass", "cube")) {
                stack.scale(0.875f, 0.875f, 0.875f)
                stack.mulPose(TILT)
                stack.mulPose(Axis.YP.rotation(turn))
                part(inner)
            }
            stack.popPose()
        }
    }

    companion object {
        private val TEXTURE: ResourceLocation = ResourceLocation.withDefaultNamespace("textures/entity/end_crystal/end_crystal.png")
        private val TILT = Quaternionf().setAngleAxis(PI.toFloat() / 3, 0.70710677f, 0f, 0.70710677f)
        private var MODEL: ModelPart? = null
    }
}

/**
 * Световая пушка: у груди дракона стальные плиты собираются вокруг лилового ядра. На [hit] он швыряет шар по дуге;
 * над целью плиты раскрываются и слепят её светом, захлопываются, и на [land] шар падает. Остаётся лужа дыхания дракона.
 */
class CometShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 50, Sheet.DRAGON) {
    private val phase = boss.random.nextDouble() * 6
    private val floor = ground(target.position(), target)
    private val puddle = Stain(floor, 4.0, 60, phase, land - 1.0, end + 1.0, BREATH)
    private var launch: Vec3? = null

    private fun held(): Vec3 = BossBones.chest(boss).let { it.at.add(it.way.scale(0.9)) }

    private fun above(partial: Float): Vec3 = middle(target, partial).add(0.0, target.bbHeight / 2.0 + 3.3, 0.0)

    fun at(t: Double, partial: Float): Vec3 {
        if (t < hit) return held()
        val from = launch ?: held().also { launch = it }
        val top = above(partial)
        if (t < hit + FLIGHT) return curve(from, from.lerp(top, 0.45).add(0.0, 3.6, 0.0), top, 1 - Math.pow(1 - (t - hit) / FLIGHT, 1.4))
        // Перед падением чуть подскакивает
        val drop = Math.pow(((t - land + 4) / 4).coerceIn(0.0, 1.0), 1.8)
        val hover = top.add(0.0, 0.12 * sin(t * 0.4) + 0.7 * smooth(land - 9.0, land - 4.0, t), 0.0)
        return hover.lerp(Vec3(top.x, floor.y + 0.5, top.z), drop)
    }

    /** Насколько раскрыты плиты. */
    private fun open(t: Double) = smooth(hit + FLIGHT + 0.0, hit + FLIGHT + 6.0, t) * (1 - smooth(land - 11.0, land - 8.0, t))

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val blast = t - land
        puddle.draw(pen, t)
        pillar(pen, floor, blast, PULSE, 1.6, 9.0)
        burst(pen, middle(target, partial), blast, 5.0, t * 0.1) { if (it == 0) PULSE else RIM }
        debris(pen, floor, 1.4, 34, 1.5, 0.3, blast, phase) { if (it % 4 == 0) PALE else if (it % 4 == 1) BREATH else PLATE }
        splash(pen, blast)
        fumes(pen, t)
        if (blast >= 0) return
        val at = at(t, partial)
        val near = clear(at, 1.8)
        val open = open(t)
        val core = smooth(1.0, hit - 8.0, t)
        val radius = 0.92 * near
        pen.lightAt(at)
        pen.ball(at, radius * (0.62 + 0.16 * open) * core * (1 + 0.07 * sin(t * 2.4)), t * 0.3, PULSE)
        val spin = t * 0.09 + (t - hit).coerceIn(0.0, FLIGHT.toDouble()) * 0.35
        for (i in 0 until 14) {
            val out = spread(i, 14, spin)
            // Плиты слетаются по очереди; раскрываясь, отходят и повисают
            val come = smooth(3.0 + i * 0.8, 10.0 + i * 0.8, t)
            if (come < 0.03) continue
            val away = radius * (0.92 + 0.85 * open) + 2.6 * (1 - come)
            val (a, b) = frame(out)
            val half = radius * 0.47 * come
            pen.box(at.add(out.scale(away)), a.scale(half), b.scale(half), a.cross(b).scale(half * 0.32), (i % 2) * 0.5f, PLATE)
        }
        val goal = middle(target, partial)
        if (t in hit + 1.0..hit + FLIGHT + 8.0) {
            // След дуги
            val head = ((t - hit) / FLIGHT).coerceIn(0.0, 1.0)
            val tail = smooth(hit + 7.0, hit + FLIGHT + 7.0, t)
            for (k in 0..2) {
                fun out(s: Double): Vec3 = Vec3(cos(k * 2.1 + s * 10 - t * 0.4), sin(k * 2.1 + s * 10 - t * 0.4), 0.0)
                ribbon(pen, 22, tail * head, head, 0.34, 0.12, if (k == 0) PULSE else RIM, ::out) { s -> at(hit + s * (FLIGHT - 0.01), partial).add(out(s).scale(0.5 * smooth(0.0, 0.2, s))) }
            }
        }
        if (open < 0.03) return
        // Пасть держит шар нитью света, из щелей бьют лучи, вниз падает сноп
        val mouth = BossBones.chest(boss).at
        ribbon(pen, 16, 0.0, 1.0, 0.16 * open, 0.1, RIM, { UP }) { s -> mouth.lerp(at, s).add(0.0, 1.3 * sin(PI * s) + 0.12 * sin(s * 14 - t * 1.4), 0.0) }
        rays(pen, at, 3.2 * open, 13, phase + t * 0.06, PULSE, 0.14)
        val wrap = (target.bbWidth / 2 + 0.6).coerceIn(0.9, 2.2)
        for (i in 0 until 8) {
            val angle = phase + i * PI / 4 + t * 0.1
            val out = Vec3(sin(angle), 0.0, cos(angle))
            pen.lightAt(at)
            pen.bar(at.add(out.scale(radius * 0.4)), Vec3(goal.x, floor.y + 0.1, goal.z).add(out.scale(wrap)), out, 0.3 * open, 0.07, i * 0.25f, if (i % 2 == 0) PULSE else RIM)
        }
        wheel(pen, Vec3(goal.x, floor.y + 0.12, goal.z), UP, wrap * 1.15, 0.12, 0.3 * open, t * 0.1, PULSE, 20)
    }

    /** Стена дыхания, которую выбивает шар. */
    private fun splash(pen: Pen, age: Double) {
        if (age < 0 || age > 22) return
        val sides = 24
        fun point(i: Int, s: Double): Vec3 {
            val angle = phase + i % sides * 2 * PI / sides
            val tall = (1.6 + 0.8 * sin(i % sides * 2 * PI * 5 / sides) + 0.4 * (i % 2)) * sin(PI * age / 22)
            return floor.add(Vec3(cos(angle), 0.0, sin(angle)).scale(1.0 + age * 0.12 + s * s * 1.2)).add(0.0, 0.03 + tall * s, 0.0)
        }
        for (i in 0 until sides) {
            if (clear(point(i, 0.5), 3.6) < 0.1) continue
            pen.lightAt(point(i, 0.5))
            for (k in 0 until 4) pen.quad(point(i, k / 4.0), point(i + 1, k / 4.0), point(i + 1, (k + 1) / 4.0), point(i, (k + 1) / 4.0), i * 0.25f, 0.25f, BREATH, k * 0.25f, (k + 1) * 0.25f)
            chunk(pen, point(i, 1.0), 0.2 * smooth(0.0, 3.0, age) * (1 - smooth(16.0, 22.0, age)), age * 0.15 + i, BREATH)
        }
    }

    /** Из лужи поднимаются клубы. */
    private fun fumes(pen: Pen, t: Double) {
        val shown = smooth(land + 4.0, land + 10.0, t) * (1 - smooth(end - 16.0, end - 4.0, t))
        if (shown < 0.03) return
        for (i in 0 until 16) {
            val q = Mth.frac(t * 0.035 + seed(i))
            val angle = phase + i * 2.4 + q
            val far = 3.2 * Math.sqrt(seed(i, 19))
            chunk(pen, floor.add(sin(angle) * far, 0.1 + 1.5 * q, cos(angle) * far), 0.24 * sin(PI * q) * shown, t * 0.08 + i, if (i % 4 == 0) RIM else BREATH)
        }
    }

    companion object {
        /** Сколько тиков шар летит до места над целью. */
        const val FLIGHT = 13
    }
}
