package com.zomotsu.bossesmod.client

import com.mojang.blaze3d.platform.GlStateManager
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.BufferBuilder
import com.mojang.blaze3d.vertex.BufferUploader
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.Tesselator
import com.mojang.blaze3d.vertex.VertexFormat
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.battle.BossKind
import com.zomotsu.bossesmod.battle.BossPose
import com.zomotsu.bossesmod.battle.MoveStyle
import com.zomotsu.bossesmod.network.BossMovePayload
import net.minecraft.client.Minecraft
import net.minecraft.client.ParticleStatus
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.Mth
import net.minecraft.util.RandomSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.Interaction
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.monster.ElderGuardian
import net.minecraft.world.entity.monster.warden.Warden
import net.minecraft.world.phys.Vec3
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Эффекты атак боссов: свои светящиеся частицы, лучи, кольца и волны с плавным переходом цвета. Всё рисуется на
 * клиенте своими спрайтами; сервер присылает только, кто, кого и чем бьёт.
 */
object MoveEffects {

    private val SPRITES = ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "textures/effect/moves.png")
    private val FLOW = ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "textures/effect/beam.png")
    private const val MAX_FX = 2500

    // Номера клеток в moves.png: восемь в ряду
    private const val GLOW = 0
    private const val CORE = 1
    private const val SPARK = 2
    private const val STAR = 3
    private const val STREAK = 6
    private const val PLAIN = 7
    private const val SMOKE = 8
    private const val FLAME = 16
    private const val DROP = 24
    private const val BUBBLE = 25
    private const val FOAM = 26
    private const val FLAKE = 27
    private const val SHARD = 29
    private const val CHIP = 30
    private const val LEAF = 31
    private const val BOLT = 32
    private const val PETAL = 36
    private const val FANG = 37
    private const val SLASH = 38
    private const val SPIRAL = 39
    private const val WISP = 40

    /** Дым и вода закрывают то, что за ними; свет прибавляется к картинке; поток — свет с бегущей текстурой луча. */
    private enum class Layer { COVER, LIGHT, FLOW }

    /** Вид типа атаки: цвета от раскалённого к остывшему, что летит от удара, и сколько у этого кадров. */
    private class Look(val bit: Int, val frames: Int, vararg val colors: Int) {
        /** Насколько частицы тяжёлые: искры падают, пламя поднимается. */
        var weight = 0.012f

        fun red(at: Float) = channel(at, 16)
        fun green(at: Float) = channel(at, 8)
        fun blue(at: Float) = channel(at, 0)

        private fun channel(at: Float, shift: Int): Float {
            val place = at.coerceIn(0f, 0.9999f) * (colors.size - 1)
            val index = place.toInt()
            return Mth.lerp(place - index, (colors[index] shr shift and 255) / 255f, (colors[index + 1] shr shift and 255) / 255f)
        }

        fun heavy(weight: Float): Look = apply { this.weight = weight }
    }

    private val NORMAL = Look(STAR, 1, 0xFFFFFF, 0xFFF4DC, 0xE8D9B8, 0xB8A888, 0x6A5E4C)
    private val LOOKS = mapOf(
        "fire" to Look(FLAME, 8, 0xFFF6C8, 0xFFD23C, 0xFF8A1E, 0xE0331A, 0x4A1210).heavy(-0.012f),
        "water" to Look(DROP, 1, 0xFFFFFF, 0xBFF2FF, 0x4FC3FF, 0x1F6FE8, 0x142A9C).heavy(0.03f),
        "ice" to Look(FLAKE, 2, 0xFFFFFF, 0xE2FBFF, 0x9FE6FF, 0x58B4F5, 0x2D5FD0).heavy(0.006f),
        "electric" to Look(BOLT, 4, 0xFFFFFF, 0xFFFBB0, 0xFFE23A, 0xFFB000, 0x9A5A00).heavy(0f),
        "psychic" to Look(SPIRAL, 1, 0xFFFFFF, 0xFFC9F2, 0xFF6FD0, 0xC33CFF, 0x4A1CC0).heavy(-0.004f),
        "ghost" to Look(WISP, 8, 0xF4D9FF, 0xB57BFF, 0x7A3BE0, 0x3E1C8C, 0x140A33).heavy(-0.008f),
        "dark" to Look(WISP, 8, 0xFFB8E8, 0xC03CFF, 0x6A22C0, 0x2A1258, 0x0C0618).heavy(-0.004f),
        "dragon" to Look(FLAME, 8, 0xFFFFFF, 0xD9C2FF, 0x9A6BFF, 0x4A4BFF, 0x1A2390).heavy(-0.008f),
        "poison" to Look(BUBBLE, 1, 0xF7C9FF, 0xD45BFF, 0x8E2BD0, 0x5C7A1E, 0x22330F).heavy(0.01f),
        "fighting" to Look(SPARK, 1, 0xFFFFFF, 0xB8F4FF, 0x4FC8FF, 0x1E7BFF, 0x12308F).heavy(0.004f),
        "rock" to Look(SHARD, 1, 0xFFFFFF, 0xFFE3B0, 0xFFB6D9, 0xB07CFF, 0x5A3CA8).heavy(0.03f),
        "ground" to Look(CHIP, 1, 0xFFE9B0, 0xE3B56B, 0xB07A3C, 0x7A4E24, 0x3C2614).heavy(0.04f),
        "steel" to Look(SPARK, 1, 0xFFFFFF, 0xE6EEF5, 0xAEBCCB, 0x6F7F92, 0x343E4C).heavy(0.03f),
        "grass" to Look(LEAF, 1, 0xF6FFC8, 0xB8F05A, 0x5FD03C, 0x2A8F2E, 0x124A1E).heavy(0.006f),
        "fairy" to Look(PETAL, 1, 0xFFFFFF, 0xFFE0F0, 0xFF9CCB, 0xF25CA8, 0x9A2C78).heavy(0.004f),
        "flying" to Look(WISP, 8, 0xFFFFFF, 0xE8F8FF, 0xB8E0FF, 0x86B4E8, 0x5070B0).heavy(0f),
        "bug" to Look(SPARK, 1, 0xFBFFC0, 0xD8F04A, 0x9CCB2C, 0x5A8A1E, 0x2A4A10).heavy(0.01f),
        "sculk" to Look(WISP, 8, 0xE8FFFF, 0x7CF5EA, 0x22C2C9, 0x0E6E82, 0x062A3C).heavy(-0.006f),
        "gem" to Look(SHARD, 1, 0xFFFFFF, 0xE6FFF4, 0xA6F0DC, 0x5CC0C4, 0x2A6C8C).heavy(0.03f),
        "soul" to Look(WISP, 8, 0xF2FFFF, 0x9CF2FF, 0x3CC4EE, 0x1C6FC4, 0x0E2A5C).heavy(-0.01f)
    )
    private val DAWN = Look(SPARK, 1, 0xFFFFFF, 0xFFF6D8, 0xFFE6A0, 0xFFD070, 0xC89040).heavy(-0.001f)
    private val FOAMY = Look(BUBBLE, 1, 0xFFFFFF, 0xE6FFFF, 0xA8F2FF, 0x62C8F0, 0x2A6CB0).heavy(-0.004f)
    private val SILT = Look(SMOKE, 8, 0xD8CDA0, 0xBDB086, 0x9A8E6A, 0x746A50, 0x4A4434)
    private val STARDUST = Look(STAR, 1, 0xFFFFFF, 0xFFF0FF, 0xE8C8FF, 0xB890FF, 0x6A48C0).heavy(0.0005f)
    private val SOOT = Look(SMOKE, 8, 0x4A3A5C, 0x2E2438, 0x1C1624, 0x120E18, 0x08060C)
    private val CHAR = Look(CHIP, 1, 0xA8A29C, 0x7A7674, 0x545256, 0x343236, 0x1A191C).heavy(0.04f)
    private val SOIL = Look(CHIP, 1, 0x7A5E4A, 0x5E4636, 0x463428, 0x30231B, 0x1C140F).heavy(0.04f)

    private val SLATE = Look(CHIP, 1, 0xA8AEB8, 0x7A7F89, 0x565A63, 0x393C43, 0x1D1E23).heavy(0.04f)

    // ---- То, что рисуется

    /** Кисть: место камеры, её оси и буфер текущего слоя. */
    private class Brush(val camera: Vec3, val right: Vector3f, val up: Vector3f, val look: Vector3f, val partial: Float) {
        lateinit var buffer: BufferBuilder
        /** Свет складывается с картинкой, и без запаса яркости всё залило бы белым. */
        var light = false

        fun vertex(x: Float, y: Float, z: Float, u: Float, v: Float, look: Look, tone: Float, alpha: Float) {
            val shade = if (light) 0.14f + tone.coerceAtLeast(0f) * 0.86f else tone
            val strength = alpha.coerceIn(0f, 1f) * if (light) 0.62f else 1f
            buffer.addVertex(x, y, z).setUv(u, v).setColor(look.red(shade), look.green(shade), look.blue(shade), strength)
        }

        /** Прямоугольник с серединой [at] и полуосями [a] и [b]. */
        fun sprite(at: Vec3, a: Vector3f, b: Vector3f, cell: Int, look: Look, tone: Float, alpha: Float) {
            val x = (at.x - camera.x).toFloat()
            val y = (at.y - camera.y).toFloat()
            val z = (at.z - camera.z).toFloat()
            // Частица у самых глаз закрыла бы экран, поэтому вблизи она тает
            val near = ((Mth.sqrt(x * x + y * y + z * z) - 1f - a.length() * 0.8f) / 2.2f).coerceIn(0f, 1f)
            if (near <= 0f || alpha <= 0.01f) return
            // Полпикселя отступа: при сглаживании не видно соседних клеток
            val u = (cell % 8 + 1 / 64f) / 8f
            val v = (cell / 8 + 1 / 64f) / 8f
            val s = (1 - 1 / 32f) / 8f
            vertex(x - a.x + b.x, y - a.y + b.y, z - a.z + b.z, u, v, look, tone, alpha * near)
            vertex(x + a.x + b.x, y + a.y + b.y, z + a.z + b.z, u + s, v, look, tone, alpha * near)
            vertex(x + a.x - b.x, y + a.y - b.y, z + a.z - b.z, u + s, v + s, look, tone, alpha * near)
            vertex(x - a.x - b.x, y - a.y - b.y, z - a.z - b.z, u, v + s, look, tone, alpha * near)
        }

        /** Спрайт лицом к камере, повёрнутый на [roll] радиан. */
        fun billboard(at: Vec3, size: Float, roll: Float, cell: Int, look: Look, tone: Float, alpha: Float, tall: Float = 1f) {
            val c = cos(roll) * size
            val s = sin(roll) * size
            val a = Vector3f(right.x * c + up.x * s, right.y * c + up.y * s, right.z * c + up.z * s)
            val b = Vector3f(up.x * c - right.x * s, up.y * c - right.y * s, up.z * c - right.z * s).mul(tall)
            sprite(at, a, b, cell, look, tone, alpha)
        }

        /** Спрайт, вытянутый вдоль [way]: правый край клетки смотрит вперёд. */
        fun streak(at: Vec3, way: Vec3, length: Float, width: Float, cell: Int, look: Look, tone: Float, alpha: Float) {
            val a = Vector3f(way.x.toFloat(), way.y.toFloat(), way.z.toFloat())
            if (a.lengthSquared() < 1e-6f) return
            a.normalize()
            val eye = at.subtract(camera)
            val b = Vector3f(a).cross(eye.x.toFloat(), eye.y.toFloat(), eye.z.toFloat())
            if (b.lengthSquared() < 1e-6f) return
            sprite(at, a.mul(length), b.normalize().mul(width), cell, look, tone, alpha)
        }
    }

    private abstract class Fx(val life: Int, val layer: Layer) {
        var age = 0
        open fun tick() {}
        abstract fun draw(brush: Brush)
        fun part(brush: Brush) = ((age + brush.partial) / life).coerceIn(0f, 1f)
    }

    /** Частица: летит сама или по [path], меняет цвет от [warm] к [cool] и размер. */
    private class Bit(
        life: Int, layer: Layer, val look: Look, val cell: Int, val frames: Int, var at: Vec3, var speed: Vec3,
        val from: Float, val to: Float, val warm: Float = 0f, val cool: Float = 1f, val weight: Float = 0f, val drag: Float = 0.92f,
        val alpha: Float = 1f, var roll: Float = 0f, val spin: Float = 0f, val stretch: Float = 0f, val tall: Float = 1f,
        val path: ((Float) -> Vec3)? = null
    ) : Fx(life, layer) {
        private var old = at

        override fun tick() {
            old = at
            if (path != null) return
            speed = speed.scale(drag.toDouble()).subtract(0.0, weight.toDouble(), 0.0)
            at = at.add(speed)
        }

        override fun draw(brush: Brush) {
            val part = part(brush)
            val place = path?.invoke(age + brush.partial) ?: old.lerp(at, brush.partial.toDouble())
            val size = Mth.lerp(1 - (1 - part) * (1 - part), from, to)
            val tone = Mth.lerp(part, warm, cool)
            // Быстро загорается, долго гаснет
            val shown = alpha * (part * life / 2f).coerceAtMost(1f) * (1 - part * part * part)
            val frame = cell + if (frames == 1) 0 else if (cell == SMOKE || cell == FLAME) (part * frames).toInt().coerceAtMost(frames - 1)
                else (age / 2 + (roll * 10).toInt()).mod(frames)
            if (stretch > 0f) {
                val way = path?.let { it(age + brush.partial + 0.5f).subtract(it(age + brush.partial - 0.5f)) } ?: speed
                brush.streak(place, way, size * stretch, size, frame, look, tone, shown)
            } else {
                brush.billboard(place, size, roll + spin * (age + brush.partial), frame, look, tone, shown, tall)
            }
        }
    }

    /** Кольцо с мягкими краями в плоскости с осью [axis]. */
    private class Ring(
        life: Int, val look: Look, val at: (Float) -> Vec3, val axis: Vec3, val from: Float, val to: Float, val width: Float,
        val alpha: Float = 1f, val wave: Float = 0f, val warm: Float = 0f, val cool: Float = 1f
    ) : Fx(life, Layer.LIGHT) {

        override fun draw(brush: Brush) {
            val part = part(brush)
            val grown = Mth.lerp(1 - (1 - part) * (1 - part), from, to)
            val n = Vector3f(axis.x.toFloat(), axis.y.toFloat(), axis.z.toFloat()).normalize()
            val a = if (Math.abs(n.y) > 0.9f) Vector3f(1f, 0f, 0f) else Vector3f(n).cross(0f, 1f, 0f).normalize()
            val b = Vector3f(n).cross(a)
            val place = at(age + brush.partial).subtract(brush.camera)
            val shown = alpha * (1 - part * part) * (part * life / 2f).coerceAtMost(1f)
            val band = width * (1 - part * 0.4f)
            val count = 56
            val u = (PLAIN + 0.5f) / 8
            val v = 0.5f / 8
            fun point(i: Int, layer: Int) {
                val angle = 2 * PI.toFloat() * i / count
                val radius = (grown + (layer - 1) * band).coerceAtLeast(0f) * (1 + wave * sin(angle * 7 + age * 0.9f + brush.partial * 0.9f))
                val c = cos(angle) * radius
                val s = sin(angle) * radius
                val x = place.x.toFloat() + a.x * c + b.x * s
                val y = place.y.toFloat() + a.y * c + b.y * s
                val z = place.z.toFloat() + a.z * c + b.z * s
                val near = ((Mth.sqrt(x * x + y * y + z * z) - 0.6f) / 2f).coerceIn(0f, 1f)
                // Внутрь кольцо гаснет дальше по цвету, чем наружу
                val tone = Mth.lerp(part, warm, cool) + if (layer == 0) 0.45f else if (layer == 2) 0.2f else 0f
                brush.vertex(x, y, z, u, v, look, tone, if (layer == 1) shown * near else 0f)
            }
            for (i in 0 until count) for (layer in 0..1) {
                point(i, layer); point(i + 1, layer); point(i + 1, layer + 1); point(i, layer + 1)
            }
        }
    }

    /** Снопы света из тела [at]: прорываются по одному, больше вверх, медленно вращаются. */
    private class Shafts(
        life: Int, val look: Look, val count: Int, val reach: Float, val turn: Float, val wide: Double = 1.0, val holes: (() -> List<BossBones.Spot>)? = null, val at: () -> Vec3
    ) : Fx(life, Layer.LIGHT) {

        override fun draw(brush: Brush) {
            val time = age + brush.partial
            val middle = at().subtract(brush.camera)
            val spots = holes?.invoke()
            val u = (PLAIN + 0.5f) / 8
            val v = 0.5f / 8
            val fade = ((life - time) / 2f).coerceIn(0f, 1f)
            for (i in 0 until count) {
                // Первые редкие, потом всё чаще
                val born = life * 0.86f * Mth.sqrt(i / count.toFloat())
                val open = ((time - born) / 4f).coerceIn(0f, 1f)
                if (open <= 0f) continue
                val y = 1 - 1.5f * (i * 0.618034f + 0.3f).mod(1f)
                val flat = Mth.sqrt((1 - y * y).coerceAtLeast(0f))
                val yaw = i * 2.4f + turn * 6 + time * 0.012f * (if (i % 2 == 0) 1 else -1)
                val spot = spots?.getOrNull(i)
                val center = spot?.at?.subtract(spot.way.scale(0.8))?.subtract(brush.camera) ?: middle
                val way = spot?.way ?: Vec3((sin(yaw) * flat).toDouble(), y.toDouble(), (cos(yaw) * flat).toDouble())
                val far = center.add(way.scale((reach * (0.65f + 0.35f * sin(i * 1.7f)) * open).toDouble()))
                val side = way.cross(center).normalize()
                fun shaft(broad: Double, tone: Float, alpha: Float) {
                    val end = side.scale(broad)
                    val root = side.scale(broad * 0.12)
                    fun corner(p: Vec3, shown: Float) = brush.vertex(p.x.toFloat(), p.y.toFloat(), p.z.toFloat(), u, v, look, tone, shown * fade)
                    corner(center.subtract(root), alpha); corner(far.subtract(end), 0f); corner(far.add(end), 0f); corner(center.add(root), alpha)
                }
                val size = wide * (1.1 + 0.9 * ((i * 0.37) % 1.0))
                shaft(size * 1.7, 0.5f, 0.75f)
                shaft(size * 0.7, 0f, 1f)
            }
        }
    }

    /** Луч из трёх слоёв с бегущей текстурой: широкое сияние, поток и белая сердцевина. */
    private class Beam(
        life: Int, val look: Look, val start: () -> Vec3, val end: () -> Vec3, val width: Float, val alpha: Float = 1f, val core: Boolean = true
    ) : Fx(life, Layer.FLOW) {

        override fun draw(brush: Brush) {
            val time = age + brush.partial
            val part = part(brush)
            // Выстреливает за два тика, под конец сужается
            val reach = (time / 2.5f).coerceAtMost(1f)
            val open = (time / 2f).coerceAtMost(1f) * (1 - Mth.clamp((part - 0.65f) / 0.35f, 0f, 1f)) * (1 + 0.12f * sin(time * 2.4f))
            val from = start().subtract(brush.camera)
            val full = end().subtract(brush.camera)
            val to = from.lerp(full, reach.toDouble())
            val way = to.subtract(from)
            val length = way.length().toFloat()
            if (length < 0.05f || open <= 0f) return
            val pieces = 20
            fun strip(size: Float, tone: Float, strength: Float, scroll: Float) {
                fun point(i: Int, hand: Float) {
                    val along = i / pieces.toFloat()
                    val at = from.lerp(to, along.toDouble())
                    val side = way.cross(at).normalize()
                    // У рта узкий, у цели расширяется
                    val wide = size * open * (0.45f + 0.55f * Mth.sqrt(along)) * (1 + 0.1f * sin(along * 14 - time * 1.3f))
                    val near = ((at.length().toFloat() - 0.8f) / 2f).coerceIn(0f, 1f)
                    val shade = tone + 0.22f * sin(along * 9 - time * 0.9f)
                    brush.vertex(
                        (at.x + side.x * hand * wide).toFloat(), (at.y + side.y * hand * wide).toFloat(), (at.z + side.z * hand * wide).toFloat(),
                        along * length / 4f - time * scroll, 0.5f + hand * 0.49f, look, shade, strength * alpha * near
                    )
                }
                for (i in 0 until pieces) { point(i, -1f); point(i + 1, -1f); point(i + 1, 1f); point(i, 1f) }
            }
            strip(width * 2.3f, 0.8f, 0.55f, 0.05f)
            strip(width * 1.25f, 0.5f, 0.9f, 0.13f)
            if (core) strip(width * 0.5f, 0f, 1f, 0.2f)
        }
    }

    /** Стена воды: гладкая волна с завитым гребнем, от тёмного низа к белой пене. */
    private class Wave(life: Int, val look: Look, val from: Vec3, val way: Vec3, val floor: Double, val reach: Double) : Fx(life, Layer.COVER) {
        val side = Vec3(way.z, 0.0, -way.x)

        fun point(column: Float, row: Float, time: Float): Vec3 {
            val part = time / life
            val edge = 1 - column * column
            val height = 3.6f * Mth.sqrt(edge.coerceAtLeast(0f)) * sin(PI.toFloat() * Mth.sqrt(part)) * (1 + 0.1f * sin(column * 9 + time * 0.5f))
            val curl = row * PI.toFloat() * 0.72f
            val along = 1.0 + (reach + 4) * part - column * column * 2.2 + (1 - cos(curl)) * height * 0.42 - 0.9 * height * 0.4
            return from.add(way.scale(along)).add(side.scale(column * 7.5)).let { Vec3(it.x, floor + 0.05 + sin(curl * 0.8f) * height, it.z) }
        }

        override fun draw(brush: Brush) {
            val time = age + brush.partial
            val columns = 30
            val rows = 10
            val fade = (1 - Mth.clamp((time / life - 0.8f) / 0.2f, 0f, 1f))
            fun vertex(c: Int, r: Int) {
                val row = r / rows.toFloat()
                val at = point(c / columns.toFloat() * 2 - 1, row, time).subtract(brush.camera)
                val near = ((at.length().toFloat() - 0.8f) / 2.5f).coerceIn(0f, 1f)
                val tone = 1 - row.pow15() + 0.1f * sin(c * 1.9f + r * 1.1f - time * 0.8f)
                brush.vertex(at.x.toFloat(), at.y.toFloat(), at.z.toFloat(), (PLAIN + 0.5f) / 8, 0.5f / 8, look, tone, (0.5f + 0.4f * row) * fade * near)
            }
            for (c in 0 until columns) for (r in 0 until rows) { vertex(c, r); vertex(c + 1, r); vertex(c + 1, r + 1); vertex(c, r + 1) }
        }

        private fun Float.pow15() = this * Mth.sqrt(this)
    }

    // ---- Ход атаки

    private class Move(val boss: LivingEntity, val target: Entity, val style: MoveStyle, val look: Look, val hit: Int) {
        var ticks = 0
        val kind = BossKind.of(boss)
        val big = if (kind == BossKind.DRAGON) 1.8 else 1.0
        val land = hit + style.landAfter(target.position().subtract(boss.position()).horizontalDistance())

        fun way(): Vec3 = target.position().subtract(boss.position()).multiply(1.0, 0.0, 1.0).normalize()

        fun mouth(): Vec3 =
            if (kind == BossKind.WITHER) BossBones.heads(boss)[0].at
            else if (style >= MoveStyle.SONIC || kind == BossKind.GUARDIAN || kind == BossKind.DRAGON) BossBones.chest(boss).at
            else boss.position().add(0.0, boss.bbHeight * 0.7, 0.0).add(way().scale(boss.bbWidth / 2 + 0.6))

        fun goal(): Vec3 = target.boundingBox.center
    }

    /** Босс, который умирает. */
    private class Perish(val boss: LivingEntity) {
        val shape = when (boss) {
            is WitherBoss -> WitherFinale(boss)
            is EnderDragon -> DragonFinale(boss)
            is ElderGuardian -> GuardianFinale(boss)
            else -> PerishShape(boss)
        }
        var ticks = 0
    }

    private val perishing = ArrayList<Perish>()
    private val moves = ArrayList<Move>()
    private val effects = ArrayList<Fx>()
    private val random = RandomSource.create()

    fun onMove(payload: BossMovePayload) {
        val level = Minecraft.getInstance().level ?: return
        val boss = level.getEntity(payload.boss) as? LivingEntity ?: return
        val target = level.getEntity(payload.target) ?: return
        // Промах летит в невидимую цель; свою ширину она сама не пересчитывает
        if (target is Interaction) target.refreshDimensions()
        moves.add(Move(boss, target, payload.style() ?: return, LOOKS[payload.look] ?: NORMAL, payload.hit))
    }

    fun onPerish(boss: LivingEntity) {
        if (BossFinale.pose(boss) == null || perishing.any { it.boss === boss }) return
        val perish = Perish(boss)
        perishing.add(perish)
        SolidEffects.add(perish.shape)
    }

    /** Сколько тиков осталось до удара босса; меньше нуля — удар уже был, null — он сейчас не бьёт. */
    fun beforeLanding(boss: LivingEntity): Int? = moves.lastOrNull { it.boss === boss }?.let { it.land - it.ticks }

    fun reset() {
        moves.clear()
        perishing.clear()
        effects.clear()
        SolidEffects.reset()
        CameraShake.reset()
        BossBones.reset()
    }

    fun tick() {
        val minecraft = Minecraft.getInstance()
        if (minecraft.level == null) return reset()
        if (minecraft.isPaused) return
        effects.removeIf { ++it.age >= it.life }
        effects.forEach { it.tick() }
        SolidEffects.tick()
        CameraShake.tick()
        perishing.removeIf { perish ->
            perish.ticks++
            when (perish.shape) {
                is PerishShape -> play(perish, perish.shape)
                is DragonFinale -> shatter(perish, perish.shape)
                is GuardianFinale -> sink(perish, perish.shape)
                else -> extinguish(perish)
            }
            perish.ticks > BossFinale.end(perish.boss) + 46
        }
        moves.removeIf { move ->
            move.ticks++
            if (move.boss.isRemoved) return@removeIf true
            play(move)
            move.ticks > move.land + 24
        }
    }

    /** Мелочь зависит от настройки «Частицы»; лучи, кольца и волны видны всегда. */
    private fun count(full: Int): Int = when (Minecraft.getInstance().options.particles().get()) {
        ParticleStatus.MINIMAL -> (full + 3) / 4
        ParticleStatus.DECREASED -> (full * 3 + 3) / 5
        else -> full
    }

    private fun add(fx: Fx) {
        if (effects.size < MAX_FX) effects.add(fx)
    }

    private fun direction(): Vec3 {
        val yaw = random.nextDouble() * 2 * PI
        val y = random.nextDouble() * 2 - 1
        val flat = Math.sqrt(1 - y * y)
        return Vec3(sin(yaw) * flat, y, cos(yaw) * flat)
    }

    private fun roll() = random.nextFloat() * 2 * PI.toFloat()

    /** Кусочек своего типа: язык пламени, снежинка, капля, молния. */
    private fun bit(look: Look, at: Vec3, speed: Vec3, size: Float, life: Int, drag: Float = 0.9f, warm: Float = 0f) {
        val upright = look.bit == FLAME || look.bit == WISP
        val solid = look.bit == LEAF || look.bit == CHIP || look.bit == PETAL
        add(Bit(
            life, if (solid) Layer.COVER else Layer.LIGHT, look, look.bit, look.frames, at, speed, size, size * 0.35f, warm, if (solid) 0.75f else 0.9f,
            look.weight, drag, roll = if (upright) (random.nextFloat() - 0.5f) * 0.9f else roll(), spin = if (upright) 0f else (random.nextFloat() - 0.5f) * 0.4f,
            stretch = if (look.bit == DROP) 1.3f else 0f
        ))
    }

    private fun glow(look: Look, at: Vec3, size: Float, life: Int, tone: Float, alpha: Float, speed: Vec3 = Vec3.ZERO) =
        add(Bit(life, Layer.LIGHT, look, GLOW, 1, at, speed, size, size * 0.6f, tone, tone + 0.3f, alpha = alpha))

    private fun smoke(look: Look, at: Vec3, speed: Vec3, size: Float, life: Int, alpha: Float = 0.5f) =
        add(Bit(life, Layer.COVER, look, SMOKE, 8, at, speed, size * 0.5f, size, 0.55f, 1f, -0.004f, 0.88f, alpha, roll(), (random.nextFloat() - 0.5f) * 0.05f))

    /** Глыбы, сердце и столбы рисует [PerishShape]; здесь вспышки, утекающий свет и души, которые Варден отпускает. */
    private fun play(perish: Perish, shape: PerishShape) {
        val t = perish.ticks
        val boss = perish.boss
        val look = LOOKS.getValue("sculk")
        val hit = BossPose.PERISH.hitTick
        val floor = Vec3(boss.x, boss.y + 0.15, boss.z)
        val up = Vec3(0.0, 1.0, 0.0)
        val chest = if (t < BossFinale.END) BossBones.chest(boss).at else floor.add(0.0, 1.6, 0.0)
        val heart = shape.heart(t.toDouble())
        when (t) {
            BossFinale.KNEEL -> {
                CameraShake.kick(floor, 2f)
                add(Ring(12, look, { floor }, up, 0.5f, 3.5f, 0.6f, 0.6f))
                repeat(count(16)) { chip(floor.add(random.nextGaussian() * 0.7, 0.1, random.nextGaussian() * 0.7), 0.13) }
            }
            hit -> {
                CameraShake.kick(chest, 3.6f)
                flash(look, chest, 3.4f)
                for (i in 0..2) add(Ring(14 + i * 4, look, { chest }, if (i == 0) up else direction(), 0.3f, 3.4f + i, 0.5f, 0.9f))
                repeat(count(34)) { bit(look, chest, direction().scale(0.2 + random.nextDouble() * 0.3), 0.3f, 20, 0.92f) }
            }
            BossFinale.END -> {
                CameraShake.kick(heart, 5f)
                SceneMood.flash()
                flash(look, heart, 5f)
                flash(look, floor.add(0.0, 1.8, 0.0), 4f)
                add(Ring(22, look, { heart }, Minecraft.getInstance().gameRenderer.mainCamera.position.subtract(heart), 0.4f, 6f, 0.9f, 1f))
                add(Ring(30, look, { floor }, up, 0.6f, 15f, 1.5f, 1f, 0.02f))
                repeat(count(60)) { bit(look, heart, direction().scale(0.15 + random.nextDouble() * 0.45), 0.3f + random.nextFloat() * 0.2f, 24 + random.nextInt(14), 0.92f) }
                repeat(count(20)) { smoke(look, floor.add(random.nextGaussian(), 0.4 + random.nextDouble() * 2.6, random.nextGaussian()), direction().scale(0.08), 1.8f, 30, 0.45f) }
            }
        }
        if (t in BossFinale.BEATS) {
            CameraShake.kick(chest, 0.8f + t * 0.012f)
            flash(look, chest, 0.9f + t * 0.014f)
            add(Ring(12, look, { floor }, up, 0.6f, 2.4f + t * 0.05f, 0.5f, 0.75f))
        }
        if (t in BossFinale.LOOSE_BEATS) {
            CameraShake.kick(heart, 1.5f)
            flash(look, heart, 2f)
            add(Ring(12, look, { floor }, up, 0.6f, 6.5f, 0.6f, 0.7f))
            add(Ring(9, look, { age -> heart.add(0.0, age * 0.02, 0.0) }, Minecraft.getInstance().gameRenderer.mainCamera.position.subtract(heart), 0.4f, 2.2f, 0.4f, 0.8f))
        }
        // Свет сочится из трещин, всё сильнее
        if (t in 30 until BossFinale.END) repeat(count(1 + t / 24)) {
            val angle = random.nextDouble() * 2 * PI
            val at = floor.add(sin(angle) * 0.75, 0.2 + random.nextDouble() * 2.2, cos(angle) * 0.75)
            bit(look, at, Vec3(sin(angle) * 0.03, 0.04 + random.nextDouble() * 0.05, cos(angle) * 0.03), 0.2f, 18, 0.97f)
        }
        if (t in hit until BossFinale.END) glow(look, heart, 1.5f, 3, 0.25f, 0.6f)
        // Души уходят вверх широкой спиралью
        if (t in BossFinale.END + 2..BossFinale.END + 34) repeat(count(3)) {
            val angle = t * 0.45 + it * 2.1 + random.nextDouble() * 0.5
            val away = 0.6 + random.nextDouble() * 2.4
            bit(look, floor.add(sin(angle) * away, random.nextDouble() * 1.2, cos(angle) * away), Vec3(cos(angle) * 0.07, 0.16 + random.nextDouble() * 0.12, -sin(angle) * 0.07), 0.34f, 34, 0.985f)
        }
    }

    /** Души, осколки и черепа рисует [WitherFinale]; здесь вспышки, дым погасших голов и пылинки в луче света. */
    private fun extinguish(perish: Perish) {
        val t = perish.ticks
        val boss = perish.boss
        val look = LOOKS.getValue("dark")
        val soul = LOOKS.getValue("soul")
        val hit = BossPose.EXTINGUISH.hitTick
        val last = BossFinale.WITHER_END
        val floor = Vec3(boss.x, boss.y + 0.15, boss.z)
        val up = Vec3(0.0, 1.0, 0.0)
        val chest = if (t < last) BossBones.chest(boss).at else floor.add(0.0, 2.2, 0.0)
        if (t < last) {
            val heads = BossBones.heads(boss).let { listOf(it[1], it[2], it[0]) }
            for ((i, dies) in BossFinale.HEADS.withIndex()) {
                val spot = heads[i]
                // Перед тем как погаснуть, пасть разгорается
                if (t in dies - 9 until dies) glow(soul, spot.at.add(spot.way.scale(0.3)), 0.4f + (t - dies + 9) * 0.12f, 3, 0.3f, 0.6f)
                if (t == dies) {
                    CameraShake.kick(spot.at, if (i == 2) 2.6f else 1.7f)
                    flash(soul, spot.at.add(spot.way.scale(0.4)), if (i == 2) 2.6f else 1.9f)
                    add(Ring(13, soul, { spot.at }, spot.way, 0.25f, 2.6f, 0.4f, 0.9f))
                    add(Ring(14, soul, { floor }, up, 0.6f, 5f + i, 0.6f, 0.7f))
                    repeat(count(22)) { bit(soul, spot.at, direction().scale(0.12 + random.nextDouble() * 0.2).add(0.0, 0.08, 0.0), 0.3f, 22, 0.94f) }
                }
                if (t in dies..hit && t % 3 == 0) smoke(SOOT, spot.at.add(direction().scale(0.25)), Vec3(0.0, 0.06, 0.0), 0.8f, 22, 0.45f)
            }
        }
        if (t == hit) {
            CameraShake.kick(chest, 3.6f)
            flash(look, chest, 3.4f)
            for (i in 0..1) add(Ring(14 + i * 5, look, { chest }, if (i == 0) up else direction(), 0.3f, 4f + i, 0.5f, 0.9f))
        }
        if (t in hit until last) {
            glow(look, chest, 1.4f + (t - hit) * 0.06f, 3, 0.25f, 0.55f)
            repeat(count(3)) {
                val from = chest.add(direction().scale(3.0 + random.nextDouble() * 1.5))
                bit(look, from, chest.subtract(from).scale(0.085), 0.26f, 13, 0.99f)
            }
            if (t % 7 == 0) CameraShake.kick(chest, 0.7f + (t - hit) * 0.05f)
        }
        if (t == last) {
            SceneMood.part(boss.position())
            CameraShake.kick(chest, 6f)
            flash(look, chest, 6f)
            flash(soul, chest, 4f)
            add(Ring(20, look, { chest }, Minecraft.getInstance().gameRenderer.mainCamera.position.subtract(chest), 0.4f, 7f, 0.9f, 1f))
            add(Ring(30, soul, { floor }, up, 0.6f, 16f, 1.5f, 1f, 0.02f))
            repeat(count(56)) { bit(if (it % 3 == 0) soul else look, chest, direction().scale(0.15 + random.nextDouble() * 0.5), 0.32f + random.nextFloat() * 0.2f, 24 + random.nextInt(14), 0.92f) }
            repeat(count(26)) { smoke(SOOT, chest.add(direction().scale(1.2)), direction().scale(0.16), 2.2f, 34, 0.6f) }
        }
        // Пылинки плывут в луче света
        if (t in last + 14..last + 46) repeat(count(2)) {
            bit(DAWN, floor.add(random.nextGaussian() * 1.1, 0.3 + random.nextDouble() * 4, random.nextGaussian() * 1.1), Vec3(random.nextGaussian() * 0.01, 0.02 + random.nextDouble() * 0.02, random.nextGaussian() * 0.01), 0.13f, 30, 0.99f)
        }
    }

    /** Шипы, столб и дух рисует [GuardianFinale]; здесь пузыри, муть со дна и вспышки. */
    private fun sink(perish: Perish, shape: GuardianFinale) {
        val t = perish.ticks
        val boss = perish.boss
        val look = LOOKS.getValue("sculk")
        val hit = BossPose.SINK.hitTick
        val last = BossFinale.GUARDIAN_END
        val body = shape.center(t.toDouble())
        val eye = Minecraft.getInstance().gameRenderer.mainCamera.position
        val up = Vec3(0.0, 1.0, 0.0)
        fun bubble(at: Vec3, speed: Vec3, size: Float, life: Int) = bit(FOAMY, at, speed, size, life, 0.96f)
        // Глаз вспыхивает перед каждым морганием, всё слабее
        for ((i, blink) in BossFinale.BLINKS.withIndex()) {
            val pupil = if (t < last) BossBones.chest(boss) else break
            if (t == blink) {
                CameraShake.kick(pupil.at, 0.9f)
                add(Ring(16, look, { pupil.at }, pupil.way, 0.3f, 3.6f - i * 0.5f, 0.4f, 0.75f - i * 0.12f))
                repeat(count(5)) { bubble(pupil.at.add(direction().scale(0.9)), Vec3(0.0, 0.05, 0.0), 0.13f, 26) }
            }
        }
        val open = GuardianPoses.open(t.toDouble()).toFloat()
        if (t < BossFinale.BLINKS.last() && open > 0.1f) BossBones.chest(boss).let { glow(look, it.at.add(it.way.scale(0.3)), (1.5f - t * 0.018f) * open, 3, 0.2f, 0.75f * open) }
        for (i in 0 until 12) if (t == Mth.ceil(GuardianFinale.falls(i))) {
            val spot = BossBones.spikes(boss)[i]
            repeat(count(9)) { bubble(spot.at.subtract(spot.way.scale(0.5)), spot.way.scale(0.1).add(direction().scale(0.04)), 0.12f + random.nextFloat() * 0.1f, 28) }
        }
        if (t in 40 until hit && t % 2 == 0) bubble(body.add(direction().scale(0.9)), Vec3(0.0, 0.07, 0.0), 0.14f, 30)
        if (t == BossFinale.REST && shape.landed) {
            CameraShake.kick(body, 1.8f)
            repeat(count(22)) {
                val yaw = random.nextDouble() * 2 * PI
                smoke(SILT, body.add(sin(yaw) * 1.2, -1.0, cos(yaw) * 1.2), Vec3(sin(yaw) * 0.09, 0.02, cos(yaw) * 0.09), 1.5f, 44, 0.4f)
            }
        }
        if (t == hit) {
            CameraShake.kick(body, 2.4f)
            flash(look, body, 3f)
            add(Ring(14, look, { body }, up, 0.5f, 5f, 0.5f, 0.8f))
            // Свет рвётся из гнёзд, где были шипы
            add(Shafts(last - hit, look, 12, 7f, 0f, 0.55, { BossBones.spikes(boss) }) { shape.center(perish.ticks.toDouble()) })
        }
        if (t in hit until last) {
            glow(look, body, 1.6f + (t - hit) * 0.09f, 3, 0.2f, 0.45f)
            for (spot in BossBones.spikes(boss)) if (random.nextInt(3) == 0) bubble(spot.at, spot.way.scale(0.16 + 0.006 * (t - hit)), 0.14f + random.nextFloat() * 0.1f, 22)
            if (t % 6 == 0) CameraShake.kick(body, 0.7f + (t - hit) * 0.05f)
        }
        if (t == last - 1) {
            CameraShake.kick(eye, 5f)
            SceneMood.flash()
            flash(look, body, 6f)
            add(Ring(20, look, { body }, eye.subtract(body), 0.5f, 8f, 0.9f, 1f))
            add(Ring(30, look, { body.subtract(0.0, 0.8, 0.0) }, up, 0.6f, 16f, 1.3f, 0.9f))
            repeat(count(70)) { bubble(body, direction().scale(0.12 + random.nextDouble() * 0.4), 0.16f + random.nextFloat() * 0.22f, 30 + random.nextInt(16)) }
            if (shape.landed) repeat(count(16)) { smoke(SILT, body.add(random.nextGaussian(), -0.9, random.nextGaussian()), direction().multiply(0.14, 0.03, 0.14), 2f, 44, 0.4f) }
        }
        if (t == last + 1) add(Beam(44, look, { shape.heart.subtract(0.0, 1.0, 0.0) }, { shape.heart.add(0.0, 13.0, 0.0) }, 1.5f, 0.4f, core = false))
        if (t in last + 6..last + 46 && t % 2 == 0) glow(look, shape.heart.add(0.0, shape.rise((t - last).toDouble()), 0.0), 3.4f, 5, 0.1f, 0.3f)
        // Столб кипит
        if (t in last..last + 40) repeat(count(6)) {
            val yaw = random.nextDouble() * 2 * PI
            val away = 0.3 + random.nextDouble() * 1.1
            bubble(body.add(sin(yaw) * away, -0.9 + random.nextDouble() * 1.5, cos(yaw) * away), Vec3(sin(yaw) * 0.02, 0.24 + random.nextDouble() * 0.16, cos(yaw) * 0.02), 0.14f + random.nextFloat() * 0.24f, 34)
        }
    }

    /** Ленты, созвездие и трещину по луне рисует [DragonFinale]; здесь вспышки, искры и звёздная пыль. */
    private fun shatter(perish: Perish, shape: DragonFinale) {
        val t = perish.ticks
        val look = LOOKS.getValue("dragon")
        val pink = LOOKS.getValue("psychic")
        val hit = BossPose.SHATTER.hitTick
        val last = BossFinale.DRAGON_END
        val dash = DragonFinale.DASH.toInt()
        val body = shape.center(t.toDouble())
        val eye = Minecraft.getInstance().gameRenderer.mainCamera.position
        val up = Vec3(0.0, 1.0, 0.0)
        // Падает, теряя искры
        if (t in 1..30) {
            repeat(count(3)) { bit(look, body.add(direction().scale(3.0)), Vec3(0.0, 0.05, 0.0), 0.32f, 24, 0.97f) }
            if (t % 3 == 0) smoke(SOOT, body.add(direction().scale(2.0)), Vec3(0.0, 0.08, 0.0), 2.2f, 26, 0.4f)
        }
        // Внизу, за краем, разгорается свет
        if (t in dash - 12 until dash) glow(look, body, 3f + (t - dash + 12) * 0.5f, 3, 0.25f, 0.5f)
        if (t == dash) {
            CameraShake.kick(eye, 3f)
            flash(look, body, 6f)
            for (i in 0..2) add(Ring(16 + i * 4, look, { body.add(0.0, i * 2.5, 0.0) }, up, 0.8f, 8f - i * 1.5f, 0.8f, 0.9f))
        }
        if (t in dash until hit) repeat(count(7)) {
            bit(if (it % 3 == 0) pink else look, body.add(direction().scale(1.8)), Vec3(random.nextGaussian() * 0.05, -0.15 - random.nextDouble() * 0.2, random.nextGaussian() * 0.05), 0.42f, 22, 0.95f)
        }
        if (t == hit) {
            CameraShake.kick(eye, 3.6f)
            SceneMood.flash()
            flash(look, body, 6f)
            add(Shafts(last - hit, pink, 28, 24f, random.nextFloat()) { shape.center(perish.ticks.toDouble()) })
            for (i in 0..1) add(Ring(16 + i * 5, if (i == 0) look else pink, { body }, eye.subtract(body), 0.8f, 9f + i * 3, 0.8f, 0.9f))
        }
        if (t in hit until last) {
            glow(look, body, 3f + (t - hit) * 0.1f, 3, 0.25f, 0.4f)
            repeat(count(3)) { bit(if (it == 0) pink else look, body, direction().scale(0.25 + random.nextDouble() * 0.35), 0.34f, 20, 0.95f) }
            if ((t - hit) % 7 == 0) {
                CameraShake.kick(eye, 0.8f + (t - hit) * 0.05f)
                add(Ring(12, pink, { body }, direction(), 0.6f, 5f, 0.5f, 0.8f))
            }
        }
        if (t == last - 1) {
            CameraShake.kick(eye, 6f)
            SceneMood.flash()
            flash(look, body, 12f)
            flash(pink, body, 8f)
            add(Ring(26, look, { body }, eye.subtract(body), 1f, 20f, 1.4f, 1f))
            add(Ring(34, pink, { body }, up, 1f, 26f, 1.6f, 0.9f))
            repeat(count(80)) { bit(if (it % 3 == 0) pink else look, body, direction().scale(0.3 + random.nextDouble() * 0.7), 0.42f + random.nextFloat() * 0.3f, 30 + random.nextInt(20), 0.93f) }
        }
        // Звёздная пыль опускается вокруг игрока
        if (t in last + 8..last + 46) repeat(count(3)) {
            bit(STARDUST, eye.add(random.nextGaussian() * 6, 3 + random.nextDouble() * 5, random.nextGaussian() * 6), Vec3(0.0, -0.05 - random.nextDouble() * 0.05, 0.0), 0.12f + random.nextFloat() * 0.1f, 50, 0.99f)
        }
    }

    private fun play(move: Move) {
        val t = move.ticks
        val hit = move.hit
        val look = move.look
        val land = t == move.land
        when (move.style) {
            MoveStyle.BALL -> {
                charge(move)
                val shots = if (move.kind == BossKind.WITHER) 3 else 1
                for (i in 0 until shots) {
                    if (t == hit + i * 4) orb(move, i, shots)
                    if (i > 0 && t == move.land + i * 4) impact(move, 0.6f)
                }
                if (land) impact(move)
            }
            MoveStyle.BEAM -> {
                charge(move)
                if (t == hit) {
                    add(Beam(18, look, move::mouth, move::goal, (0.55 * move.big).toFloat()))
                    flash(look, move.mouth(), 1.6f * move.big.toFloat())
                }
                if (t in hit..hit + 13) {
                    repeat(count(5)) { along(move, random.nextDouble()) }
                    if (t % 3 == 0) travellingRing(move, 9, 0.35f, 0.95f)
                    if (t > move.land) repeat(count(4)) { bit(look, move.goal(), direction().scale(0.28), 0.22f, 12) }
                }
                if (land) impact(move)
            }
            MoveStyle.BREATH -> {
                charge(move)
                if (t in hit..hit + 16) breath(move)
                if (land) impact(move)
            }
            MoveStyle.RINGS -> {
                charge(move)
                if (t in hit..hit + 10 && (t - hit) % 2 == 0) {
                    travellingRing(move, 11, 0.4f, 2.6f)
                    repeat(count(6)) { along(move, random.nextDouble() * 0.5) }
                }
                if (t == hit || t == hit + 5) {
                    val center = move.boss.position().add(0.0, move.boss.bbHeight * 0.5, 0.0)
                    add(Ring(18, look, { center }, Vec3(0.0, 1.0, 0.0), 1f, 13f, 1.5f, 0.75f, 0.02f, 0.1f))
                }
                if (land) impact(move)
            }
            MoveStyle.QUAKE -> {
                val at = move.boss.position().add(0.0, 0.15, 0.0)
                if (t == hit) {
                    flash(look, at.add(0.0, 0.4, 0.0), 2.4f)
                    repeat(3) { i -> add(Ring(15 + i * 4, look, { at.add(0.0, i * 0.12, 0.0) }, Vec3(0.0, 1.0, 0.0), 0.5f, 16f - i * 3, 1.3f, 0.9f, 0.015f)) }
                }
                if (t in hit..hit + 13) {
                    val radius = 1.5 + (t - hit) * MoveStyle.QUAKE_SPEED
                    repeat(count(10)) {
                        val angle = random.nextDouble() * 2 * PI
                        val spot = at.add(sin(angle) * radius, 0.0, cos(angle) * radius)
                        smoke(look, spot, Vec3(sin(angle) * 0.1, 0.12 + random.nextDouble() * 0.1, cos(angle) * 0.1), 1.1f, 20, 0.55f)
                        bit(look, spot, Vec3(sin(angle) * 0.08, 0.3 + random.nextDouble() * 0.25, cos(angle) * 0.08), 0.2f, 18, 0.96f)
                    }
                }
                if (land) impact(move)
            }
            MoveStyle.SONIC -> sonic(move)
            MoveStyle.FISSURE -> fissure(move)
            MoveStyle.RIBS -> ribs(move)
            MoveStyle.HEART -> heart(move)
            MoveStyle.HOLE -> hole(move)
            MoveStyle.SKULL -> skull(move)
            MoveStyle.ROOTS -> roots(move)
            MoveStyle.SPHERE -> sphere(move)
            MoveStyle.CROWN -> crown(move)
            MoveStyle.FREEZE -> freeze(move)
            MoveStyle.TIDE -> tide(move)
            MoveStyle.CAGE -> cage(move)
            MoveStyle.GEMS -> gems(move)
            MoveStyle.SERPENT -> serpent(move)
            MoveStyle.BLAZE -> blaze(move)
            MoveStyle.CRYSTALS -> crystals(move)
            MoveStyle.COMET -> comet(move)
            MoveStyle.SURF -> surf(move)
            MoveStyle.PSYCHIC -> psychic(move)
            MoveStyle.SHARDS -> shards(move)
            MoveStyle.JAWS -> jaws(move)
            MoveStyle.AURA -> aura(move)
        }
    }

    /** Души с пола уходят в воронку на груди, ленты бьют и рвутся. Саму воронку и ленты рисует [SonicShape]. */
    private fun sonic(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) sonics[move] = SonicShape(move.boss, move.target, move.hit, move.land).also(SolidEffects::add)
        val shape = sonics[move] ?: return
        if (t < move.hit - 4) repeat(count(7)) {
            val angle = random.nextDouble() * 2 * PI
            val away = 2.0 + random.nextDouble() * 2.6
            val from = move.boss.position().add(sin(angle) * away, 0.15, cos(angle) * away)
            val life = 11 + random.nextInt(4)
            val turn = (random.nextFloat() - 0.5f) * 2.4f
            glow(look, from, 0.55f, 8, 0.45f, 0.5f)
            add(Bit(life, Layer.LIGHT, look, look.bit, look.frames, from, Vec3.ZERO, 0.42f, 0.16f, 0.35f, 0.02f) { age ->
                val part = (age / life).coerceIn(0f, 1f)
                val spot = BossBones.chest(move.boss)
                val mouth = spot.at.add(spot.way.scale(0.9 * (1 - part)))
                val left = from.subtract(spot.at).yRot(turn * part)
                // Сперва вверх с земли, потом внутрь
                mouth.add(left.x * (1 - part * part), left.y * (1 - part) * (1 - part), left.z * (1 - part * part))
            })
        }
        val firing = t in move.hit..move.hit + SonicShape.HOLD
        if (t < move.hit || firing) glow(look, move.mouth(), 0.5f + 0.9f * (t / move.hit.toFloat()).coerceAtMost(1f), 3, 0.5f, 0.5f)
        // Мгновение перед выстрелом: звук схлопывается в грудь
        if (t == move.hit - 5) add(Ring(5, look, { move.mouth() }, move.goal().subtract(move.mouth()), 3.4f, 0.2f, 0.5f, 1f, warm = 0f, cool = 0.6f))
        if (t == move.hit) {
            flash(look, move.mouth(), 2.6f)
            add(Beam(SonicShape.HOLD + 2, look, move::mouth, move::goal, 0.7f))
            CameraShake.kick(move.goal(), 2f)
        }
        if (firing) {
            CameraShake.kick(move.goal(), 0.5f)
            if (t % 5 == 1) travellingRing(move, 8, 0.4f, 1.6f)
            repeat(count(6)) { along(move, random.nextDouble()) }
            if (t > move.hit + 6) glow(look, move.goal(), 1.2f, 3, 0.45f, 0.35f)
        }
        // Тишина: звук стягивается к цели
        if (t in move.land - 11..move.land - 2) repeat(count(4)) { stream(look, move.goal().add(direction().scale(2.6)), move::goal, 9, 0.24f, 0.3) }
        if (t == move.land) blast(move, 1.4f)
        // Куски летят оттуда, где лента рвётся
        val torn = shape.torn(t.toDouble())
        if (torn > 0.01 && torn < 0.99) for (k in 0 until 3) repeat(count(2)) {
            bit(look, shape.strandPoint(k, torn), direction().scale(0.07), 0.26f, 14)
        }
    }

    private val sonics = java.util.WeakHashMap<Move, SonicShape>()

    /** Пыль и осколки бегут вместе с трещиной; саму её рисует [FissureShape]. */
    private fun fissure(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) fissures[move] = FissureShape(move.boss, move.target, move.hit, move.land).also(SolidEffects::add)
        val shape = fissures[move] ?: return
        // Сила уходит в поднятые кулаки
        if (t in 3 until move.hit) for (fist in BossBones.fists(move.boss)) {
            glow(look, fist, 0.35f + 0.5f * t / move.hit, 3, 0.5f, 0.45f)
            repeat(count(1)) { bit(look, fist.add(direction().scale(0.4)), Vec3(0.0, 0.04, 0.0), 0.2f, 9) }
        }
        if (t == move.hit) for (fist in BossBones.fists(move.boss)) {
            flash(look, fist, 0.9f)
            repeat(count(9)) { chip(fist, 0.22) }
            repeat(count(4)) { smoke(SLATE, fist.add(direction().scale(0.4)), direction().scale(0.1), 1.2f, 22, 0.45f) }
        }
        if (t == move.hit) CameraShake.kick(move.boss.position(), 2f)
        if (t in move.hit..move.hit + FissureShape.RUN) {
            CameraShake.kick(shape.headPoint(), 0.7f)
            val at = shape.headPoint()
            glow(look, at.add(0.0, 0.2, 0.0), 1.0f, 7, 0.4f, 0.7f)
            repeat(count(5)) { chip(at, 0.16) }
            repeat(count(2)) { smoke(SLATE, at.add(direction().scale(0.3)), Vec3(0.0, 0.06, 0.0), 0.9f, 20, 0.4f) }
            repeat(count(2)) { bit(look, at, Vec3(0.0, 0.1 + random.nextDouble() * 0.1, 0.0), 0.24f, 14) }
        }
        // Земля гудит, свет в трещине разгорается, кулаки снова наверху
        if (t in move.land - 20 until move.land) {
            CameraShake.kick(move.goal(), 0.5f * (t - move.land + 21) / 20f)
            for (fist in BossBones.fists(move.boss)) glow(look, fist, 0.7f + 0.03f * (t - move.land + 20), 3, 0.45f, 0.5f)
            repeat(count(3)) { bit(look, shape.pathPoint(random.nextDouble()), Vec3(0.0, 0.08 + random.nextDouble() * 0.12, 0.0), 0.24f, 14) }
        }
        if (t == move.land) {
            blast(move, 1.4f)
            for (fist in BossBones.fists(move.boss)) flash(look, fist, 1.4f)
            repeat(count(26)) { chip(move.goal(), 0.32) }
            repeat(count(14)) { smoke(SLATE, move.goal().add(direction().multiply(1.6, 0.4, 1.6)), direction().scale(0.09).add(0.0, 0.05, 0.0), 1.7f, 30, 0.45f) }
        }
        // Шипы осыпаются
        if (t in move.land + 14..move.land + 24) repeat(count(3)) {
            val angle = random.nextDouble() * 2 * PI
            chip(Vec3(move.target.x + sin(angle) * 1.2, move.target.y + random.nextDouble() * 1.4, move.target.z + cos(angle) * 1.2), 0.05)
        }
    }

    private fun chip(at: Vec3, power: Double, look: Look = SLATE) =
        bit(look, at, direction().scale(power).add(0.0, power * 0.9, 0.0), 0.1f + random.nextFloat() * 0.14f, 16 + random.nextInt(8), 0.95f, random.nextFloat() * 0.5f)

    /** Рёбра рисует [RibsShape]; здесь искры на поросли и души, которые Варден вырывает из цели себе в грудь. */
    private fun ribs(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) ribs[move] = RibsShape(move.boss, move.target, move.hit, move.land).also(SolidEffects::add)
        val shape = ribs[move] ?: return
        if (t in 3..move.hit - 4) {
            val at = shape.headPoint()
            glow(look, at.add(0.0, 0.15, 0.0), 0.7f, 8, 0.45f, 0.6f)
            repeat(count(3)) { bit(look, at.add(direction().multiply(0.5, 0.1, 0.5)), Vec3(0.0, 0.06 + random.nextDouble() * 0.05, 0.0), 0.2f, 14) }
        }
        if (t in move.hit - 6..move.hit + 5) repeat(count(5)) {
            val angle = random.nextDouble() * 2 * PI
            val away = move.target.bbWidth / 2 + 0.7
            chip(Vec3(move.target.x + sin(angle) * away, move.target.y + 0.1, move.target.z + cos(angle) * away), 0.1)
        }
        // Рёбра сжимают: кости скрипят, из цели сочится свет
        if (t in move.hit + 9..move.hit + 22) {
            CameraShake.kick(move.goal(), 0.45f)
            glow(look, move.goal(), 1.1f, 3, 0.45f, 0.4f)
            repeat(count(3)) { bit(look, move.goal().add(direction().scale(0.6)), direction().scale(0.09), 0.24f, 12) }
        }
        if (t == move.land - 6) add(Ring(6, look, { move.goal() }, Vec3(0.0, 1.0, 0.0), 5f, 0.4f, 0.7f, 1f, warm = 0f, cool = 0.6f))
        if (t == move.land) {
            for (i in 0..2) add(Bit(9 + i, Layer.LIGHT, look, SLASH, 1, move.goal(), direction().scale(0.05), 1.7f, 2.9f, 0f, 0.7f, roll = i * 2.1f + 0.4f))
            blast(move, 1.3f)
            repeat(count(20)) { chip(move.goal(), 0.26) }
        }
        if (t in move.land + 1..move.land + 14) {
            repeat(count(3)) {
                val life = 13 + random.nextInt(5)
                val from = direction().scale(0.5 * move.target.bbWidth)
                val sway = direction().scale(0.7)
                val size = 0.24f + random.nextFloat() * 0.3f
                val soul = it == 0
                add(Bit(life, Layer.LIGHT, look, if (soul) look.bit else GLOW, if (soul) look.frames else 1, move.goal(), Vec3.ZERO, size, size * 0.6f, 0.05f, 0.4f, alpha = 0.9f) { age ->
                    val part = (age / life).coerceIn(0f, 1f).toDouble()
                    move.goal().add(from).lerp(BossBones.chest(move.boss).at, part * part * (3 - 2 * part)).add(sway.scale(sin(part * PI) * (1 + 0.4 * sin(part * 9))))
                })
            }
        }
        if (t in move.land + 10..move.land + 22) glow(look, move.mouth(), 1.2f, 3, 0.35f, 0.6f)
    }

    /** Жилы рисует [HeartShape]; здесь удары сердца на груди. */
    private fun heart(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) SolidEffects.add(HeartShape(move.boss, move.hit))
        val spot = BossBones.chest(move.boss)
        if (t < move.hit + 6) glow(look, spot.at.add(spot.way.scale(0.15)), 0.35f + 0.5f * (t / move.hit.toFloat()).coerceAtMost(1f), 3, 0.4f, 0.45f)
        if (t in 2..move.hit) repeat(count(2)) {
            val angle = random.nextDouble() * 2 * PI
            bit(look, move.boss.position().add(sin(angle) * 1.9, 0.15, cos(angle) * 1.9), Vec3(-sin(angle) * 0.05, 0.1, -cos(angle) * 0.05), 0.22f, 16, 0.98f)
        }
        val last = t == move.hit
        if (t in WardenPoses.beats(move.hit)) {
            CameraShake.kick(spot.at, if (last) 3f else 1.1f)
            flash(look, spot.at.add(spot.way.scale(0.3)), if (last) 2.6f else 1.2f)
            repeat(if (last) 2 else 1) { i ->
                add(Ring(12 + i * 4, look, { age -> spot.at.add(spot.way.scale(0.3 + age * 0.08)) }, spot.way, 0.25f, if (last) 3.4f else 1.7f, 0.35f, 0.9f))
            }
            val floor = move.boss.position().add(0.0, 0.15, 0.0)
            add(Ring(14, look, { floor }, Vec3(0.0, 1.0, 0.0), 0.6f, if (last) 6f else 3f, 0.7f, 0.85f))
        }
    }

    /** Чёрный дым, который Иссушитель оставляет после взрыва. */
    private fun soot(move: Move) = repeat(count(18)) {
        smoke(SOOT, move.goal().add(direction().multiply(1.4, 0.6, 1.4)), direction().scale(0.1).add(0.0, 0.05, 0.0), 1.9f, 34, 0.6f)
    }

    /** Главный удар большой атаки: обычное попадание, дальняя волна по полу и искры дождём. */
    private fun blast(move: Move, power: Float) {
        val look = move.look
        impact(move, power)
        val ground = Vec3(move.target.x, move.target.y + 0.2, move.target.z)
        add(Ring(20, look, { ground }, Vec3(0.0, 1.0, 0.0), 0.6f, 9f * power, 1.1f, 0.9f, 0.02f))
        flash(look, move.goal(), 3.4f * power)
        repeat(count(30)) { bit(look, move.goal(), direction().multiply(0.3, 0.0, 0.3).add(0.0, 0.2 + random.nextDouble() * 0.4, 0.0), 0.3f, 26, 0.95f) }
    }

    /** Искра по изогнутой дороге от [from] к [to]; концы могут двигаться. */
    private fun stream(look: Look, from: Vec3, to: () -> Vec3, life: Int, size: Float, sway: Double, cell: Int = GLOW) {
        val off = direction().scale(sway)
        add(Bit(life, Layer.LIGHT, look, cell, if (cell == look.bit) look.frames else 1, from, Vec3.ZERO, size, size * 0.5f, 0.1f, 0.6f, alpha = 0.9f) { age ->
            val part = (age / life).coerceIn(0f, 1f).toDouble()
            from.lerp(to(), part * part).add(off.scale(sin(part * PI)))
        })
    }

    /** Дыру и нити рисует [HoleShape]; здесь то, что в неё засасывает. */
    private fun hole(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) holes[move] = HoleShape(move.boss, move.target, move.hit, move.land).also(SolidEffects::add)
        val shape = holes[move] ?: return
        if (t in 2..move.hit) {
            repeat(count(6)) { stream(look, shape.center().add(direction().scale(1.6 + random.nextDouble())), shape::center, 10, 0.26f, 0.8, if (it == 0) look.bit else GLOW) }
            if (t % 3 == 0) smoke(SOOT, shape.center().add(direction().scale(0.7)), Vec3.ZERO, 0.8f, 12, 0.5f)
        }
        if (t < move.land - 8) glow(look, shape.center(), 1.0f + 1.2f * (t / move.hit.toFloat()).coerceAtMost(1f), 3, 0.5f, 0.5f)
        if (t == move.hit - 5) add(Ring(5, look, { shape.center() }, move.way(), 3.6f, 0.3f, 0.5f, 1f, warm = 0f, cool = 0.6f))
        if (t == move.hit) {
            flash(look, shape.center(), 2.6f)
            add(Ring(12, look, { shape.center() }, move.way(), 0.4f, 3.6f, 0.6f, 0.9f))
            CameraShake.kick(move.goal(), 2f)
        }
        if (t in move.hit..move.hit + 24) {
            CameraShake.kick(move.goal(), 0.4f)
            if (t % 5 == 0) travellingRing(move, 9, 0.5f, 1.5f)
            repeat(count(4)) { along(move, random.nextDouble()) }
            repeat(count(2)) { smoke(SOOT, move.goal().add(direction().scale(1.1)), direction().scale(0.04), 1.2f, 18, 0.5f) }
        }
        // Тьма накрыла цель и тянет в себя всё вокруг
        if (t in move.hit + 14..move.land - 3) repeat(count(5)) { stream(look, move.goal().add(direction().scale(3.0)), move::goal, 10, 0.28f, 0.7, if (it == 0) look.bit else GLOW) }
        if (t == move.land) {
            blast(move, 1.45f)
            soot(move)
        }
    }

    /** Череп рисует [SkullShape]; здесь дым за ним и свет в глазницах. */
    private fun skull(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) skulls[move] = SkullShape(move.boss, move.target, move.hit, move.land).also(SolidEffects::add)
        val shape = skulls[move] ?: return
        val at = shape.at(t.toDouble(), 1f)
        if (t in 2..move.hit) repeat(count(5)) { stream(look, at.add(direction().scale(1.7)), { shape.at(shape.age.toDouble(), 1f) }, 9, 0.24f, 0.6, if (it == 0) look.bit else GLOW) }
        if (t < move.land) {
            glow(look, at, 1.0f + 1.2f * (t / move.hit.toFloat()).coerceAtMost(1f), 3, 0.5f, 0.55f)
            val hot = if (t > shape.bite) 1 + 1.6f * (t - shape.bite) / (move.land - shape.bite) else 1f
            for (eye in shape.eyes(t.toDouble())) {
                add(Bit(3, Layer.LIGHT, look, CORE, 1, eye, Vec3.ZERO, 0.24f * hot, 0.18f * hot, 0.05f, 0.2f))
                glow(look, eye, 0.5f * hot, 3, 0.3f, 0.5f)
            }
        }
        if (t == move.hit) {
            flash(look, move.mouth(), 2.2f)
            CameraShake.kick(move.goal(), 1.2f)
        }
        if (t == shape.bite) {
            flash(look, move.goal(), 1.8f)
            CameraShake.kick(move.goal(), 2.2f)
            repeat(count(14)) { chip(move.goal(), 0.24, CHAR) }
        }
        // Держит цель и трясёт
        if (t in shape.bite..move.land) {
            CameraShake.kick(move.goal(), 0.5f)
            repeat(count(4)) { bit(look, move.goal().add(direction().scale(1.2)), direction().scale(0.09), 0.26f, 13) }
        }
        if (t in move.hit..shape.bite) {
            // Дым остаётся позади и не закрывает сам череп
            if (t > move.hit + 4) {
                val behind = shape.at(t - 4.0, 1f)
                repeat(count(2)) { smoke(SOOT, behind.add(direction().scale(0.3)), direction().scale(0.02), 0.9f, 18, 0.45f) }
            }
            repeat(count(2)) { bit(look, at.add(direction().scale(0.4)), direction().scale(0.04), 0.28f, 14) }
        }
        if (t == move.land) {
            blast(move, 1.45f)
            repeat(count(22)) { chip(move.goal(), 0.32, CHAR) }
            soot(move)
        }
    }

    /** Корни рисует [RootsShape]; здесь песок, капли гнили и пузыри в луже. */
    private fun roots(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) roots[move] = RootsShape(move.boss, move.target, move.hit, move.land).also(SolidEffects::add)
        val shape = roots[move] ?: return
        for (foot in shape.feet) {
            if (t in 4..20) repeat(count(3)) { chip(foot.add(direction().multiply(0.6, 0.1, 0.6)), if (t in 12..15) 0.24 else 0.1, SOIL) }
            if (t in 11..18) smoke(SOOT, foot.add(direction().scale(0.4)), Vec3(0.0, 0.07, 0.0), 1.2f, 20, 0.45f)
            if (t in 6..14 && t % 2 == 0) stream(look, move.mouth(), { foot }, 8, 0.24f, 0.3, look.bit)
        }
        if (t == 12) CameraShake.kick(move.boss.position(), 1.6f)
        // Ком жижи набухает и булькает
        if (t in move.hit..move.land - 2) {
            glow(look, shape.bulb(), 1.5f, 3, 0.45f, 0.45f)
            repeat(count(3)) { bit(look, shape.bulb().add(direction().scale(0.9)), direction().scale(0.05), 0.26f, 14) }
        }
        if (t in move.land - 7..move.land) repeat(count(5)) { bit(look, shape.bulb().add(direction().scale(0.8)), direction().scale(0.06), 0.34f, 18, 0.96f) }
        if (t in 16..move.land + 6) for (k in 0..1) repeat(count(1)) { bit(look, shape.point(k, 0.35 + random.nextDouble() * 0.65), Vec3(0.0, -0.02, 0.0), 0.2f, 14, 0.97f) }
                if (t == move.land) {
            blast(move, 1.35f)
            repeat(count(40)) { bit(look, move.goal(), direction().scale(0.34).add(0.0, 0.2, 0.0), 0.38f, 26, 0.95f) }
            repeat(count(16)) { chip(move.goal(), 0.3, CHAR) }
        }
        if (t in move.land + 3..move.land + 23) repeat(count(3)) {
            val angle = random.nextDouble() * 2 * PI
            val away = random.nextDouble() * 3.2
            bit(look, Vec3(move.target.x + sin(angle) * away, move.target.y + 0.15, move.target.z + cos(angle) * away), Vec3(0.0, 0.05, 0.0), 0.22f, 14, 0.98f)
        }
    }

    /** Сферу и нити рисует [SphereShape]. */
    private fun sphere(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) spheres[move] = SphereShape(move.boss, move.target, move.hit, move.land).also(SolidEffects::add)
        val shape = spheres[move] ?: return
        val at = shape.at(t.toDouble(), 1f)
        if (t < move.land) glow(look, at, 0.6f + 1.0f * (t / move.hit.toFloat()).coerceAtMost(1f), 3, 0.45f, 0.6f)
        if (t in 4 until move.hit) for (head in BossBones.heads(move.boss)) {
            glow(look, head.at, 0.4f, 3, 0.4f, 0.5f)
            repeat(count(1)) { stream(look, head.at, { shape.at(shape.age.toDouble(), 1f) }, 7, 0.24f, 0.25, look.bit) }
        }
        if (t == move.hit) {
            flash(look, at, 2.4f)
            add(Ring(11, look, { at }, move.way(), 0.4f, 3.2f, 0.5f, 0.9f))
            CameraShake.kick(move.goal(), 1.6f)
        }
        val touch = move.hit + SphereShape.FLIGHT
        if (t in move.hit..touch) {
            repeat(count(5)) { bit(look, at.add(direction().scale(0.45)), direction().scale(0.05), 0.3f, 13) }
            add(Ring(7, look, { at }, move.way(), 0.9f, 0.2f, 0.26f, 0.8f))
        }
        if (t == touch) {
            flash(look, at, 2f)
            CameraShake.kick(at, 1.8f)
        }
        // Сверлит: искры летят назад и в стороны
        if (t in touch..move.land - 7) {
            CameraShake.kick(at, 0.6f)
            repeat(count(9)) {
                val side = direction()
                add(Bit(11, Layer.LIGHT, look, STREAK, 1, at, side.subtract(move.way().scale(0.7)).scale(0.34), 0.08f, 0.03f, 0.05f, 0.7f, 0.012f, 0.9f, stretch = 6f))
            }
            if (t % 3 == 0) add(Ring(9, look, { at }, move.way(), 0.6f, 2.4f, 0.3f, 0.8f))
        }
        if (t == move.land - 6) add(Ring(6, look, { move.goal() }, move.way(), 4.6f, 0.3f, 0.6f, 1f, warm = 0f, cool = 0.6f))
        if (t == move.land) blast(move, 1.45f)
    }

    /** Корону рисует [CrownShape]. */
    private fun crown(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) crowns[move] = CrownShape(move.boss, move.hit).also(SolidEffects::add)
        val shape = crowns[move] ?: return
        val middle = shape.middle(t.toDouble())
        if (t in 2 until move.hit) for (head in BossBones.heads(move.boss)) repeat(count(1)) {
            stream(look, head.at, { shape.middle(shape.age.toDouble()) }, 10, 0.26f, 0.5, look.bit)
        }
        if (t < move.hit + 12) glow(look, middle, 1.4f, 3, 0.6f, 0.35f)
        if (t == move.hit) {
            flash(look, middle, 2.6f)
            CameraShake.kick(middle, 3f)
            repeat(2) { i -> add(Ring(14 + i * 4, look, { middle.add(0.0, -0.4 * i, 0.0) }, Vec3(0.0, 1.0, 0.0), 1.2f, 5.6f + i, 0.8f, 0.9f)) }
            repeat(count(24)) { smoke(SOOT, middle.add(direction().multiply(1.4, 0.3, 1.4)), Vec3(0.0, -0.09, 0.0), 1.2f, 24, 0.55f) }
        }
        if (t in move.hit..move.hit + 14) repeat(count(3)) { bit(look, move.boss.boundingBox.center.add(direction().scale(1.4)), Vec3(0.0, 0.1, 0.0), 0.3f, 14) }
    }

    /** Луч и лёд рисует [FreezeShape]; здесь холод, стекающий в глаз, и снежная пыль. */
    private fun freeze(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) freezes[move] = FreezeShape(move.boss, move.target, move.hit, move.land, look === LOOKS["ice"]).also(SolidEffects::add)
        val shape = freezes[move] ?: return
        if (t in 2 until move.hit) {
            val spikes = BossBones.spikes(move.boss)
            repeat(count(6)) { stream(look, spikes[random.nextInt(12)].at, move::mouth, 9, 0.26f, 0.3, if (it % 2 == 0) look.bit else GLOW) }
        }
        val firing = t in move.hit..move.hit + FreezeShape.HOLD
        if (t < move.hit || firing) glow(look, move.mouth(), 0.4f + 1.0f * (t / move.hit.toFloat()).coerceAtMost(1f), 3, 0.4f, 0.6f)
        // Мгновение перед выстрелом: холод схлопывается в точку
        if (t == move.hit - 5) add(Ring(5, look, { move.mouth() }, move.goal().subtract(move.mouth()), 3.2f, 0.2f, 0.5f, 1f, warm = 0f, cool = 0.6f))
        if (t == move.hit) {
            flash(look, move.mouth(), 2.6f)
            add(Beam(FreezeShape.HOLD + 2, look, move::mouth, move::goal, 0.75f))
            travellingRing(move, 7, 0.6f, 2f)
            CameraShake.kick(move.goal(), 2f)
        }
        if (firing) CameraShake.kick(move.goal(), 0.45f)
        if (firing && t % 6 == 3) travellingRing(move, 7, 0.4f, 1.3f)
        if (firing) {
            repeat(count(6)) { along(move, random.nextDouble()) }
            repeat(count(2)) { smoke(look, move.goal().add(direction().scale(0.9)), direction().scale(0.06), 0.8f, 16, 0.25f) }
        }
        if (t in move.hit + 1..move.hit + FreezeShape.HOLD + 2) {
            repeat(count(3)) { bit(look, shape.front(), direction().scale(0.1), 0.24f, 14) }
            glow(look, move.goal(), 1.1f, 3, 0.4f, 0.4f)
        }
        if (t == move.land) {
            impact(move, 1.3f)
            repeat(count(26)) { smoke(look, move.goal().add(direction().scale(0.7)), direction().scale(0.1), 1.1f, 24, 0.35f) }
        }
    }

    /** Волну и струи рисует [TideShape]; здесь брызги. */
    private fun tide(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) tides[move] = TideShape(move.boss, move.target, move.hit, move.land).also(SolidEffects::add)
        val shape = tides[move] ?: return
        if (t in 2..move.hit + 14) {
            val spikes = BossBones.spikes(move.boss)
            repeat(count(4)) { spikes[random.nextInt(12)].let { bit(look, it.at, it.way.scale(0.2).add(0.0, 0.08, 0.0), 0.18f, 12, 0.95f) } }
        }
        if (t > move.hit + 8 && t < move.land) CameraShake.kick(move.goal(), 0.25f + 0.5f * (t - move.hit - 8) / 32f)
        if (t in 10..move.land + 2) repeat(count(16)) {
            val at = shape.crest(random.nextDouble() * 1.8 - 0.9, t.toDouble())
            val speed = shape.way.scale(0.18 + random.nextDouble() * 0.2).add(0.0, 0.1 + random.nextDouble() * 0.12, 0.0)
            if (it % 2 == 0) add(Bit(11, Layer.COVER, look, FOAM, 1, at, speed, 0.32f, 0.16f, 0f, 0.3f, 0.02f, 0.93f, 0.9f, roll(), 0.1f))
            else bit(look, at, speed.add(direction().scale(0.05)), 0.17f, 13, 0.95f)
        }
        if (t == move.land) {
            impact(move, 1.3f)
            repeat(count(50)) { bit(look, move.goal(), direction().multiply(0.35, 0.0, 0.35).add(0.0, 0.25 + random.nextDouble() * 0.45, 0.0), 0.3f, 26, 0.95f) }
        }
    }

    /** Нить взгляда и клетку рисует [CageShape]. */
    private fun cage(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) SolidEffects.add(CageShape(move.boss, move.target, move.hit, move.land))
        if (t < move.land + 2) glow(look, move.mouth(), 0.5f + 0.7f * (t / move.hit.toFloat()).coerceAtMost(1f), 3, 0.35f, 0.55f)
        if (t % 4 == 1 && t < move.hit) {
            val spot = BossBones.chest(move.boss)
            add(Ring(8, look, { move.mouth() }, spot.way, 1.5f, 0.2f, 0.2f, 0.8f, warm = 0.6f, cool = 0f))
        }
        if (t in move.hit..move.land) {
            repeat(count(2)) { along(move, random.nextDouble()) }
            glow(look, move.goal(), 1.2f + 0.03f * (t - move.hit), 3, 0.55f, 0.3f)
        }
        if (t in move.land - 14..move.land) CameraShake.kick(move.goal(), 0.5f * (t - move.land + 15) / 15f)
        if (t == move.land - 6) add(Ring(6, look, { move.goal() }, Vec3(0.0, 1.0, 0.0), 5f, 0.3f, 0.7f, 1f, warm = 0f, cool = 0.6f))
        if (t == move.land) {
            impact(move, 1.4f)
            repeat(count(30)) { chip(move.goal(), 0.28, LOOKS.getValue("gem")) }
        }
    }

    /** Кристаллы и нити рисует [GemsShape]. */
    private fun gems(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) gems[move] = GemsShape(move.boss, move.target, move.hit, move.land).also(SolidEffects::add)
        val shape = gems[move] ?: return
        for (i in GuardianPoses.GEMS.indices) {
            val leave = Math.ceil(GuardianPoses.launch(i, move.hit.toDouble())).toInt()
            if (t in 2 until leave && random.nextInt(3) == 0) bit(look, shape.at(i, t.toDouble(), 1f).add(direction().scale(0.25)), Vec3(0.0, 0.03, 0.0), 0.16f, 10)
            if (t == leave) flash(look, shape.at(i, t.toDouble(), 1f), 0.55f)
            if (t in leave..leave + GemsShape.FLIGHT) repeat(count(2)) { glow(look, shape.at(i, t - random.nextDouble(), 1f), 0.4f, 9, 0.3f, 0.6f) }
            if (t == leave + GemsShape.FLIGHT) {
                flash(look, shape.at(i, t.toDouble(), 1f), 0.8f)
                CameraShake.kick(move.goal(), 0.8f)
                repeat(count(9)) { bit(look, shape.at(i, t.toDouble(), 1f), direction().scale(0.18), 0.24f, 14) }
            }
        }
        if (t == move.land) {
            impact(move, 1.4f)
            repeat(count(34)) { bit(look, move.goal(), direction().scale(0.4), 0.34f, 24) }
        }
    }

    private val freezes = java.util.WeakHashMap<Move, FreezeShape>()
    private val tides = java.util.WeakHashMap<Move, TideShape>()
    private val gems = java.util.WeakHashMap<Move, GemsShape>()
    private val holes = java.util.WeakHashMap<Move, HoleShape>()
    private val skulls = java.util.WeakHashMap<Move, SkullShape>()
    private val roots = java.util.WeakHashMap<Move, RootsShape>()
    private val spheres = java.util.WeakHashMap<Move, SphereShape>()
    private val crowns = java.util.WeakHashMap<Move, CrownShape>()
    private val fissures = java.util.WeakHashMap<Move, FissureShape>()
    private val serpents = java.util.WeakHashMap<Move, SerpentShape>()
    private val blazes = java.util.WeakHashMap<Move, BlazeShape>()
    private val crystals = java.util.WeakHashMap<Move, CrystalsShape>()
    private val comets = java.util.WeakHashMap<Move, CometShape>()
    private val ribs = java.util.WeakHashMap<Move, RibsShape>()

    /** Змея рисует [SerpentShape]; здесь искры из пасти, след головы и пыль. */
    private fun serpent(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) serpents[move] = SerpentShape(move.boss, move.target, move.hit, move.land).also(SolidEffects::add)
        val shape = serpents[move] ?: return
        if (t < move.hit) {
            repeat(count(6)) { stream(look, move.mouth().add(direction().scale(2.2 + random.nextDouble())), move::mouth, 10, 0.3f, 0.9, if (it < 2) look.bit else GLOW) }
            glow(look, move.mouth(), 1.0f + 1.6f * t / move.hit, 3, 0.5f, 0.6f)
        }
        if (t == move.hit) {
            flash(look, move.mouth(), 3f)
            add(Ring(12, look, { move.mouth() }, move.way(), 0.5f, 4f, 0.6f, 0.9f))
            CameraShake.kick(move.goal(), 1.8f)
        }
        if (t in move.hit..move.hit + 16) repeat(count(4)) { bit(look, move.mouth(), move.way().scale(0.25).add(direction().scale(0.12)), 0.34f, 14) }
        if (t in move.hit..move.land) {
            val at = shape.head(t.toDouble())
            glow(look, at, 1.7f, 3, 0.5f, 0.5f)
            repeat(count(4)) { bit(look, at.add(direction().scale(0.6)), direction().scale(0.05), 0.3f, 14) }
            // Тело трётся о воздух вокруг цели
            if (t % 6 == 0) CameraShake.kick(move.goal(), 0.7f)
        }
        if (t in move.land - 11..move.land - 4) repeat(count(3)) { stream(look, shape.head(t.toDouble()).add(direction().scale(2.0)), { shape.head(shape.age.toDouble()) }, 7, 0.26f, 0.4) }
        if (t == move.land) {
            blast(move, 1.5f)
            repeat(count(24)) { bit(look, move.goal(), direction().scale(0.4).add(0.0, 0.15, 0.0), 0.42f, 24, 0.93f) }
        }
        if (t in move.land + 2..move.land + 9) {
            CameraShake.kick(move.goal(), 0.8f)
            repeat(count(6)) { bit(look, Vec3(move.target.x, move.target.y + 0.3, move.target.z), direction().multiply(0.3, 0.1, 0.3).add(0.0, 0.16, 0.0), 0.34f, 18) }
        }
    }

    /** Пламя рисует [BlazeShape]; здесь его языки, искры и дым. */
    private fun blaze(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) blazes[move] = BlazeShape(move.boss, move.target, move.hit, move.land, look === LOOKS["dragon"]).also(SolidEffects::add)
        if (t < move.hit) {
            repeat(count(5)) { stream(look, move.mouth().add(direction().scale(2.4)), move::mouth, 10, 0.34f, 0.9, if (it < 3) look.bit else GLOW) }
            glow(look, move.mouth(), 0.9f + 1.4f * t / move.hit, 3, 0.45f, 0.6f)
        }
        if (t == move.hit) {
            flare(look, move::mouth, 2.2f)
            CameraShake.kick(move.goal(), 1.4f)
        }
        if (t in move.hit..move.land - 13) {
            glow(look, move.mouth(), 1.3f, 3, 0.4f, 0.6f)
            repeat(count(3)) { along(move, random.nextDouble()) }
            if (t > move.hit + 4) repeat(count(5)) { bit(look, move.goal().add(direction().scale(0.9)), Vec3(0.0, 0.1, 0.0).add(direction().scale(0.06)), 0.4f, 14) }
            if (t % 3 == 0) CameraShake.kick(move.goal(), 0.5f)
        }
        // Вдох: угли и дым тянутся обратно в пасть
        if (t in move.land - 12..move.land - 5) repeat(count(5)) { stream(look, move.mouth().add(direction().scale(3.4)), move::mouth, 7, 0.26f, 0.5, if (it == 0) look.bit else GLOW) }
        if (t == move.land - 3) flare(look, move::mouth, 2.2f)
        if (t in move.land - 3..move.land + 9) {
            CameraShake.kick(move.goal(), 1.1f)
            repeat(count(7)) {
                // Огонь летит из пасти, где бы она сейчас ни была
                val end = move.goal().add(direction().scale(1.8))
                val start = random.nextFloat() * 0.3f
                add(Bit(9, Layer.LIGHT, look, FLAME, 8, move.mouth(), Vec3.ZERO, 0.35f, 1.6f, 0.1f, 0.95f, alpha = 0.6f, roll = roll(), spin = 0.06f) { age ->
                    move.mouth().lerp(end, (start + age / 9.0).coerceAtMost(1.0))
                })
            }
        }
        if (t == move.land) blast(move, 1.35f)
        if (t in move.land + 6..move.land + 34) {
            val angle = random.nextDouble() * 2 * PI
            val away = random.nextDouble() * 3.4
            val at = Vec3(move.target.x + sin(angle) * away, move.target.y + 0.3, move.target.z + cos(angle) * away)
            repeat(count(2)) { bit(look, at, Vec3(0.0, 0.07, 0.0), 0.22f, 18, 0.98f) }
            if (t % 3 == 0) smoke(SOOT, at, Vec3(0.0, 0.06, 0.0), 1.1f, 26, 0.4f)
        }
    }

    /** Кристаллы, лучи и сеть рисует [CrystalsShape]. */
    private fun crystals(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 1) crystals[move] = CrystalsShape(move.boss, move.target, move.hit, move.land).also(SolidEffects::add)
        val shape = crystals[move] ?: return
        val eyes = BossBones.eyes(move.boss)
        if (t < move.land - 10) for (eye in eyes) {
            glow(look, eye, 0.5f + 0.7f * (t / move.hit.toFloat()).coerceAtMost(1f), 3, 0.35f, 0.7f)
            if (t < move.hit) repeat(count(1)) { stream(look, eye.add(direction().scale(1.5)), { eye }, 8, 0.2f, 0.4) }
        }
        if (t < move.land) for (k in 0..2) {
            if (t < 3 + k * 4) continue
            val at = shape.crystal(k, t.toDouble(), 1f)
            glow(look, at, if (t < move.hit) 1.1f else 1.7f, 3, 0.45f, 0.5f)
            repeat(count(if (t > move.land - 10) 1 else 2)) { bit(look, at.add(direction().scale(0.7)), direction().scale(0.04), 0.24f, 14) }
        }
        if (t == move.hit) {
            for (eye in eyes) flash(look, eye, 1.7f)
            CameraShake.kick(move.goal(), 1.6f)
        }
        if (t == move.hit + 3) for (k in 0..2) flash(look, shape.crystal(k, t.toDouble(), 1f), 1.8f)
        if (t in move.hit + 8..move.land - 9) {
            if (t % 4 == 0) CameraShake.kick(move.goal(), 0.6f)
            repeat(count(3)) { bit(look, move.goal().add(direction().scale(1.3)), Vec3(0.0, 0.08, 0.0), 0.26f, 14) }
        }
        if (t == move.land - 5) add(Ring(5, look, { move.goal() }, Vec3(0.0, 1.0, 0.0), 4.4f, 0.3f, 0.6f, 1f, warm = 0f, cool = 0.6f))
        if (t == move.land) {
            blast(move, 1.5f)
            repeat(count(26)) { add(Bit(16, Layer.LIGHT, look, SHARD, 1, move.goal(), direction().scale(0.42), 0.26f, 0.12f, 0.05f, 0.7f, 0.02f, 0.92f, spin = 0.3f)) }
        }
    }

    /** Шар рисует [CometShape]. */
    private fun comet(move: Move) {
        val t = move.ticks
        val look = move.look
        val light = LOOKS.getValue("dragon")
        if (t == 1) comets[move] = CometShape(move.boss, move.target, move.hit, move.land).also(SolidEffects::add)
        val shape = comets[move] ?: return
        val at = shape.at(t.toDouble(), 1f)
        if (t < move.land) glow(light, at, 1.2f + 1.0f * (t / move.hit.toFloat()).coerceAtMost(1f), 3, 0.5f, 0.55f)
        if (t < move.hit) repeat(count(5)) { stream(if (it % 2 == 0) look else light, at.add(direction().scale(2.4)), { shape.at(shape.age.toDouble(), 1f) }, 9, 0.24f, 0.7, if (it == 0) look.bit else GLOW) }
        if (t == move.hit) {
            flash(light, at, 2.6f)
            CameraShake.kick(move.goal(), 1.4f)
        }
        val open = move.hit + CometShape.FLIGHT
        if (t in move.hit..open) repeat(count(5)) { bit(if (it % 2 == 0) look else light, at.add(direction().scale(0.7)), direction().scale(0.05), 0.24f, 16) }
        if (t == open + 2) {
            flash(look, at, 4.2f)
            flash(light, at, 3f)
            CameraShake.kick(move.goal(), 1.6f)
        }
        if (t in open + 2..move.land - 10) {
            repeat(count(5)) {
                val angle = random.nextDouble() * 2 * PI
                bit(look, Vec3(move.goal().x + sin(angle) * 1.4, move.target.y + 0.2, move.goal().z + cos(angle) * 1.4), Vec3(0.0, 0.16, 0.0), 0.18f, 14, 0.98f)
            }
            if (t % 4 == 0) add(Ring(8, look, { age -> at.add(0.0, -0.42 * age, 0.0) }, Vec3(0.0, 1.0, 0.0), 0.8f, 2.2f, 0.25f, 0.8f))
        }
        if (t == move.land) {
            blast(move, 1.4f)
            flash(light, move.goal(), 4f)
            repeat(count(34)) { bit(light, move.goal(), direction().scale(0.36).add(0.0, 0.18, 0.0), 0.4f, 26, 0.94f) }
        }
        if (t in move.land + 4..move.land + 34) repeat(count(3)) {
            val angle = random.nextDouble() * 2 * PI
            val away = random.nextDouble() * 3.4
            bit(light, Vec3(move.target.x + sin(angle) * away, move.target.y + 0.2, move.target.z + cos(angle) * away), Vec3(0.0, 0.05, 0.0), 0.26f, 20, 0.98f)
        }
    }

    /** Сила стекается ко рту босса: искры закручиваются внутрь, шар растёт, кольца сжимаются. */
    private fun charge(move: Move) {
        val t = move.ticks
        if (t >= move.hit) return
        val look = move.look
        val big = move.big.toFloat()
        val grown = t / move.hit.toFloat()
        if (t < move.hit - 4) repeat(count(5)) {
            val life = 9 + random.nextInt(4)
            val from = direction().scale((1.8 + random.nextDouble() * 1.4) * big)
            val turn = (random.nextFloat() - 0.5f) * 3f
            add(Bit(
                life, Layer.LIGHT, look, if (it % 3 == 0) look.bit else STREAK, if (it % 3 == 0) look.frames else 1, move.mouth(), Vec3.ZERO,
                0.16f * big, 0.07f * big, 0.8f, 0.05f, stretch = if (it % 3 == 0 && look.bit != DROP) 0f else 3f
            ) { age ->
                val left = (1 - age / life).coerceAtLeast(0f)
                move.mouth().add(from.yRot(turn * (1 - left)).scale((left * left).toDouble()))
            })
        }
        if (t % 4 == 1 && t < move.hit - 3) {
            val axis = move.way()
            add(Ring(8, look, { move.mouth() }, axis, 1.9f * big, 0.15f, 0.22f * big, 0.8f, warm = 0.7f, cool = 0f))
        }
        val shake = direction().scale(0.03 * big)
        glow(look, move.mouth().add(shake), (0.5f + 1.5f * grown) * big, 3, 0.5f, 0.6f)
        add(Bit(3, Layer.LIGHT, look, CORE, 1, move.mouth().add(shake), Vec3.ZERO, (0.1f + 0.45f * grown * grown) * big, (0.1f + 0.45f * grown * grown) * big, 0.1f, 0.2f))
    }

    /** Искра рядом с линией выстрела; [part] — где на ней. */
    private fun along(move: Move, part: Double) {
        val at = move.mouth().lerp(move.goal(), part).add(direction().scale(0.45 * move.big))
        val speed = move.goal().subtract(move.mouth()).normalize().scale(0.18).add(direction().scale(0.05))
        if (random.nextInt(3) == 0) bit(move.look, at, speed, 0.2f, 12)
        else add(Bit(10, Layer.LIGHT, move.look, STREAK, 1, at, speed.scale(1.8), 0.07f, 0.03f, 0.1f, 0.8f, stretch = 6f))
    }

    /** Кольцо поперёк выстрела летит от рта к цели и раскрывается. */
    private fun travellingRing(move: Move, life: Int, from: Float, to: Float) {
        val start = move.mouth()
        val way = move.goal().subtract(start)
        add(Ring(life, move.look, { age -> start.add(way.scale((age / (life - 2.0)).coerceAtMost(1.1))) }, way, from * move.big.toFloat(), to * move.big.toFloat(), 0.4f * Mth.sqrt(to), 1f, 0.03f, 0.05f, 0.75f))
    }

    private fun orb(move: Move, index: Int, shots: Int) {
        val look = move.look
        val from = move.mouth()
        val way = move.goal().subtract(from)
        val side = Vec3(way.z, 0.0, -way.x).normalize().scale((index - (shots - 1) / 2.0) * 1.3)
        val flight = 9f
        val path = { age: Float ->
            val part = (age / flight).toDouble().coerceIn(0.0, 1.0)
            from.lerp(move.goal(), part).add(side.scale(1 - part + sin(PI * part))).add(0.0, 1.1 * sin(PI * part), 0.0)
        }
        val life = flight.toInt() + 1
        val size = (if (shots > 1) 0.75f else 1f) * move.big.toFloat()
        fun layer(layer: Layer, cell: Int, frames: Int, scale: Float, tone: Float, alpha: Float, spin: Float) =
            add(Bit(life, layer, look, cell, frames, from, Vec3.ZERO, size * scale, size * scale, tone, tone, alpha = alpha, spin = spin, path = path))
        layer(Layer.COVER, SMOKE, 1, 1.0f, 0.95f, 0.85f, 0.3f)
        layer(Layer.LIGHT, GLOW, 1, 1.9f, 0.6f, 0.9f, 0f)
        layer(Layer.LIGHT, SPIRAL, 1, 1.05f, 0.35f, 1f, 0.9f)
        layer(Layer.LIGHT, SPIRAL, 1, 0.8f, 0.15f, 1f, -1.3f)
        layer(Layer.LIGHT, CORE, 1, 0.38f, 0.02f, 1f, 0f)
        // Хвост: то же место с опозданием, всё мельче и темнее
        for (i in 1..count(26)) {
            val late = i * 0.28f
            val off = direction().scale(0.12 + i * 0.012)
            add(Bit(
                life + (late * 0.7f).toInt(), Layer.LIGHT, look, if (i % 3 == 0) look.bit else GLOW, if (i % 3 == 0) look.frames else 1, from, Vec3.ZERO,
                size * (0.62f - i * 0.016f), size * (0.4f - i * 0.012f), i / 34f, 0.4f + i / 45f, alpha = 0.75f, roll = if (look.bit == FLAME) 0f else roll()
            ) { age -> path(age - late).add(off) })
        }
        flash(look, from, 1.1f)
    }

    private fun breath(move: Move) {
        val from = move.mouth()
        val way = move.goal().subtract(from)
        repeat(count(9)) {
            val life = 11 + random.nextInt(5)
            val aim = way.add(direction().scale(1.5)).scale(1.0 / 9)
            val size = (0.5f + random.nextFloat() * 0.45f) * move.big.toFloat()
            add(Bit(
                life, Layer.LIGHT, move.look, if (it % 4 == 0) GLOW else FLAME, if (it % 4 == 0) 1 else 8, from.add(aim.scale(random.nextDouble())), aim.scale(1.12),
                size * 0.45f, size * 1.5f, 0.05f, 0.95f, move.look.weight * 0.5f, 0.965f, 0.8f, (random.nextFloat() - 0.5f) * 1.6f, (random.nextFloat() - 0.5f) * 0.12f
            ))
        }
        if (move.ticks % 2 == 0) {
            smoke(move.look, from.add(way.scale(0.6 + random.nextDouble() * 0.4)).add(direction().scale(0.8)), way.scale(0.03).add(0.0, 0.05, 0.0), 1.3f, 24, 0.35f)
        }
        repeat(count(3)) { along(move, random.nextDouble()) }
    }

    private fun surf(move: Move) {
        val t = move.ticks
        val start = move.hit
        val look = move.look
        val base = move.boss.position()
        val floor = minOf(base.y, move.target.y)
        if (t < start) {
            // Вода собирается у ног
            repeat(count(5)) {
                val angle = random.nextDouble() * 2 * PI
                val away = 2.5 + random.nextDouble() * 2
                val at = base.add(sin(angle) * away, 0.2, cos(angle) * away)
                bit(look, at, base.subtract(at).multiply(0.11, 0.0, 0.11).add(0.0, 0.16, 0.0), 0.2f, 12, 0.97f)
            }
            if (t % 5 == 0) add(Ring(9, look, { base.add(0.0, 0.15, 0.0) }, Vec3(0.0, 1.0, 0.0), 4f, 0.6f, 0.5f, 0.7f, 0.02f, 0.7f, 0.1f))
        }
        if (t == start) {
            waves[move] = Wave(22, look, base, move.way(), floor, move.target.position().subtract(base).horizontalDistance()).also(::add)
            flash(look, base.add(0.0, 0.6, 0.0), 2f)
        }
        val wave = waves[move]
        if (wave != null && t > start && t < start + 20) {
            val time = (t - start).toFloat()
            repeat(count(16)) {
                val column = random.nextFloat() * 1.8f - 0.9f
                val at = wave.point(column, 0.8f + random.nextFloat() * 0.2f, time)
                val speed = wave.way.scale(0.35 + random.nextDouble() * 0.25).add(0.0, 0.1 + random.nextDouble() * 0.15, 0.0)
                if (it % 2 == 0) add(Bit(12, Layer.COVER, look, FOAM, 1, at, speed, 0.4f, 0.2f, 0f, 0.35f, 0.02f, 0.93f, 0.9f, roll(), 0.1f))
                else bit(look, at, speed.add(direction().scale(0.06)), 0.18f, 14, 0.95f)
            }
        }
        if (t == move.land) impact(move)
        if (t > move.land + 23) waves.remove(move)
    }

    private val waves = java.util.WeakHashMap<Move, Wave>()

    /** Кольца разума вращаются вокруг цели, искры стягиваются к ней, и всё схлопывается. */
    private fun psychic(move: Move) {
        val t = move.ticks
        val look = move.look
        val goal = move.goal()
        if (t < move.land) {
            val part = t / move.land.toFloat()
            if (t % 3 == 0) {
                val tilt = Vec3(sin(t * 0.7) * 0.7, 1.0, cos(t * 0.7) * 0.7)
                add(Ring(12, look, { move.goal() }, tilt, 2.8f, 0.5f, 0.28f, 0.9f, 0.05f, 0.75f, 0.05f))
            }
            repeat(count(4)) { i ->
                val phase = random.nextDouble() * 2 * PI
                val height = (random.nextDouble() - 0.5) * 2.4
                val life = 14
                val first = 2.8 - part
                add(Bit(life, Layer.LIGHT, look, if (i == 0) SPIRAL else if (i == 1) SPARK else GLOW, 1, goal, Vec3.ZERO, 0.32f, 0.14f, 0.85f, 0f, alpha = 0.95f, spin = 0.3f) { age ->
                    val left = 1 - age / life
                    val angle = phase + age * (0.16 + part * 0.25)
                    move.goal().add(sin(angle) * first * left, height * left, cos(angle) * first * left)
                })
            }
            glow(look, goal, 1.2f + part * 1.8f, 3, 0.6f, 0.2f + 0.4f * part)
            val mouth = move.mouth()
            if (t % 2 == 0) glow(look, mouth, 1.3f * move.big.toFloat(), 4, 0.4f, 0.6f)
        }
        if (t == move.land) impact(move, 1.25f)
    }

    /** Самоцветы веером встают за боссом и по одному летят в цель. */
    private fun shards(move: Move) {
        val t = move.ticks
        val look = move.look
        if (t == 2) {
            val side = move.way().let { Vec3(it.z, 0.0, -it.x) }
            val top = move.boss.position().add(0.0, move.boss.bbHeight * 0.6, 0.0).subtract(move.way())
            for (i in 0 until 9) {
                val angle = PI * i / 8
                val rest = top.add(side.scale(cos(angle) * 3.0)).add(0.0, 0.4 + sin(angle) * 2.6, 0.0)
                val leave = move.hit + i - 2f
                val life = leave.toInt() + 8
                val path = { age: Float ->
                    if (age < leave) top.lerp(rest, Mth.clamp(age / 9.0, 0.0, 1.0)).add(0.0, 0.08 * sin(age * 0.4 + i), 0.0)
                    else rest.lerp(move.goal(), Mth.clamp((age - leave) / 7.0, 0.0, 1.0).let { it * it })
                }
                val tone = Math.abs(i - 4) / 6f
                add(Bit(life, Layer.LIGHT, look, GLOW, 1, top, Vec3.ZERO, 0.9f, 0.9f, 0.5f, 0.7f, alpha = 0.7f, path = path))
                add(Bit(life, Layer.COVER, look, SHARD, 1, top, Vec3.ZERO, 0.55f, 0.55f, tone, tone, tall = 1.3f, roll = ((angle - PI / 2) * -0.8).toFloat(), path = path))
                add(Bit(life, Layer.LIGHT, look, SHARD, 1, top, Vec3.ZERO, 0.42f, 0.42f, 0.05f, 0.1f, tall = 1.3f, alpha = 0.6f, roll = ((angle - PI / 2) * -0.8).toFloat(), path = path))
                for (k in 1..count(5)) add(Bit(life, Layer.LIGHT, look, GLOW, 1, top, Vec3.ZERO, 0.4f - k * 0.05f, 0.4f - k * 0.05f, 0.3f + k * 0.1f, 0.4f + k * 0.1f, alpha = 0.55f) { age -> path(age - k * 0.4f) })
            }
        }
        if (t == move.land) impact(move)
        if (t == move.land + 3 || t == move.land + 6) impact(move, 0.55f)
    }

    /** Две призрачные челюсти смыкаются на цели, вспыхивает росчерк. */
    private fun jaws(move: Move) {
        val t = move.ticks
        val look = move.look
        val close = move.hit - 4
        if (t == 4) for (jaw in intArrayOf(-1, 1)) for (i in -2..2) {
            val side = move.way().let { Vec3(it.z, 0.0, -it.x) }
            val out = side.scale(i * 0.62).subtract(move.way().scale(0.9 - Math.abs(i) * 0.22))
            val size = if (i % 2 == 0) 0.5f else 0.36f
            val path = { age: Float ->
                val open = 1 - Math.pow(Mth.clamp(age / close.toDouble(), 0.0, 1.0), 4.0)
                move.goal().add(out).add(0.0, jaw * (0.3 + 2.1 * open), 0.0)
            }
            val roll = if (jaw > 0) 0f else PI.toFloat()
            for ((layer, tone, scale) in listOf(Triple(Layer.COVER, 0.12f, 1f), Triple(Layer.LIGHT, 0.45f, 1.18f)))
                add(Bit(close + 7, layer, look, FANG, 1, move.goal(), Vec3.ZERO, size * scale, size * scale, tone, tone + 0.2f, roll = roll, tall = 1.45f, alpha = if (layer == Layer.LIGHT) 0.55f else 0.95f, path = path))
        }
        if (t in 4 until move.hit) repeat(count(3)) { bit(look, move.goal().add(direction().scale(1.8)), Vec3.ZERO, 0.2f, 10) }
        if (t == move.hit) {
            for (i in 0..2) add(Bit(8 + i, Layer.LIGHT, look, SLASH, 1, move.goal(), direction().scale(0.05), 1.3f, 2.2f, 0f, 0.7f, roll = i * 2.1f + 0.4f))
            impact(move)
        }
    }

    /** Усиление: столб света, спирали и кольца поднимаются вокруг босса. */
    private fun aura(move: Move) {
        val t = move.ticks
        val boss = move.boss
        val look = move.look
        val radius = boss.bbWidth / 2 + 0.9
        if (t == 2) {
            add(Beam(move.hit + 12, look, { boss.position() }, { boss.position().add(0.0, boss.bbHeight * 1.9, 0.0) }, (radius * 0.75).toFloat(), 0.45f, core = false))
        }
        if (t in 2..move.hit + 4) {
            for (strand in 0..2) {
                val phase = t * 0.45 + strand * 2 * PI / 3
                add(Bit(16, Layer.LIGHT, look, if (strand == 0) look.bit else GLOW, if (strand == 0) look.frames else 1, boss.position(), Vec3.ZERO, 0.36f, 0.16f, 0f, 0.9f) { age ->
                    boss.position().add(sin(phase + age * 0.3) * radius, age * boss.bbHeight * 0.08, cos(phase + age * 0.3) * radius)
                })
            }
            repeat(count(3)) {
                val angle = random.nextDouble() * 2 * PI
                add(Bit(14, Layer.LIGHT, look, STREAK, 1, boss.position().add(sin(angle) * radius * 1.2, 0.0, cos(angle) * radius * 1.2), Vec3(0.0, 0.28, 0.0), 0.07f, 0.03f, 0f, 0.8f, -0.01f, 1f, stretch = 6f))
            }
            if (t % 5 == 0) {
                val from = boss.position()
                add(Ring(14, look, { age -> from.add(0.0, age * boss.bbHeight * 0.09, 0.0) }, Vec3(0.0, 1.0, 0.0), (radius * 1.5).toFloat(), (radius * 0.8).toFloat(), 0.35f, 0.9f))
            }
        }
        if (t == move.hit) {
            flash(look, boss.boundingBox.center, 2.2f)
            add(Ring(12, look, { boss.position().add(0.0, 0.2, 0.0) }, Vec3(0.0, 1.0, 0.0), 0.5f, 6f, 0.9f))
        }
    }

    // ---- Попадание

    private fun flash(look: Look, at: Vec3, size: Float) {
        add(Bit(5, Layer.LIGHT, look, GLOW, 1, at, Vec3.ZERO, size * 1.7f, size * 0.7f, 0.2f, 0.7f))
        add(Bit(6, Layer.LIGHT, look, STAR, 1, at, Vec3.ZERO, size * 0.7f, size * 1.6f, 0f, 0.5f, roll = roll(), spin = 0.08f))
    }

    /** Вспышка, которая держится за движущуюся часть тела. */
    private fun flare(look: Look, at: () -> Vec3, size: Float) {
        add(Bit(5, Layer.LIGHT, look, GLOW, 1, at(), Vec3.ZERO, size * 1.7f, size * 0.7f, 0.2f, 0.7f) { at() })
        add(Bit(6, Layer.LIGHT, look, STAR, 1, at(), Vec3.ZERO, size * 0.7f, size * 1.6f, 0f, 0.5f, roll = roll(), spin = 0.08f) { at() })
    }

    private fun impact(move: Move, power: Float = 1f) {
        val look = move.look
        val at = move.goal()
        flash(look, at, 1.9f * power)
        CameraShake.kick(at, 2.6f * power)
        // Кольцо лицом к игроку
        add(Ring(10, look, { at }, Minecraft.getInstance().gameRenderer.mainCamera.position.subtract(at), 0.3f, 2.8f * power, 0.55f, 1f, 0.02f, 0f, 0.7f))
        val ground = Vec3(at.x, move.target.y + 0.15, at.z)
        add(Ring(14, look, { ground }, Vec3(0.0, 1.0, 0.0), 0.4f, 5f * power, 0.8f, 0.95f, 0.02f))
        repeat(count((26 * power).toInt())) {
            val way = direction().let { Vec3(it.x, Math.abs(it.y) * 1.1, it.z) }.scale(0.16 + random.nextDouble() * 0.3)
            bit(look, at, way, 0.2f + random.nextFloat() * 0.2f, 14 + random.nextInt(9), 0.9f, random.nextFloat() * 0.25f)
        }
        repeat(count((20 * power).toInt())) {
            add(Bit(8 + random.nextInt(5), Layer.LIGHT, look, STREAK, 1, at, direction().scale(0.45 + random.nextDouble() * 0.35), 0.09f, 0.03f, 0f, 0.75f, 0.01f, 0.85f, stretch = 7f))
        }
        repeat(count((9 * power).toInt())) { smoke(look, at.add(direction().scale(0.5)), direction().scale(0.09).add(0.0, 0.04, 0.0), 1.5f * power, 18 + random.nextInt(10), 0.42f) }
    }

    // ---- Отрисовка

    /** После полупрозрачных блоков; матрица вида уже повёрнута по камере. */
    fun render(camera: Vec3, partialTick: Float) {
        if (effects.isEmpty()) return
        val view = Minecraft.getInstance().gameRenderer.mainCamera
        val brush = Brush(camera, Vector3f(view.leftVector).negate(), Vector3f(view.upVector), Vector3f(view.lookVector), partialTick)
        RenderSystem.enableBlend()
        RenderSystem.enableDepthTest()
        RenderSystem.depthMask(false)
        RenderSystem.disableCull()
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader)
        for (layer in Layer.entries) {
            brush.buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR)
            brush.light = layer != Layer.COVER
            for (fx in effects) if (fx.layer == layer) fx.draw(brush)
            val mesh = brush.buffer.build() ?: continue
            val texture = Minecraft.getInstance().textureManager.getTexture(if (layer == Layer.FLOW) FLOW else SPRITES)
            texture.setFilter(true, false)
            RenderSystem.setShaderTexture(0, texture.id)
            if (layer == Layer.COVER) RenderSystem.defaultBlendFunc()
            else RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE)
            BufferUploader.drawWithShader(mesh)
        }
        RenderSystem.defaultBlendFunc()
        RenderSystem.enableCull()
        RenderSystem.depthMask(true)
        RenderSystem.disableBlend()
    }
}
