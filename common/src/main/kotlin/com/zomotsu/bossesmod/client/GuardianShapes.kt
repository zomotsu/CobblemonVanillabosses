package com.zomotsu.bossesmod.client

import com.zomotsu.bossesmod.client.SolidEffects.BEAM
import com.zomotsu.bossesmod.client.SolidEffects.FOAM
import com.zomotsu.bossesmod.client.SolidEffects.FROST
import com.zomotsu.bossesmod.client.SolidEffects.GAZE
import com.zomotsu.bossesmod.client.SolidEffects.GEM
import com.zomotsu.bossesmod.client.SolidEffects.ICE
import com.zomotsu.bossesmod.client.SolidEffects.PRISM
import com.zomotsu.bossesmod.client.SolidEffects.Pen
import com.zomotsu.bossesmod.client.SolidEffects.Shape
import com.zomotsu.bossesmod.client.SolidEffects.Sheet
import com.zomotsu.bossesmod.client.SolidEffects.WATER
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.client.Minecraft
import net.minecraft.util.FastColor
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.Interaction
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// Геометрия атак Древнего стража: призмарин, вода и лёд

private val UP = Vec3(0.0, 1.0, 0.0)

/** Столб света, который удар выбивает вверх из цели; [age] — тиков после удара. */
private fun column(pen: Pen, goal: Vec3, age: Double, row: Int) {
    if (age < 0 || age > 12) return
    val wide = 1.1 * smooth(0.0, 1.5, age) * (1 - smooth(3.0, 12.0, age))
    val tall = 7.0 * smooth(0.0, 4.0, age)
    if (wide < 0.02 || tall < 0.1) return
    pen.lightAt(goal)
    for (i in 0 until 6) {
        val turn = Vec3(cos(age * 0.2), 0.0, sin(age * 0.2))
        pen.bar(goal.add(0.0, tall * i / 6 - 1, 0.0), goal.add(0.0, tall * (i + 1) / 6 - 1, 0.0), turn, wide, wide, i * 0.25f, row)
    }
}

/** Направления, равномерно раскиданные по шару. */
private fun scattered(i: Int, count: Int): Vec3 {
    val y = 1 - 2 * (i + 0.5) / count
    val flat = Math.sqrt(1 - y * y)
    return Vec3(cos(i * 2.39996) * flat, y, sin(i * 2.39996) * flat)
}

/**
 * Луч: холод бежит с шипов в глаз, с [hit] глаз держит луч на цели. Лёд растёт по ней снизу вверх и на [land]
 * лопается.
 */
class FreezeShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int, private val ice: Boolean) :
    Shape(boss, land + 50, Sheet.GUARDIAN) {
    private val phase = boss.random.nextDouble() * 2 * PI
    private val floor = ground(target.position(), target)
    private val frost = Stain(floor, 3.2, 40, phase, hit + 1.0, end.toDouble(), FROST)

    /** Кромка льда на цели. */
    fun front(): Vec3 {
        val angle = boss.random.nextDouble() * 2 * PI
        val radius = target.bbWidth / 2 + 0.4
        return target.position().add(sin(angle) * radius, (target.bbHeight + 0.4) * grown(age.toDouble()), cos(angle) * radius)
    }

    private fun grown(t: Double) = smooth(hit + 2.0, hit + HOLD + 1.0, t)

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val eye = BossBones.chest(boss).at
        pen.lightAt(eye)
        threads(pen, eye, t)
        val goal = middle(target, partial)
        val shown = smooth(hit - 0.5, hit + 1.5, t)
        val open = shown * (1 - smooth(hit + HOLD - 2.0, hit + HOLD + 2.0, t))
        if (open > 0.02) {
            val end = eye.lerp(goal, shown)
            val (side, up) = frame(goal.subtract(eye).normalize())
            val wide = 0.55 * open * (1 + 0.15 * sin(t * 2.7))
            val pieces = 12
            for (i in 0 until pieces) {
                val turn = side.scale(cos(t * 0.5)).add(up.scale(sin(t * 0.5)))
                pen.bar(eye.lerp(end, i / pieces.toDouble()), eye.lerp(end, (i + 1.0) / pieces), turn, wide, wide, i * 0.25f - (t * 0.12).toFloat(), BEAM)
            }
            for (k in 0..1) {
                fun out(s: Double): Vec3 {
                    val angle = k * PI + s * 14 - t * 0.8
                    return side.scale(cos(angle)).add(up.scale(sin(angle)))
                }
                ribbon(pen, 34, 0.0, 1.0, 0.17 * open, 0.07, if (ice) ICE else WATER, ::out) { s -> eye.lerp(end, s).add(out(s).scale((0.5 + 0.35 * s) * open)) }
            }
        }
        if (ice) ice(pen, t) else if (t > hit) frost.draw(pen, t)
    }

    private fun threads(pen: Pen, eye: Vec3, t: Double) {
        BossBones.spikes(boss).forEachIndexed { i, spike ->
            val head = smooth(i * 1.1 + 1, i * 1.1 + 6, t)
            val tail = smooth(hit - 5.0, hit - 1.0, t)
            if (head - tail < 0.02) return@forEachIndexed
            val bend = spike.at.lerp(eye, 0.5).add(spike.way.scale(0.7))
            ribbon(pen, 8, tail, head, 0.1, 0.06, BEAM, { UP }) { s -> curve(spike.at, bend, eye.add(BossBones.chest(boss).way.scale(0.1)), s) }
        }
    }

    private fun ice(pen: Pen, t: Double) {
        frost.draw(pen, t)
        val grown = grown(t)
        if (grown < 0.02) return
        val radius = (target.bbWidth / 2 + 0.65).coerceIn(0.8, 2.3)
        val tall = (target.bbHeight + 0.45).coerceIn(1.3, 3.6)
        val center = Vec3(target.x, floor.y, target.z)
        val sides = 8
        pen.lightAt(center.add(0.0, 1.0, 0.0))
        if (t >= land) return shards(pen, center, radius, tall, t - land)
        // Перед тем как лопнуть, глыба дрожит
        val shiver = 0.05 * smooth(land - 12.0, land.toDouble(), t) * sin(t * 5)
        // Гранёная глыба: два яруса граней, верхний уже
        for (tier in 0..1) for (i in 0 until sides) {
            val part = smooth(tier * 0.45, tier * 0.45 + 0.55, grown)
            if (part < 0.02) continue
            fun rim(k: Int, high: Double): Vec3 {
                val angle = phase + 2 * PI * k / sides
                val narrow = radius * (1 - 0.42 * Math.pow(high / tall, 2.0))
                return center.add(sin(angle) * narrow + shiver, high, cos(angle) * narrow)
            }
            val low = tier * tall * 0.5
            val high = low + tall * 0.5 * part
            pen.quad(rim(i, low), rim(i + 1, low), rim(i + 1, high), rim(i, high), i * 0.5f, 0.5f, ICE)
            // Трещины ползут снизу вверх, когда всё уже стихло
            val split = smooth(land - 13.0 + i % 3 * 2, land - 2.0, t)
            if (split < 0.03) continue
            val out = Vec3(sin(phase + 2 * PI * (i + 0.5) / sides), 0.0, cos(phase + 2 * PI * (i + 0.5) / sides))
            fun joint(k: Int) = rim(i, low + (high - low) * k / 4 * split).lerp(rim(i + 1, low + (high - low) * k / 4 * split), if (k % 2 == i % 2) 0.28 else 0.72).add(out.scale(0.03))
            for (k in 0 until 4) pen.bar(joint(k), joint(k + 1), out, 0.07, 0.03, k * 0.25f, BEAM)
        }
        // Толстые глыбы лезут из земли и заваливаются наружу
        for (i in 0 until 9) {
            val part = smooth(i % 3 * 0.18, i % 3 * 0.18 + 0.45, grown)
            if (part < 0.03) continue
            val angle = phase + i * 2 * PI / 9
            val out = Vec3(sin(angle), 0.0, cos(angle))
            val side = Vec3(out.z, 0.0, -out.x)
            val high = tall * (0.24 + 0.09 * (i * 5 % 4)) * part
            val axis = UP.add(out.scale(0.3 + 0.1 * (i % 3))).normalize()
            val place = center.add(out.scale(radius + 0.2 + shiver)).add(axis.scale(high * 0.85))
            // Глыба у самых глаз закрыла бы экран
            val near = ((place.distanceTo(Minecraft.getInstance().gameRenderer.mainCamera.position) - 2.2) / 1.5).coerceIn(0.0, 1.0)
            if (near < 0.05) continue
            val thick = (0.3 + 0.06 * (i % 4)) * near
            pen.box(place, side.scale(thick * 1.25), axis.scale(high), axis.cross(side).scale(thick), i % 2 * 0.5f, ICE)
        }
        // Острые кристаллы наружу
        for (i in 0 until 20) {
            val q = (i + 0.5) / 20
            val part = smooth(q * 0.75, q * 0.75 + 0.25, grown)
            if (part < 0.03) continue
            val angle = phase + i * 2.4
            val out = Vec3(sin(angle), 0.0, cos(angle))
            val axis = out.add(0.0, 0.9 + 0.5 * q, 0.0).normalize()
            val length = (1.5 - 0.5 * q) * part
            val at = center.add(out.scale(radius * (1 - 0.35 * q * q) + shiver)).add(0.0, tall * q * 0.92, 0.0)
            pen.gem(at, axis, length, 0.5 * part, i.toDouble(), ICE)
        }
    }

    /** Осколки разлетаются, падают, лежат на земле и тают. */
    private fun shards(pen: Pen, center: Vec3, radius: Double, tall: Double, flown: Double) {
        for (i in 0 until 56) {
            val seed = Math.floorMod(i * 37, 56) / 56.0
            val angle = phase + i * 2.4
            val out = Vec3(sin(angle), 0.0, cos(angle))
            val push = 0.1 + 0.2 * seed
            val lift = 0.18 + 0.26 * Math.floorMod(i * 23, 56) / 56.0
            val from = tall * (i + 0.5) / 56
            // Тик, на котором осколок касается земли
            val falls = (lift + Math.sqrt(lift * lift + 4 * GRAVITY * from)) / (2 * GRAVITY)
            val air = flown.coerceAtMost(falls)
            val slide = (flown - falls).coerceIn(0.0, 6.0)
            val left = 1 - smooth(26.0 + 14 * seed, 34.0 + 14 * seed, flown)
            if (left < 0.03) continue
            val at = center.add(out.scale(radius * 0.7 + air * push + slide * push * 0.3)).add(0.0, from + lift * air - GRAVITY * air * air + 0.08, 0.0)
            val spin = air * (0.25 + 0.3 * seed) + i
            val axis = if (flown < falls) Vec3(sin(spin), cos(spin * 0.8), cos(spin)).normalize() else Vec3(sin(angle * 3), 0.12, cos(angle * 3)).normalize()
            pen.gem(at, axis, (0.45 + 0.75 * seed) * left, (0.2 + 0.28 * seed) * left, spin, ICE)
        }
    }

    companion object {
        /** Сколько тиков глаз держит луч. */
        const val HOLD = 24
        private const val GRAVITY = 0.022
    }
}

