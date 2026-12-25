package com.zomotsu.bossesmod.client

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import com.zomotsu.bossesmod.client.SolidEffects.CHARRED
import com.zomotsu.bossesmod.client.SolidEffects.ORB
import com.zomotsu.bossesmod.client.SolidEffects.Pen
import com.zomotsu.bossesmod.client.SolidEffects.ROT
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
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

// Геометрия атак Иссушителя: тень, обугленная кость, песок и огонь душ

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

/**
 * Тёмный пульс: головы кормят чёрную дыру между собой. На [hit] из неё вылетают нити, обвивают цель, на [land]
 * затягиваются и втягиваются обратно вместе с дырой.
 */
class HoleShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 18, Sheet.WITHER) {
    private val phase = boss.random.nextDouble() * 2 * PI

    fun center(): Vec3 {
        val heads = BossBones.heads(boss)
        val way = target.position().subtract(boss.position()).multiply(1.0, 0.0, 1.0).normalize()
        return heads[0].at.add(heads[1].at).add(heads[2].at).scale(1 / 3.0).add(way.scale(0.75))
    }

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val open = smooth(1.0, hit - 4.0, t) * (1 - smooth(land + 9.0, land + 16.0, t))
        if (open < 0.02) return
        val center = center()
        pen.lightAt(center)
        val goal = middle(target, partial)
        val way = goal.subtract(center).normalize()
        val radius = 0.52 * open * (1 + 0.06 * sin(t * 1.7) + 0.35 * smooth(hit - 1.0, hit + 1.0, t) * (1 - smooth(hit + 1.0, hit + 6.0, t)))
        pen.ball(center, radius, t * 0.2, VOID)
        // Вихрь вокруг дыры, наклонённый к зрителю сбоку
        val (side, up) = frame(way.add(0.0, 0.7, 0.0).normalize())
        for (arm in 0 until 4) {
            fun out(q: Double): Vec3 {
                val angle = phase + arm * PI / 2 + q * 2.6 - t * 0.42
                return side.scale(cos(angle)).add(up.scale(sin(angle)))
            }
            ribbon(pen, 9, 0.0, 1.0, 0.24 * open, 0.05, SHADE, { way }) { q -> center.add(out(q).scale(radius * 1.05 + 0.95 * open * q)) }
        }
        // Из каждой пасти к дыре
        val fed = smooth(3.0, 11.0, t) * (1 - smooth(hit + 1.0, hit + 5.0, t))
        if (fed > 0.02) BossBones.heads(boss).forEachIndexed { k, head ->
            val bend = head.at.add(head.way.scale(0.7)).add(0.0, 0.35 * sin(t * 0.6 + k * 2), 0.0)
            ribbon(pen, 8, 0.0, fed, 0.2, 0.08, SHADE, { up }) { s -> curve(head.at, bend, center, s) }
        }
        if (t >= hit) threads(pen, center, goal, way, t)
    }

    private fun threads(pen: Pen, center: Vec3, goal: Vec3, way: Vec3, t: Double) {
        val head = Math.pow(((t - hit) / (land - hit)).coerceIn(0.0, 1.0), 0.85) * (1 - smooth(land + 4.0, land + 14.0, t))
        if (head < 0.02) return
        val shut = smooth(land - 1.0, land + 2.0, t)
        val wrap = (target.bbWidth / 2 + 0.55).coerceIn(0.8, 2.2) * (1 - 0.4 * shut)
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
            val bend = center.lerp(entry, 0.45).add(side.scale(cos(fan) * 1.3)).add(up.scale(sin(fan) * 0.9 + 0.3))
            ribbon(pen, 26, 0.0, head, 0.2 + 0.07 * shut, 0.09, SHADE, { up }) { s ->
                if (s < split) curve(center, bend, entry, s / split).add(up.scale(0.12 * sin(s * 22 - t * 1.6) * (s / split) * (1 - s / split) * 4)) else coil((s - split) / (1 - split))
            }
        }
    }
}

/** Теневой шар: большой череп вырастает у средней пасти, летит дугой и кусает цель. За ним тянутся две ленты тени. */
class SkullShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 16, Sheet.WITHER) {
    private var launch: Vec3? = null
    private var bend = Vec3.ZERO
    private val lean = if (boss.random.nextBoolean()) 1.0 else -1.0

