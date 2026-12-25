package com.zomotsu.bossesmod.client

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import com.zomotsu.bossesmod.client.SolidEffects.CHARRED
import com.zomotsu.bossesmod.client.SolidEffects.DIRE
import com.zomotsu.bossesmod.client.SolidEffects.GOO
import com.zomotsu.bossesmod.client.SolidEffects.ORB
import com.zomotsu.bossesmod.client.SolidEffects.Pen
import com.zomotsu.bossesmod.client.SolidEffects.SAND
import com.zomotsu.bossesmod.client.SolidEffects.SHADE
import com.zomotsu.bossesmod.client.SolidEffects.SOUL
import com.zomotsu.bossesmod.client.SolidEffects.SPIKE
import com.zomotsu.bossesmod.client.SolidEffects.Shape
import com.zomotsu.bossesmod.client.SolidEffects.Sheet
import com.zomotsu.bossesmod.client.SolidEffects.VOID
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.client.Minecraft
import net.minecraft.client.model.SkullModel
import net.minecraft.client.model.geom.ModelLayers
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.Mth
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

// Геометрия атак Иссушителя: тень, обугленная кость, песок и огонь душ

private val UP = Vec3(0.0, 1.0, 0.0)

internal fun curve(a: Vec3, b: Vec3, c: Vec3, s: Double): Vec3 = a.scale((1 - s) * (1 - s)).add(b.scale(2 * s * (1 - s))).add(c.scale(s * s))

internal fun middle(entity: Entity, partial: Float): Vec3 = entity.getPosition(partial).add(0.0, entity.bbHeight / 2.0, 0.0)

/** Две оси поперёк [way]. */
internal fun frame(way: Vec3): Pair<Vec3, Vec3> {
    val side = way.cross(if (Math.abs(way.y) > 0.95) Vec3(1.0, 0.0, 0.0) else Vec3(0.0, 1.0, 0.0)).normalize()
    return side to side.cross(way)
}

/** Лента по точкам [at] от доли [from] до [to]; концы острые. */
internal fun ribbon(pen: Pen, pieces: Int, from: Double, to: Double, width: Double, thick: Double, row: Int, out: (Double) -> Vec3, at: (Double) -> Vec3) {
    for (i in 0 until pieces) {
        val a = (i / pieces.toDouble()).coerceAtLeast(from)
        val b = ((i + 1) / pieces.toDouble()).coerceAtMost(to)
        if (b - a < 1e-4) continue
        val point = ((to - a) / 0.12).coerceIn(0.2, 1.0) * ((b - from) / 0.12).coerceIn(0.2, 1.0)
        val start = at(a)
        pen.lightAt(start)
        pen.bar(start, at(b), out(a), width * point, thick, i * 0.25f, row)
    }
}

/** Черепа и кость Иссушителя рвутся на чёрные осколки. */
private fun ashes(pen: Pen, center: Vec3, tall: Double, count: Int, age: Double, phase: Double, power: Double = 1.2) =
    debris(pen, center, tall, count, power, 0.22, age, phase) { if (it % 3 == 0) SPIKE else if (it % 3 == 1) CHARRED else SAND }

/** Во сколько раз шар или череп должен быть больше цели, чтобы её накрыть. */
private fun cover(target: Entity) = (maxOf(target.bbWidth, target.bbHeight) * 0.62 + 0.25).coerceIn(0.9, 2.1)

/**
 * Тёмный пульс: головы кормят чёрную дыру между собой, та затягивает глыбы с пола. На [hit] из неё вылетают нити и
 * гонят тьму в цель, пока её не накроет вторая дыра. Обе схлопываются, и на [land] тьма взрывается.
 */
class HoleShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 46, Sheet.WITHER) {
    private val phase = boss.random.nextDouble() * 2 * PI
    private val home = ground(boss.position(), boss)
    private val floor = ground(target.position(), target)
    private val stain = Stain(floor, 3.4, 44, phase, hit + 8.0, end.toDouble(), SAND)