/**
 * Волна: струи с шипов собираются перед стражем в стену воды и кормят её на ходу; на [land] она накрывает цель и
 * растекается пеной.
 */
class TideShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 44, Sheet.GUARDIAN) {
    val way: Vec3 = target.position().subtract(boss.position()).multiply(1.0, 0.0, 1.0).normalize()
    private val side = Vec3(-way.z, 0.0, way.x)
    private val from = boss.position()
    private val reach = target.position().subtract(from).horizontalDistance()
    private val floor = ground(target.position(), target).y
    private val foam = Stain(Vec3(target.x, floor, target.z), 5.0, 76, boss.random.nextDouble() * 6, land - 1.0, end.toDouble(), FOAM)

    /** Точка стены: [column] от -1 до 1 поперёк, [row] от 0 внизу до 1 на гребне. */
    private fun wall(column: Double, row: Double, t: Double): Vec3 {
        // Сперва волна встаёт стеной, потом срывается с места
        val travel = Math.pow(((t - hit - 8) / (land - hit - 8)).coerceIn(0.0, 1.0), 1.7)
        val edge = Math.sqrt((1 - column * column).coerceAtLeast(0.0))
        val height = 4.4 * edge * smooth(4.0, hit + 8.0, t) * (1 - 0.95 * smooth(land + 1.0, land + 9.0, t)) * (1 + 0.09 * sin(column * 9 + t * 0.5))
        val curl = row * (1.15 + 1.25 * smooth(land - 14.0, land.toDouble(), t))
        val along = 2.1 + (reach - 1.7) * travel - column * column * 1.8 + (1 - cos(curl)) * height * 0.62 + 1.4 * smooth(land.toDouble(), land + 6.0, t) * row
        // Мимо проходит волна поуже, иначе она краем накрыла бы покемона
        val wide = if (target is Interaction) 2.2 + 0.6 * travel else 2.8 + 2.6 * travel
        val at = from.add(way.scale(along)).add(side.scale(column * wide))
        return Vec3(at.x, floor + 0.03 + sin(curl.coerceAtMost(PI / 2 + 0.75)) * height, at.z)
    }