    private fun grown(t: Double) = smooth(1.0, hit - 5.0, t)

    private fun held(t: Double): Vec3 {
        val head = BossBones.heads(boss)[0]
        // К броску череп уже смотрит на цель, даже если голова в этом кадре ещё запрокинута
        val way = head.way.lerp(middle(target, 1f).subtract(head.at).normalize(), smooth(hit - 6.0, hit - 1.0, t))
        return head.at.add(way.scale(0.15 + 0.9 * grown(t)))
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
    private fun part(t: Double) = Math.pow(((t - hit) / (land - hit)).coerceIn(0.0, 1.0), 1.5)

    fun at(t: Double, partial: Float): Vec3 = if (t < hit) held(t) else flown(part(t), partial)

    private fun way(t: Double, partial: Float): Vec3 {
        if (t < hit) return middle(target, partial).subtract(held(t)).normalize()
        val s = part(t).coerceAtMost(0.97)
        // Летит дугой, но лицом к цели
        val along = flown(s + 0.03, partial).subtract(flown(s, partial)).normalize()
        return along.lerp(middle(target, partial).subtract(flown(0.0, partial)).normalize(), 0.65).normalize()
    }

    private fun size(t: Double) = 2.5 * grown(t) * (1 + 0.15 * smooth(land - 3.0, land.toDouble(), t)) * (1 - smooth(land + 1.0, land + 5.0, t))

    /** Глазницы, в них горит свет. */
    fun eyes(t: Double): List<Vec3> {
        val way = way(t, 1f)
        val (side, up) = frame(way)
        val size = size(t)
        return listOf(-1, 1).map { at(t, 1f).add(way.scale(size * 0.27)).add(side.scale(it * size * 0.13)).add(up.scale(size * 0.02)) }
    }

    override fun draw(pen: Pen, t: Double, partial: Float) {
        if (t < hit) return
        val head = part(t)
        val tail = smooth(land - 1.0, land + 11.0, t)
        if (tail >= 0.99) return
        for (k in 0..1) {
            fun out(s: Double): Vec3 {
                val angle = k * PI + s * 9 - t * 0.35
                return Vec3(cos(angle), sin(angle), 0.0)
            }
            ribbon(pen, 24, tail * head, head, 0.34, 0.1, SHADE, ::out) { s -> flown(s, partial).add(out(s).scale(0.32 * smooth(0.0, 0.2, s))) }
        }
    }

    override fun models(buffers: MultiBufferSource, stack: PoseStack, t: Double, partial: Float) {
        val at = at(t, partial)
        // У самых глаз череп закрыл бы экран
        val near = ((at.distanceTo(Minecraft.getInstance().gameRenderer.mainCamera.position) - 1.6) / 2).coerceIn(0.0, 1.0)
        val size = (size(t) * near).toFloat()
        if (size < 0.05f) return
        val way = way(t, partial)
        stack.pushPose()
        stack.translate(at.x, at.y, at.z)
        stack.mulPose(Axis.YP.rotation(atan2(-way.x, -way.z).toFloat()))
        // Щёлкает на лету и кусает в конце
        val bite = 0.35 * sin(t * 0.9) * smooth(hit.toDouble(), hit + 3.0, t) * (1 - smooth(land - 5.0, land - 3.0, t)) + 0.5 * smooth(land - 5.0, land - 2.0, t) * (1 - smooth(land - 1.0, land + 1.0, t))
        stack.mulPose(Axis.XP.rotation((asin(way.y.coerceIn(-1.0, 1.0)) + bite).toFloat()))
        stack.scale(-size, -size, size)
        stack.translate(0f, 0.25f, 0f)
        val model = MODEL ?: SkullModel(Minecraft.getInstance().entityModels.bakeLayer(ModelLayers.WITHER_SKULL)).also { MODEL = it }
        model.renderToBuffer(stack, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1)
        stack.popPose()
    }

    private companion object {
        val TEXTURE: ResourceLocation = ResourceLocation.withDefaultNamespace("textures/entity/wither/wither_invulnerable.png")
        var MODEL: SkullModel? = null
    }
}

/** Грязевая бомба: по бокам Иссушителя из песка душ вырываются два костяных корня и обрушиваются на цель; под ней лужа гнили. */
class RootsShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 32, Sheet.WITHER) {
    private val way = target.position().subtract(boss.position()).multiply(1.0, 0.0, 1.0).normalize()
    private val side = Vec3(-way.z, 0.0, way.x)
    private val phase = boss.random.nextDouble() * 2 * PI
    val feet = listOf(1, -1).map { ground(boss.position().add(side.scale(1.9 * it)).add(way.scale(0.6)), boss) }
    private val stains = feet.mapIndexed { k, foot -> Stain(foot, 1.35, 11, phase + k, 0.0, end.toDouble(), SAND) }
    private val puddle = Stain(ground(target.position(), target), 2.1, 20, phase, land - 1.0, end + 1.0, ROT)