    fun center(): Vec3 {
        val heads = BossBones.heads(boss)
        val way = target.position().subtract(boss.position()).multiply(1.0, 0.0, 1.0).normalize()
        return heads[0].at.add(heads[1].at).add(heads[2].at).scale(1 / 3.0).add(way.scale(1.15))
    }

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val blast = t - land
        val goal = middle(target, partial)
        stain.draw(pen, t)
        pillar(pen, floor, blast, DIRE, 1.4, 8.0)
        ashes(pen, floor, 1.8, 40, blast, phase, 1.35)
        if (blast in 0.0..12.0) {
            val part = 1 - Math.pow(1 - blast / 12, 2.0)
            for (k in 0..2) wheel(pen, goal, Vec3(sin(k * 2.1), 0.8, cos(k * 2.1)).normalize(), 0.5 + 4.6 * part, 0.32 * (1 - blast / 12), 0.12, t * 0.1, if (k == 0) DIRE else SHADE, 22)
        }
        engulf(pen, goal, t)
        val open = smooth(1.0, hit - 4.0, t) * (1 - smooth(land - 12.0, land - 3.0, t))
        if (open < 0.02) return
        val center = center()
        pen.lightAt(center)
        val way = goal.subtract(center).normalize()
        val pulse = 0.12 * sin(t * 1.1) * smooth(hit.toDouble(), hit + 3.0, t)
        val radius = 0.62 * open * (1 + 0.05 * sin(t * 1.7) + pulse + 0.35 * smooth(hit - 1.0, hit + 1.0, t) * (1 - smooth(hit + 1.0, hit + 6.0, t)))
        hole(pen, center, radius, way.add(0.0, 0.7, 0.0).normalize(), t)
        // Из каждой пасти к дыре
        val fed = smooth(3.0, 11.0, t)
        if (fed > 0.02) BossBones.heads(boss).forEachIndexed { k, head ->
            val bend = head.at.add(head.way.scale(0.7)).add(0.0, 0.35 * sin(t * 0.6 + k * 2), 0.0)
            ribbon(pen, 8, 0.0, fed, 0.26, 0.1, SHADE, { way }) { s -> curve(head.at, bend, center, s) }
        }
        // Глыбы с пола закручиваются в дыру
        for (i in 0 until 18) {
            val s = ((t - 3 - seed(i) * (hit - 12)) / 12).coerceIn(0.0, 1.0)
            if (s <= 0 || s >= 1) continue
            val angle = phase + i * 2.4 + s * 3.5
            val from = home.add(sin(angle) * 2.8 * (1 - s * s), 0.1, cos(angle) * 2.8 * (1 - s * s))
            val to = center.subtract(home)
            chunk(pen, from.add(to.x * s * s, to.y * s, to.z * s * s), 0.24 * smooth(0.0, 0.2, s) * (1 - 0.6 * s), t * 0.3 + i, if (i % 2 == 0) SAND else SPIKE)
        }
        if (t >= hit) threads(pen, center, goal, way, t)
    }

    /** Чёрный шар в светящемся кольце и рукава вихря вокруг. */
    private fun hole(pen: Pen, at: Vec3, radius: Double, tilt: Vec3, t: Double) {
        if (radius < 0.03) return
        pen.lightAt(at)
        pen.ball(at, radius, t * 0.2, VOID)
        wheel(pen, at, tilt, radius * 1.28, radius * 0.14, radius * 0.22, t * 0.3, DIRE, 20)
        wheel(pen, at, tilt, radius * 1.62, radius * 0.08, radius * 0.4, -t * 0.2, SHADE, 20)
        val (side, up) = frame(tilt)
        for (arm in 0 until 4) {
            fun out(q: Double): Vec3 {
                val angle = phase + arm * PI / 2 + q * 2.6 - t * 0.42
                return side.scale(cos(angle)).add(up.scale(sin(angle)))
            }
            ribbon(pen, 9, 0.0, 1.0, radius * 0.4, 0.06, SHADE, { tilt }) { q -> at.add(out(q).scale(radius * (1.7 + 1.1 * q))) }
        }
    }

    /** Вторая дыра растёт на самой цели и накрывает её. */
    private fun engulf(pen: Pen, goal: Vec3, t: Double) {
        val grown = smooth(hit + 9.0, hit + 25.0, t) * (1 - smooth(land - 5.0, land - 0.5, t))
        if (grown < 0.03 || t > land) return
        val radius = cover(target) * grown * (1 + 0.04 * sin(t * 2.3) * smooth(land - 14.0, land - 6.0, t))
        // Изнутри шара камера увидела бы одну черноту
        hole(pen, goal, radius * clear(goal, radius * 0.9 + 0.9), Vec3(sin(t * 0.05) * 0.5, 1.0, 0.4).normalize(), t)
        rays(pen, goal, (radius + 1.4) * smooth(land - 14.0, land - 6.0, t) * grown, 11, phase + t * 0.05, DIRE)
    }

    private fun threads(pen: Pen, center: Vec3, goal: Vec3, way: Vec3, t: Double) {
        val head = Math.pow(((t - hit) / 9).coerceIn(0.0, 1.0), 0.85)
        val tail = smooth(land - 16.0, land - 6.0, t)
        if (head - tail < 0.02) return
        val wrap = (target.bbWidth / 2 + 0.55).coerceIn(0.8, 2.2)
        val tall = (target.bbHeight * 0.9).coerceIn(0.8, 3.0)
        val (side, up) = frame(way)
        val split = 0.55
        for (k in 0 until 5) {
            fun coil(q: Double): Vec3 {
                val angle = phase + k * 2 * PI / 5 + q * 2 * PI * 1.1 + t * 0.3
                return goal.add(sin(angle) * wrap, tall * ((k % 3 - 1) * 0.3 + (q - 0.5) * 0.7), cos(angle) * wrap)
            }
            val entry = coil(0.0)
            val fan = phase + k * 2 * PI / 5
            val bend = center.lerp(entry, 0.45).add(side.scale(cos(fan) * 1.5)).add(up.scale(sin(fan) * 1.0 + 0.3))
            fun at(s: Double): Vec3 =
                if (s < split) curve(center, bend, entry, s / split).add(up.scale(0.12 * sin(s * 22 - t * 1.6) * (s / split) * (1 - s / split) * 4)) else coil((s - split) / (1 - split))
            ribbon(pen, 26, tail, head, if (k % 3 == 0) 0.14 else 0.22, 0.09, if (k % 3 == 0) DIRE else SHADE, { up }, ::at)
            // Сгустки тьмы бегут по нитям к цели
            for (n in 0..1) {
                val s = Mth.frac(t * 0.075 + k * 0.17 + n * 0.5) * split
                if (s > head || s < tail) continue
                pen.lightAt(at(s))
                pen.ball(at(s), 0.2 + 0.05 * sin(t + k), t * 0.4, VOID)
            }
        }
    }
}