    fun crest(column: Double, t: Double): Vec3 = wall(column, 0.95, t)

    override fun draw(pen: Pen, t: Double, partial: Float) {
        foam.draw(pen, t)
        jets(pen, t)
        crown(pen, t)
        val shown = smooth(2.0, 5.0, t) * (1 - smooth(land + 7.0, land + 10.0, t))
        if (shown < 0.02) return
        foamRolls(pen, t, shown)
        val columns = 24
        val rows = 8
        val camera = Minecraft.getInstance().gameRenderer.mainCamera.position
        for (c in 0 until columns) for (r in 0 until rows) {
            val a = c * 2.0 / columns - 1
            val b = (c + 1) * 2.0 / columns - 1
            val low = r / rows.toDouble()
            val high = (r + 1.0) / rows
            val start = wall(a, low, t)
            // Вода у самых глаз закрыла бы экран
            if (start.distanceToSqr(camera) < 2.4 * 2.4) continue
            pen.lightAt(start.add(0.0, 0.4, 0.0))
            val crest = r >= rows - 2
            // Внизу вода тёмная, к гребню светлеет до бирюзы
            pen.tint = if (crest) -1 else FastColor.ARGB32.color(255, (120 + 90 * low).toInt(), (150 + 130 * low).toInt().coerceAtMost(255), (215 + 40 * low).toInt())
            // Рисунок бежит вверх по стене
            val flow = Math.floorMod(r * 4 - (t * 0.6).toInt(), 16) / 16f
            pen.quad(start, wall(b, low, t), wall(b, high, t), wall(a, high, t), c * 0.25f, 0.25f, if (crest) FOAM else WATER, if (crest) (r - rows + 2) * 0.5f else flow, if (crest) (r - rows + 3) * 0.5f else flow + 0.25f)
        }
        pen.tint = -1
    }