    /** Точка корня [k] на доле [q] от земли к концу. */
    fun point(k: Int, q: Double, t: Double = age.toDouble(), partial: Float = 1f): Vec3 {
        val foot = feet[k].add(0.0, -0.2, 0.0)
        val hand = if (k == 0) 1 else -1
        val fall = Math.pow(((t - (land - 8.0)) / 8.0).coerceIn(0.0, 1.0), 1.8)
        val sway = 0.25 * sin(t * 0.35 + k * 2) * (1 - fall)
        val up = 4.6
        // Поднятый корень изогнут наружу, как рог; падая, он перекидывается через Иссушителя к цели
        val tip = foot.add(0.0, up, 0.0).add(way.scale(0.9 + sway)).add(side.scale(hand * -0.5))
        val bend = foot.add(0.0, up * 0.55, 0.0).add(side.scale(hand * 1.3)).add(way.scale(-0.7))
        val goal = target.getPosition(partial).add(0.0, target.bbHeight * 0.55, 0.0).add(side.scale(hand * target.bbWidth * 0.3))
        val over = foot.lerp(goal, 0.55).add(0.0, up * 1.15, 0.0).add(side.scale(hand * 0.8))
        return curve(foot, bend.lerp(over, fall), tip.lerp(goal, fall), q)
    }

    override fun draw(pen: Pen, t: Double, partial: Float) {
        stains.forEach { it.draw(pen, t) }
        puddle.draw(pen, t)
        val grown = smooth(11.0, hit - 2.0, t) * (1 - smooth(land + 9.0, land + 26.0, t))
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
                val width = 0.5 * (1 - 0.6 * i / pieces) * ((grown - a) / 0.15).coerceIn(0.35, 1.0)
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
}

/** Аура-сфера: из трёх пастей тянутся нити огня душ и сплетают у рёбер сферу. На [hit] грудь распахивается, сфера летит. */
class SphereShape(boss: LivingEntity, val target: Entity, private val hit: Int, private val land: Int) : Shape(boss, land + 10, Sheet.WITHER) {
    private var launch: Vec3? = null

    private fun held(): Vec3 {
        val ribs = BossBones.chest(boss)
        val way = target.position().subtract(boss.position()).multiply(1.0, 0.0, 1.0).normalize()
        return ribs.at.add(ribs.way.lerp(way, 0.6).normalize().scale(1.0))
    }

    private fun flown(s: Double, partial: Float): Vec3 = (launch ?: held().also { launch = it }).lerp(middle(target, partial), s)

    private fun part(t: Double) = Math.pow(((t - hit) / (land - hit)).coerceIn(0.0, 1.0), 1.15)