/**
 * Теневой шар: большой череп вырастает у средней пасти, медленно летит дугой, на [bite] накрывает цель целиком и
 * держит. Из трещин бьёт свет, и на [land] череп разлетается.
 */
class SkullShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 46, Sheet.WITHER) {
    private var launch: Vec3? = null
    private var bend = Vec3.ZERO
    private val lean = if (boss.random.nextBoolean()) 1.0 else -1.0
    private val phase = boss.random.nextDouble() * 6
    private val floor = ground(target.position(), target)
    private val stain = Stain(floor, 3.2, 40, phase, hit + FLIGHT - 2.0, end.toDouble(), SAND)
    val bite = hit + FLIGHT

    private fun grown(t: Double) = smooth(1.0, hit - 5.0, t)

    private fun held(t: Double): Vec3 {
        val head = BossBones.heads(boss)[0]
        // К броску череп уже смотрит на цель, даже если голова в этом кадре ещё запрокинута
        val way = head.way.lerp(middle(target, 1f).subtract(head.at).normalize(), smooth(hit - 6.0, hit - 1.0, t))
        return head.at.add(way.scale(0.2 + 1.2 * grown(t)))
    }

    private fun flown(s: Double, partial: Float): Vec3 {
        val from = launch ?: held(hit.toDouble()).also {
            launch = it
            val way = middle(target, 1f).subtract(it)
            bend = it.add(way.scale(0.5)).add(0.0, 2.1, 0.0).add(Vec3(way.z, 0.0, -way.x).normalize().scale(1.3 * lean))
        }
        return curve(from, bend, middle(target, partial), s)
    }

    /** К концу полёта быстрее. */
    private fun part(t: Double) = Math.pow(((t - hit) / FLIGHT).coerceIn(0.0, 1.0), 1.5)

    fun at(t: Double, partial: Float): Vec3 = if (t < hit) held(t) else flown(part(t), partial)

    private fun way(t: Double, partial: Float): Vec3 {
        if (t < hit) return middle(target, partial).subtract(held(t)).normalize()
        val s = part(t).coerceAtMost(0.97)
        // Летит дугой, но лицом к цели; накрыв её, выпрямляется
        val along = flown(s + 0.03, partial).subtract(flown(s, partial)).normalize()
        val ahead = middle(target, partial).subtract(flown(0.0, partial)).normalize()
        // Схватив цель, поворачивается глазницами к зрителю
        val viewer = Minecraft.getInstance().gameRenderer.mainCamera.position.subtract(middle(target, partial)).multiply(1.0, 0.0, 1.0).normalize()
        return along.lerp(ahead, 0.65).normalize().lerp(viewer, smooth(bite - 3.0, bite + 5.0, t)).normalize()
    }