    /** Пена валиком по гребню и у подножия. */
    private fun foamRolls(pen: Pen, t: Double, shown: Double) {
        val camera = Minecraft.getInstance().gameRenderer.mainCamera.position
        val fade = shown * (1 - smooth(land + 2.0, land + 9.0, t)) * smooth(4.0, 14.0, t)
        if (fade < 0.03) return
        for (i in 0 until 104) {
            val top = i < 72
            val column = if (top) (i % 36 + 0.5) / 18.0 - 1 else (i - 71.5) / 16.0 - 1
            val at = wall(column * 0.98, if (!top) 0.03 else if (i < 36) 1.0 else 0.88, t)
            if (at.distanceToSqr(camera) < 2.8 * 2.8) continue
            val size = (if (top) 0.27 else 0.17) * (1 + 0.45 * sin(t * 0.5 + i * 1.9)) * fade * Math.sqrt(1 - 0.8 * column * column)
            pen.lightAt(at)
            clump(pen, at.add(0.0, size * 0.3, 0.0), size, t * 0.08 + i)
        }
    }

    /** Комок пены: повёрнутый кубик. */
    private fun clump(pen: Pen, at: Vec3, size: Double, turn: Double) {
        val a = Vec3(cos(turn), 0.35 * sin(turn * 1.7), sin(turn)).normalize()
        val b = a.cross(UP).normalize()
        pen.box(at, a.scale(size), b.scale(size), a.cross(b).scale(size), 0f, FROST)
    }

    /** Корона воды, которую выбивает удар: сплошная стенка с рваным краем в пене. */
    private fun crown(pen: Pen, t: Double) {
        val age = t - land
        if (age < 0 || age > 22) return
        val center = Vec3(target.x, floor, target.z)
        val camera = Minecraft.getInstance().gameRenderer.mainCamera.position
        val sides = 28
        val around = Vec3(1.0, 0.0, 0.0)
        fun point(i: Int, s: Double): Vec3 {
            val out = around.yRot((i % sides * 2 * PI / sides).toFloat())
            val peak = 2.6 + 1.3 * sin(i % sides * 2 * PI * 5 / sides) + 0.4 * (i % sides % 2)
            val tall = peak * sin(PI * (age / 21.0).coerceAtMost(1.0))
            return center.add(out.scale(1.0 + age * 0.1 + s * s * 1.2)).add(0.0, 0.03 + tall * s, 0.0)
        }
        for (i in 0 until sides) {
            if (point(i, 0.5).distanceToSqr(camera) < 2.6 * 2.6) continue
            pen.lightAt(point(i, 0.5))
            for (k in 0 until 4) {
                val flow = Math.floorMod(k * 4 - (age * 0.8).toInt(), 16) / 16f
                pen.quad(point(i, k / 4.0), point(i + 1, k / 4.0), point(i + 1, (k + 1) / 4.0), point(i, (k + 1) / 4.0), i * 0.25f, 0.25f, WATER, flow, flow + 0.25f)
            }
            clump(pen, point(i, 1.0), 0.2 * smooth(0.0, 3.0, age) * (1 - smooth(16.0, 22.0, age)) + 0.01, age * 0.15 + i)
        }
    }

    private fun jets(pen: Pen, t: Double) {
        BossBones.spikes(boss).forEachIndexed { i, spike ->
            val head = smooth(i % 4 * 1.5 + 1, i % 4 * 1.5 + 9, t)
            val tail = smooth(hit + 8.0, hit + 15.0, t)
            if (head - tail < 0.02) return@forEachIndexed
            val end = wall((i - 5.5) / 6.5, 0.55, t)
            val bend = spike.at.add(spike.way.scale(1.5)).lerp(end, 0.25).add(0.0, 0.8, 0.0)
            ribbon(pen, 12, tail, head, 0.34, 0.2, WATER, { UP }) { s -> curve(spike.at, bend, end, s) }
        }
    }
}