    fun at(t: Double, partial: Float): Vec3 = if (t < hit) held() else flown(part(t), partial)

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val at = at(t, partial)
        pen.lightAt(at)
        val grown = smooth(4.0, hit - 3.0, t)
        val size = 0.52 * grown * (1 + 0.07 * sin(t * 1.9)) * (1 - smooth(land - 0.5, land + 2.0, t))
        if (size > 0.02) {
            pen.ball(at, size, t * 0.5, ORB)
            // Кольца из тех же нитей
            for (k in 0 until 3) {
                val tilt = Vec3(sin(k * 2.1 + t * 0.13), 0.9, cos(k * 2.1 + t * 0.13)).normalize()
                val (a, b) = frame(tilt)
                ribbon(pen, 14, 0.0, 1.0, 0.1 * grown, 0.05, SOUL, { tilt }) { q ->
                    val angle = q * 2 * PI * 0.85 + t * 0.6 + k * 2
                    at.add(a.scale(cos(angle) * size * 1.4)).add(b.scale(sin(angle) * size * 1.4))
                }
            }
        }
        val fed = smooth(3.0, 9.0, t) * (1 - smooth(hit - 1.0, hit + 2.0, t))
        if (fed > 0.02) BossBones.heads(boss).forEachIndexed { k, head ->
            val bend = head.at.add(head.way.scale(0.6))
            val (a, b) = frame(at.subtract(head.at).normalize())
            for (twin in 0..1) ribbon(pen, 9, 0.0, fed, 0.1, 0.06, SOUL, { a }) { s ->
                val angle = s * 7 - t * 0.8 + twin * PI + k
                curve(head.at, bend, at, s).add(a.scale(cos(angle)).add(b.scale(sin(angle))).scale(0.13 * sin(PI * s)))
            }
        }
        if (t < hit) return
        // Хвосты держатся за рёбра, пока сфера не долетит
        val head = part(t)
        val tail = smooth(hit + 5.0, land + 7.0, t)
        val (a, b) = frame(middle(target, partial).subtract(flown(0.0, partial)).normalize())
        for (k in 0 until 3) {
            fun out(s: Double): Vec3 {
                val angle = k * 2 * PI / 3 + s * 8 - t * 0.7
                return a.scale(cos(angle)).add(b.scale(sin(angle)))
            }
            ribbon(pen, 20, tail * head, head, 0.17, 0.07, SOUL, ::out) { s -> flown(s, partial).add(out(s).scale(0.34 * smooth(0.0, 0.2, s))) }
        }
    }
}

/** Усиление: над головами из теней собирается корона чёрных шипов и на [hit] опускается на них. */
class CrownShape(boss: LivingEntity, private val hit: Int) : Shape(boss, hit + 24, Sheet.WITHER) {

    fun middle(t: Double): Vec3 {
        val heads = BossBones.heads(boss)
        val center = heads[0].at.add(heads[1].at).add(heads[2].at).scale(1 / 3.0)
        val way = Vec3.directionFromRotation(0f, boss.yBodyRot)
        return center.add(way.scale(-0.6)).add(0.0, 1.75 - 0.85 * smooth(hit - 5.0, hit.toDouble(), t), 0.0)
    }

    override fun draw(pen: Pen, t: Double, partial: Float) {
        val grown = smooth(4.0, 17.0, t) * (1 - smooth(hit + 13.0, hit + 22.0, t))
        val middle = middle(t)
        pen.lightAt(middle)
        val fed = smooth(2.0, 9.0, t) * (1 - smooth(hit - 2.0, hit + 2.0, t))
        val radius = 1.55 - 0.12 * smooth(hit - 5.0, hit.toDouble(), t)
        if (fed > 0.02) BossBones.heads(boss).forEachIndexed { k, head ->
            val angle = t * 0.12 + k * 2 * PI / 3
            val rim = middle.add(sin(angle) * radius, 0.0, cos(angle) * radius)
            ribbon(pen, 10, 0.0, fed, 0.17, 0.07, SHADE, { Vec3(0.0, 1.0, 0.0) }) { s -> curve(head.at, head.at.add(head.way.scale(1.1)), rim, s) }
        }
        if (grown < 0.03) return
        val count = 10
        val flare = smooth(hit - 2.0, hit + 1.0, t)
        for (i in 0 until count) {
            fun around(k: Double): Vec3 {
                val angle = t * 0.12 + 2 * PI * k / count
                return Vec3(sin(angle), 0.0, cos(angle))
            }
            val out = around(i.toDouble())
            val foot = middle.add(out.scale(radius))
            // Обод из двух полос и шип над ним
            pen.bar(foot, middle.add(around(i + 1.0).scale(radius)), out, 0.3 * grown, 0.12, i * 0.25f, SPIKE)
            val tall = (if (i % 2 == 0) 1.15 else 0.65) * grown * (1 + 0.2 * flare)
            val half = foot.add(out.scale(0.14 + 0.16 * flare)).add(0.0, tall * 0.55, 0.0)
            pen.bar(foot, half, out, 0.3, 0.2, i * 0.25f, SPIKE)
            pen.bar(half, half.add(out.scale(0.05)).add(0.0, tall * 0.45, 0.0), out, 0.15, 0.11, i * 0.25f + 0.25f, SPIKE)
        }
    }
}