    private fun size(t: Double): Double {
        val full = (cover(target) * 3.1).coerceAtMost(5.2)
        val hold = Mth.lerp(smooth(bite - 7.0, bite + 1.0, t), 3.0 * grown(t), full)
        // Сжимается перед тем, как лопнуть
        return hold * (1 - 0.14 * smooth(land - 9.0, land - 2.0, t)) * (1 + 0.03 * sin(t * 4) * smooth(bite.toDouble(), land.toDouble(), t)) * if (t >= land) 0.0 else 1.0
    }

    /** Глазницы, в них горит свет. */
    fun eyes(t: Double): List<Vec3> {
        val way = way(t, 1f)
        val (side, up) = frame(way)
        val size = size(t)
        return listOf(-1, 1).map { at(t, 1f).add(way.scale(size * 0.27)).add(side.scale(it * size * 0.13)).add(up.scale(size * 0.02)) }
    }

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val blast = t - land
        // Пока череп растёт, вокруг него кружат осколки
        if (t < hit + 4) for (i in 0 until 10) {
            val up = smooth(2.0 + i, 12.0 + i, t) * (1 - smooth(hit.toDouble(), hit + 4.0, t))
            if (up < 0.03) continue
            val angle = phase + i * PI / 5 + t * 0.16
            val (side, over) = frame(way(t, partial))
            chunk(pen, at(t, partial).add(side.scale(cos(angle) * 1.6)).add(over.scale(sin(angle) * 1.6)), 0.13 * up + 0.08 * seed(i), t * 0.2 + i, if (i % 2 == 0) SPIKE else CHARRED)
        }
        if (t < hit) return
        val goal = middle(target, partial)
        stain.draw(pen, t)
        rays(pen, goal, (size(t) * 0.42 + 1.5) * smooth(land - 13.0, land - 4.0, t) * (if (blast < 0) 1.0 else 0.0), 13, phase + t * 0.04, DIRE, 0.16)
        pillar(pen, floor, blast, DIRE, 1.4, 8.0)
        ashes(pen, floor, 2.2, 46, blast, phase, 1.4)
        val head = part(t)
        val tail = smooth(bite - 1.0, bite + 11.0, t)
        if (tail >= 0.99) return
        for (k in 0..2) {
            fun out(s: Double): Vec3 {
                val angle = k * 2 * PI / 3 + s * 9 - t * 0.35
                return Vec3(cos(angle), sin(angle), 0.0)
            }
            ribbon(pen, 24, tail * head, head, 0.46, 0.14, if (k == 0) DIRE else SHADE, ::out) { s -> flown(s, partial).add(out(s).scale(0.5 * smooth(0.0, 0.2, s))) }
        }
    }

    override fun models(buffers: MultiBufferSource, stack: PoseStack, t: Double, partial: Float) {
        val at = at(t, partial)
        val full = size(t)
        // У самых глаз череп закрыл бы экран
        val size = (full * clear(at, full * 0.3 + 1.0)).toFloat()
        if (size < 0.05f) return
        val way = way(t, partial)
        stack.pushPose()
        stack.translate(at.x, at.y, at.z)
        stack.mulPose(Axis.YP.rotation(atan2(-way.x, -way.z).toFloat()))
        // Щёлкает на лету, кусает и трясёт добычу
        val shake = smooth(bite + 1.0, bite + 4.0, t)
        val nod = 0.3 * sin(t * 0.9) * smooth(hit.toDouble(), hit + 3.0, t) * (1 - smooth(bite - 5.0, bite - 3.0, t)) - 0.5 * smooth(bite - 6.0, bite - 2.0, t) * (1 - smooth(bite - 1.0, bite + 1.0, t)) + 0.07 * shake * sin(t * 1.7)
        stack.mulPose(Axis.XP.rotation((asin(way.y.coerceIn(-1.0, 1.0)) + nod).toFloat()))
        stack.mulPose(Axis.ZP.rotation((0.1 * shake * sin(t * 1.2)).toFloat()))
        stack.scale(-size, -size, size)
        stack.translate(0f, 0.25f, 0f)
        render(buffers, stack, LightTexture.FULL_BRIGHT, TINT)
        stack.popPose()
    }

    companion object {
        /** Сколько тиков летит череп. */
        const val FLIGHT = 17
        private val TEXTURE: ResourceLocation = ResourceLocation.withDefaultNamespace("textures/entity/wither/wither.png")
        /** Лиловая тень поверх чёрной кости. */
        private const val TINT = 0xFFC79CFF.toInt()
        private var MODEL: SkullModel? = null

        /** Сам череп, стоит на начале координат. */
        internal fun render(buffers: MultiBufferSource, stack: PoseStack, light: Int, tint: Int) {
            val model = MODEL ?: SkullModel(Minecraft.getInstance().entityModels.bakeLayer(ModelLayers.WITHER_SKULL)).also { MODEL = it }
            model.renderToBuffer(stack, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), light, OverlayTexture.NO_OVERLAY, tint)
        }
    }
}