/** Взгляд: нить из глаза к цели; по ней слетаются грани призмарина, встают клеткой и на [land] захлопываются. */
class CageShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 26, Sheet.GUARDIAN) {
    private val count = 26

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val eye = BossBones.chest(boss).at
        val goal = middle(target, partial)
        pen.lightAt(goal)
        val (side, up) = frame(goal.subtract(eye).normalize())
        val head = smooth(hit - 6.0, hit + 1.0, t)
        val tail = smooth(land + 1.0, land + 7.0, t)
        if (head - tail > 0.02) for (k in 0..2) {
            fun out(s: Double): Vec3 {
                val angle = k * 2 * PI / 3 + s * 10 - t * 0.55
                return side.scale(cos(angle)).add(up.scale(sin(angle)))
            }
            ribbon(pen, 22, tail, head, 0.11, 0.06, GAZE, ::out) { s -> eye.lerp(goal, s).add(out(s).scale(0.16 * sin(PI * s))) }
        }
        facets(pen, eye, goal, t)
        column(pen, goal, t - land, GAZE)
    }

    private fun facets(pen: Pen, eye: Vec3, goal: Vec3, t: Double) {
        val wrap = (maxOf(target.bbWidth, target.bbHeight) * 0.5 + 0.35).coerceIn(0.9, 2.1)
        // Клетка сжимается медленно, замирает и захлопывается рывком
        val shut = 0.35 * smooth(hit + 20.0, land - 8.0, t) + 0.65 * smooth(land - 3.0, land.toDouble(), t)
        val flown = (t - land - 1).coerceAtLeast(0.0)
        val left = 1 - smooth(land + 4.0, land + 22.0, t)
        if (left < 0.02) return
        for (i in 0 until count) {
            // Слетаются по одной вдоль нити и расходятся по своим местам
            val come = smooth(hit - 6.0 + i * 0.85, hit + 4.0 + i * 0.85, t)
            if (come < 0.02) continue
            val out = scattered(i, count).yRot((t * 0.09 * (1 - shut * 0.6)).toFloat())
            val radius = (wrap * (2.1 - 1.1 * shut) + 0.06 * sin(t * 0.8 + i)) + flown * 0.26 * (1 - flown * 0.018)
            val place = eye.lerp(goal.add(out.scale(radius)), come).add(0.0, 0.8 * sin(PI * come) * (if (i % 2 == 0) 1 else -1) - flown * flown * 0.008, 0.0)
            val (a, b) = frame(out)
            val turn = (1 - come) * 6 + i + flown * 0.25
            // Грань у самых глаз закрыла бы экран
            val near = ((place.distanceTo(Minecraft.getInstance().gameRenderer.mainCamera.position) - 1.8) / 2.2).coerceIn(0.0, 1.0)
            val half = 0.4 * wrap * (0.72 + 0.28 * shut) * smooth(0.0, 0.4, come) * left * near
            if (half < 0.02) continue
            val x = a.scale(cos(turn)).add(b.scale(sin(turn))).scale(half)
            val y = b.scale(cos(turn)).subtract(a.scale(sin(turn))).scale(half)
            pen.lightAt(place)
            pen.tile(place, x, y, (i % 2) * 0.5f, 0.5f, PRISM)
            // Светящаяся кромка
            val rim = 0.05 * left * near
            val corners = listOf(place.add(x).add(y), place.add(x).subtract(y), place.subtract(x).subtract(y), place.subtract(x).add(y))
            for (k in 0..3) pen.bar(corners[k], corners[(k + 1) % 4], out, rim, rim, k * 0.25f, GAZE)
        }
    }
}

/** Кристаллы вырастают на шипах, слетают по одному на нитях света, застревают вокруг цели и на [land] взрываются вместе. */
class GemsShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 26, Sheet.GUARDIAN) {
    private val starts = arrayOfNulls<Vec3>(GuardianPoses.GEMS.size)

    private fun spike(i: Int) = BossBones.spikes(boss)[GuardianPoses.GEMS[i]]

    private fun held(i: Int) = spike(i).let { it.at.add(it.way.scale(0.3)) }

    /** Место кристалла в теле цели: они втыкаются со стороны стража и по бокам. */
    private fun stuck(i: Int, partial: Float): Vec3 {
        val goal = middle(target, partial)
        val back = boss.position().subtract(target.position()).multiply(1.0, 0.0, 1.0).normalize()
        val angle = (i - 3.5) * 0.62
        val out = back.yRot(angle.toFloat()).add(0.0, (i % 3 - 1) * 0.55, 0.0).normalize()
        return goal.add(out.scale(target.bbWidth / 2 + 0.35))
    }

    private fun flown(i: Int, t: Double) = ((t - GuardianPoses.launch(i, hit.toDouble())) / FLIGHT).coerceIn(0.0, 1.0)

    fun at(i: Int, t: Double, partial: Float): Vec3 {
        val s = flown(i, t)
        if (s <= 0) return held(i)
        val from = starts[i] ?: held(i).also { starts[i] = it }
        val goal = stuck(i, partial)
        return curve(from, from.lerp(goal, 0.4).add(spike(i).way.scale(1.5)), goal, Math.pow(s, 1.4))
    }

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val goal = middle(target, partial)
        column(pen, goal, t - land, BEAM)
        // Воткнувшиеся кристаллы замыкаются светом в круг
        val ring = smooth(land - 12.0, land - 6.0, t)
        if (ring > 0.03 && t < land) for (i in GuardianPoses.GEMS.indices) {
            val from = at(i, t, partial)
            pen.bar(from, from.lerp(at((i + 1) % GuardianPoses.GEMS.size, t, partial), ring), UP, 0.1, 0.1, i * 0.25f, BEAM)
        }
        for (i in GuardianPoses.GEMS.indices) {
            val grown = smooth(1.0 + i * 1.2, 10.0 + i * 1.2, t)
            if (grown < 0.03) continue
            val at = at(i, t, partial)
            pen.lightAt(at)
            val s = flown(i, t)
            val spike = spike(i)
            val burst = t - land
            if (burst < 0) {
                val aim = goal.subtract(at).normalize()
                val axis = if (s <= 0) spike.way else spike.way.lerp(aim, smooth(0.0, 0.4, s)).normalize()
                // Перед взрывом кристаллы дрожат и набухают
                val swell = 1 + 0.45 * smooth(land - 10.0, land.toDouble(), t) + 0.05 * sin(t * 2 + i)
                pen.gem(at, axis, 1.6 * grown * swell, 0.62 * grown * swell, i + if (s > 0 && s < 1) t * 0.7 else 0.0, GEM)
                for (k in 0..1) pen.gem(at.subtract(axis.scale(0.22 * grown)).add(frame(axis).first.scale((k * 2 - 1) * 0.14 * grown)), axis, 0.85 * grown, 0.34 * grown, k.toDouble(), GEM)
                if (s > 0) ribbon(pen, 12, 0.0, 1.0, 0.07, 0.05, BEAM, { UP }) { q -> spike.at.lerp(at, q).add(0.0, 0.2 * sin(PI * q) * sin(t * 0.6 + i), 0.0) }
            } else if (burst < 25) {
                val left = 1 - smooth(8.0, 24.0, burst)
                val out = at.subtract(goal).normalize()
                for (k in 0 until 7) {
                    val fly = out.scale(0.7).add(scattered(k + i * 7, GuardianPoses.GEMS.size * 7)).normalize()
                    pen.gem(at.add(fly.scale(burst * 0.24)).add(0.0, 0.16 * burst - burst * burst * 0.012, 0.0), fly, 0.65 * left, 0.26 * left, burst * 0.5 + k, GEM)
                }
            }
        }
    }

    companion object {
        /** Сколько тиков летит один кристалл. */
        const val FLIGHT = 8
    }
}