/**
 * Грязевая бомба: по бокам Иссушителя из песка душ вырываются два костяных корня, между их концами набухает ком жижи.
 * На [land] корни обрушивают его на цель: брызги, стена жижи и пузырящаяся лужа.
 */
class RootsShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 48, Sheet.WITHER) {
    private val way = target.position().subtract(boss.position()).multiply(1.0, 0.0, 1.0).normalize()
    private val side = Vec3(-way.z, 0.0, way.x)
    private val phase = boss.random.nextDouble() * 2 * PI
    val feet = listOf(1, -1).map { ground(boss.position().add(side.scale(2.1 * it)).add(way.scale(0.6)), boss) }
    private val floor = ground(target.position(), target)
    private val stains = feet.mapIndexed { k, foot -> Stain(foot, 1.9, 20, phase + k, 0.0, end.toDouble(), SAND) }
    private val puddle = Stain(floor, 3.9, 56, phase, land - 1.0, end + 1.0, GOO)

    /** Точка корня [k] на доле [q] от земли к концу. */
    fun point(k: Int, q: Double, t: Double = age.toDouble(), partial: Float = 1f): Vec3 {
        val foot = feet[k].add(0.0, -0.2, 0.0)
        val hand = if (k == 0) 1 else -1
        val fall = Math.pow(((t - (land - 8.0)) / 8.0).coerceIn(0.0, 1.0), 1.8)
        // Перед ударом корни отклоняются назад
        val cock = smooth(land - 18.0, land - 9.0, t) * (1 - fall)
        val sway = 0.25 * sin(t * 0.35 + k * 2) * (1 - fall)
        val up = 4.0
        // Поднятый корень изогнут наружу, как рог; падая, он перекидывается через Иссушителя к цели
        val tip = foot.add(0.0, up + 0.3 * cock, 0.0).add(way.scale(0.9 + sway - 1.5 * cock)).add(side.scale(hand * -1.0))
        val bend = foot.add(0.0, up * 0.55, 0.0).add(side.scale(hand * 1.3)).add(way.scale(-0.7 - 0.5 * cock))
        val goal = target.getPosition(partial).add(0.0, target.bbHeight * 0.55, 0.0).add(side.scale(hand * (target.bbWidth * 0.3 + 0.2)))
        val over = foot.lerp(goal, 0.55).add(0.0, up * 1.15, 0.0).add(side.scale(hand * 0.8))
        return curve(foot, bend.lerp(over, fall), tip.lerp(goal, fall), q)
    }

    /** Ком жижи между концами корней. */
    fun bulb(t: Double = age.toDouble(), partial: Float = 1f): Vec3 = point(0, 1.0, t, partial).lerp(point(1, 1.0, t, partial), 0.5)

    override fun draw(pen: Pen, t: Double, partial: Float) {
        stains.forEach { it.draw(pen, t) }
        puddle.draw(pen, t)
        val blast = t - land
        bulbs(pen, t, partial)
        splash(pen, blast)
        debris(pen, floor, 1.6, 34, 1.3, 0.22, blast, phase) { if (it % 4 == 0) CHARRED else GOO }
        val grown = smooth(9.0, hit - 2.0, t) * (1 - smooth(land + 12.0, land + 30.0, t))
        if (grown < 0.03) return
        val pieces = 15
        for (k in 0..1) {
            val hand = if (k == 0) 1 else -1
            for (i in 0 until pieces) {
                val a = i / pieces.toDouble()
                if (a >= grown) break
                val from = point(k, a, t, partial)
                val to = point(k, minOf((i + 1) / pieces.toDouble(), grown), t, partial)
                pen.lightAt(from.add(0.0, 0.3, 0.0))
                val width = 0.72 * (1 - 0.55 * i / pieces) * ((grown - a) / 0.15).coerceIn(0.35, 1.0)
                pen.bar(from, to, side, width, width * 0.85, i * 0.25f, CHARRED)
                // Отростки позвонков
                if (i % 2 == 1) {
                    val along = to.subtract(from).normalize()
                    val back = side.cross(along).normalize().scale(hand.toDouble())
                    for (way in listOf(side, side.scale(-1.0), back.scale(-hand.toDouble()))) {
                        pen.bar(from, from.add(way.scale(width * 1.15)).add(along.scale(width * 0.5)), along, width * 0.42, width * 0.36, i * 0.25f, CHARRED)
                    }
                }
            }
        }
    }

    private fun bulbs(pen: Pen, t: Double, partial: Float) {
        val grown = smooth(hit - 2.0, land - 14.0, t) * (1 - smooth(land - 0.5, land + 1.5, t))
        if (grown < 0.03) return
        val at = bulb(t, partial)
        val size = 0.98 * grown * (1 + 0.05 * sin(t * 1.3)) * clear(at)
        pen.lightAt(at)
        pen.ball(at, size, t * 0.12, GOO)
        // Наросты ходят по кому, капли тянутся вниз
        for (i in 0 until 9) {
            val angle = i * 2.4 + t * 0.12
            val y = 1 - 2 * (i + 0.5) / 9
            val out = Vec3(cos(angle) * Math.sqrt(1 - y * y), y, sin(angle) * Math.sqrt(1 - y * y))
            chunk(pen, at.add(out.scale(size * 0.85)), size * (0.3 + 0.1 * sin(t * 0.8 + i * 2)), angle, GOO)
        }
        if (t < land - 8) for (i in 0 until 8) {
            val fall = Mth.frac(t * 0.07 + seed(i)) * 14
            val from = at.add(cos(i * 2.4) * size * 0.6, -size * 0.8, sin(i * 2.4) * size * 0.6)
            chunk(pen, from.add(0.0, -0.022 * fall * fall, 0.0), 0.11 * grown, i + t * 0.1, GOO)
        }
        // От концов корней к кому тянутся нити
        for (k in 0..1) ribbon(pen, 6, 0.0, 1.0, 0.36 * grown, 0.26 * grown, GOO, { UP }) { s -> point(k, 0.92, t, partial).lerp(at, s) }
    }

    /** Стена жижи, которую выбивает удар. */
    private fun splash(pen: Pen, age: Double) {
        if (age < 0 || age > 22) return
        val sides = 24
        fun point(i: Int, s: Double): Vec3 {
            val angle = phase + i % sides * 2 * PI / sides
            val out = Vec3(cos(angle), 0.0, sin(angle))
            val peak = 2.3 + 1.2 * sin(i % sides * 2 * PI * 5 / sides) + 0.45 * (i % 2)
            val tall = peak * sin(PI * (age / 21.0).coerceAtMost(1.0))
            return floor.add(out.scale(1.0 + age * 0.11 + s * s * 1.2)).add(0.0, 0.03 + tall * s, 0.0)
        }
        for (i in 0 until sides) {
            if (clear(point(i, 0.5), 3.0) < 0.1) continue
            pen.lightAt(point(i, 0.5))
            for (k in 0 until 4) pen.quad(point(i, k / 4.0), point(i + 1, k / 4.0), point(i + 1, (k + 1) / 4.0), point(i, (k + 1) / 4.0), i * 0.25f, 0.25f, GOO, k * 0.25f, (k + 1) * 0.25f)
            chunk(pen, point(i, 1.0), 0.2 * smooth(0.0, 3.0, age) * (1 - smooth(16.0, 22.0, age)), age * 0.15 + i, GOO)
        }
    }
}

/**
 * Аура-сфера: из трёх пастей тянутся нити огня душ и сплетают у рёбер сферу. На [hit] она летит, впивается в цель,
 * сверлит её и набухает; потом сжимается в точку и на [land] взрывается.
 */
class SphereShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 46, Sheet.WITHER) {
    private var launch: Vec3? = null
    private val phase = boss.random.nextDouble() * 6
    private val floor = ground(target.position(), target)

    private fun held(): Vec3 {
        val ribs = BossBones.chest(boss)
        val way = target.position().subtract(boss.position()).multiply(1.0, 0.0, 1.0).normalize()
        return ribs.at.add(ribs.way.lerp(way, 0.6).normalize().scale(1.35))
    }

    private fun aim(partial: Float): Vec3 {
        val goal = middle(target, partial)
        val back = (launch ?: held()).subtract(goal).normalize()
        return goal.add(back.scale(target.bbWidth / 2 + 0.35))
    }

    private fun flown(s: Double, partial: Float): Vec3 = (launch ?: held().also { launch = it }).lerp(aim(partial), s)

    private fun part(t: Double) = Math.pow(((t - hit) / FLIGHT).coerceIn(0.0, 1.0), 1.3)

    fun at(t: Double, partial: Float): Vec3 = if (t < hit) held() else flown(part(t), partial)

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val blast = t - land
        val goal = middle(target, partial)
        pillar(pen, floor, blast, SOUL, 1.4, 8.0)
        debris(pen, floor, 1.8, 26, 1.3, 0.2, blast, phase) { if (it % 2 == 0) SAND else CHARRED }
        if (blast in 0.0..14.0) for (k in 0..2) {
            val part = 1 - Math.pow(1 - blast / 14, 2.0)
            wheel(pen, goal, Vec3(sin(k * 2.1) * 1.2, 0.8, cos(k * 2.1) * 1.2).normalize(), 0.5 + 4.8 * part, 0.32 * (1 - blast / 14), 0.12, t * 0.1, SOUL, 22)
        }
        val at = at(t, partial)
        pen.lightAt(at)
        val grown = smooth(4.0, hit - 3.0, t)
        val drill = smooth(hit + FLIGHT + 0.0, land - 8.0, t)
        val size = 0.72 * grown * (1 + 0.6 * drill) * (1 + 0.07 * sin(t * 1.9)) * (1 - 0.82 * smooth(land - 7.0, land - 1.0, t)) * (if (blast >= 0) 0.0 else 1.0) * clear(at, 1.2)
        if (size > 0.02) {
            pen.ball(at, size, t * (0.5 + 0.4 * drill), ORB)
            // Кольца из тех же нитей: сверля, крутятся вдоль удара
            val along = goal.subtract(at).normalize()
            for (k in 0 until 4) {
                val tilt = Vec3(sin(k * 1.7 + t * 0.13), 0.9, cos(k * 1.7 + t * 0.13)).normalize().lerp(along, 0.75 * drill).normalize()
                val (a, b) = frame(tilt)
                ribbon(pen, 16, 0.0, 1.0, 0.16 * grown, 0.08, SOUL, { tilt }) { q ->
                    val angle = q * 2 * PI * 0.85 + t * (0.6 + 0.5 * drill) + k * 2
                    at.add(a.scale(cos(angle) * size * (1.35 + 0.1 * k))).add(b.scale(sin(angle) * size * (1.35 + 0.1 * k)))
                }
            }
            rays(pen, at, (size + 1.5) * smooth(land - 16.0, land - 8.0, t) * (1 - smooth(land - 5.0, land - 1.0, t)), 11, phase - t * 0.08, SOUL)
        }
        val fed = smooth(3.0, 10.0, t) * (1 - smooth(hit - 1.0, hit + 2.0, t))
        if (fed > 0.02) BossBones.heads(boss).forEachIndexed { k, head ->
            val bend = head.at.add(head.way.scale(0.6))
            val (a, b) = frame(at.subtract(head.at).normalize())
            for (twin in 0..1) ribbon(pen, 9, 0.0, fed, 0.17, 0.1, SOUL, { a }) { s ->
                val angle = s * 7 - t * 0.8 + twin * PI + k
                curve(head.at, bend, at, s).add(a.scale(cos(angle)).add(b.scale(sin(angle))).scale(0.16 * sin(PI * s)))
            }
        }
        if (t < hit) return
        // Хвосты держатся за рёбра, пока сфера сверлит
        val head = part(t)
        val tail = smooth(hit + FLIGHT + 3.0, land - 7.0, t)
        val (a, b) = frame(goal.subtract(flown(0.0, partial)).normalize())
        for (k in 0 until 3) {
            fun out(s: Double): Vec3 {
                val angle = k * 2 * PI / 3 + s * 8 - t * 0.7
                return a.scale(cos(angle)).add(b.scale(sin(angle)))
            }
            ribbon(pen, 20, tail * head, head, 0.26, 0.11, SOUL, ::out) { s -> flown(s, partial).add(out(s).scale(0.46 * smooth(0.0, 0.2, s) * (1 - 0.6 * s))) }
        }
    }

    companion object {
        /** Сколько тиков летит сфера. */
        const val FLIGHT = 8
    }
}

/** Усиление: из пола вокруг Иссушителя встают чёрные кристаллы, взлетают и собираются в корону; на [hit] она опускается на головы. */
class CrownShape(boss: LivingEntity, private val hit: Int) : Shape(boss, hit + 46, Sheet.WITHER) {
    private val phase = boss.random.nextDouble() * 6
    private val floor = ground(boss.position(), boss)
    private val stain = Stain(floor, 3.2, 40, phase, 0.0, end.toDouble(), SAND)

    fun middle(t: Double): Vec3 {
        val heads = BossBones.heads(boss)
        val center = heads[0].at.add(heads[1].at).add(heads[2].at).scale(1 / 3.0)
        val way = Vec3.directionFromRotation(0f, boss.yBodyRot)
        return center.add(way.scale(-0.5)).add(0.0, 1.55 - 0.85 * smooth(hit - 5.0, hit.toDouble(), t), 0.0)
    }

    override fun draw(pen: Pen, t: Double, partial: Float) {
        stain.draw(pen, t)
        val middle = middle(t)
        val blast = t - hit
        val left = 1 - smooth(20.0, 30.0, blast)
        val radius = 1.7 - 0.12 * smooth(hit - 5.0, hit.toDouble(), t)
        val fed = smooth(8.0, 18.0, t) * (1 - smooth(hit - 2.0, hit + 2.0, t))
        if (fed > 0.02) BossBones.heads(boss).forEachIndexed { k, head ->
            val angle = t * 0.12 + k * 2 * PI / 3
            val rim = middle.add(sin(angle) * radius, 0.0, cos(angle) * radius)
            ribbon(pen, 10, 0.0, fed, 0.24, 0.1, SHADE, { UP }) { s -> curve(head.at, head.at.add(head.way.scale(1.1)), rim, s) }
        }
        if (blast >= 0) {
            for (k in 0 until 8) {
                val angle = phase + 2 * PI * k / 8
                pillar(pen, floor.add(sin(angle) * 2.3, 0.0, cos(angle) * 2.3), blast - k % 2 * 2, DIRE, 0.45, 6.5, 13.0)
            }
            if (blast < 14) wheel(pen, floor.add(0.0, 0.3, 0.0), UP, 1.0 + 5.8 * (1 - Math.pow(1 - blast / 14, 2.0)), 0.5 * (1 - blast / 14), 0.14, phase, DIRE, 26)
            ashes(pen, floor, 1.0, 24, blast, phase, 1.1)
        }
        if (left < 0.03) return
        pen.lightAt(middle)
        val count = 10
        val flare = smooth(-2.0, 1.0, blast)
        val rimmed = smooth(hit - 14.0, hit - 6.0, t) * left
        for (i in 0 until count) {
            fun around(k: Double): Vec3 {
                val angle = t * 0.12 + 2 * PI * k / count
                return Vec3(sin(angle), 0.0, cos(angle))
            }
            val out = around(i.toDouble())
            val foot = middle.add(out.scale(radius))
            if (rimmed > 0.03) {
                pen.bar(foot, middle.add(around(i + 1.0).scale(radius)), out, 0.34 * rimmed, 0.16, i * 0.25f, SPIKE)
                pen.bar(foot.add(0.0, 0.2, 0.0), middle.add(around(i + 1.0).scale(radius)).add(0.0, 0.2, 0.0), out, 0.1 * rimmed, 0.2 * rimmed, i * 0.25f, DIRE)
            }
            // Кристалл: из пола, вверх по спирали, на своё место в короне
            val born = smooth(2.0 + i, 11.0 + i, t)
            val fly = smooth(hit - 27.0 + i, hit - 13.0 + i, t)
            if (born < 0.03) continue
            val tall = (if (i % 2 == 0) 1.7 else 1.1) * (1 + 0.25 * flare) * left
            val spread = 0.12 + 0.3 * flare
            val axis = UP.add(out.scale(Mth.lerp(fly, 0.35, spread))).normalize()
            val rest = foot.add(axis.scale(tall * 0.42))
            val rise = floor.add(around(i.toDouble()).scale(2.6)).add(0.0, tall * (0.45 - 1.0 * (1 - born)), 0.0)
            val at = rise.lerp(rest, fly).add(out.scale(0.7 * sin(PI * fly)))
            pen.gem(at, axis, tall * (1.0 + 0.5 * (1 - fly)), (0.5 + 0.2 * (1 - fly)) * left, i + 6 * fly * (1 - fly), if (i % 2 == 0) SPIKE else DIRE)
        }
    }
}
