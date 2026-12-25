package com.zomotsu.bossesmod.client

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.LevelRenderer
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.core.BlockPos
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Крупные части атак: настоящая геометрия с текстурой. Рисуется обычными видами отрисовки игры, вместе с
 * сущностями, поэтому её освещают и мир, и шейдеры. Частицы ([MoveEffects]) её только дополняют.
 */
object SolidEffects {

    private fun texture(name: String) = ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "textures/effect/$name.png")

    /** Своя текстура каждого босса и то, что в ней светится. */
    enum class Sheet(name: String, val rows: Int = 8, vararg val light: Int) {
        WARDEN("warden", 8, GLARE), WITHER("wither", 10, DIRE, SOUL), GUARDIAN("guardian"), DRAGON("dragon", 10, PULSE, FLARE, RIM);

        // Вода и лёд стража просвечивают
        val body: RenderType = if (name == "guardian") RenderType.entityTranslucent(texture(name)) else RenderType.entityCutoutNoCull(texture(name))
        val glow: RenderType = RenderType.eyes(texture("${name}_glow"))
    }

    /** Ряды Вардена: лента, пятно, камень, кость, трещина, поросль, белый свет, осколок эха. */
    const val RIBBON = 0
    const val STAIN = 1
    const val STONE = 2
    const val BONE = 3
    const val CRACK = 4
    const val CREEP = 5
    const val GLARE = 6
    const val ECHO = 7
    /** Ряды Иссушителя: лента тени, песок душ, чёрный шип, кость, гниль, огонь душ, пустота, сфера, лиловый свет, жижа. */
    const val SHADE = 0
    const val SAND = 1
    const val SPIKE = 2
    const val CHARRED = 3
    const val ROT = 4
    const val SOUL = 5
    const val VOID = 6
    const val ORB = 7
    const val DIRE = 8
    const val GOO = 9
    /** Ряды Древнего стража: лёд, иней, призмарин, вода, пена, луч, кристалл, нить взгляда. */
    const val ICE = 0
    const val FROST = 1
    const val PRISM = 2
    const val WATER = 3
    const val FOAM = 4
    const val BEAM = 5
    const val GEM = 6
    const val GAZE = 7

    /** Ряды Дракона: чешуя, рог, его энергия, огонь, лиловая кайма, стекло кристалла, стальная плита, дыхание, угли, камень Края. */
    const val SCALE = 0
    const val HORN = 1
    const val PULSE = 2
    const val FLARE = 3
    const val RIM = 4
    const val PINK = 5
    const val PLATE = 6
    const val BREATH = 7
    const val EMBERS = 8
    const val PALE = 9

    /** Одна крупная форма атаки. Живёт [end] тиков. */
    abstract class Shape(val boss: LivingEntity, val end: Int, val sheet: Sheet = Sheet.WARDEN) {
        var age = 0
        /** Остаётся, даже когда самого босса уже нет. */
        open val outlives get() = false
        /** Готовые модели игры, если они нужны атаке. */
        open fun models(buffers: MultiBufferSource, stack: PoseStack, t: Double, partial: Float) {}
        abstract fun draw(pen: Pen, t: Double, partial: Float)
    }

    private val shapes = ArrayList<Shape>()

    fun add(shape: Shape) { shapes.add(shape) }

    fun reset() = shapes.clear()

    fun tick() {
        shapes.removeIf { ++it.age >= it.end || it.boss.isRemoved && !it.outlives }
    }

    fun render(camera: Vec3, partialTick: Float) {
        if (shapes.isEmpty()) return
        val buffers = Minecraft.getInstance().renderBuffers().bufferSource()
        // Тёмное тело освещает мир, прожилки светятся сами. Вода, лёд и лучи стража светлые целиком:
        // под шейдерами слой свечения не виден поверх полупрозрачного тела
        for (sheet in Sheet.entries) {
            val own = shapes.filter { it.sheet == sheet }
            if (own.isEmpty()) continue
            for ((type, glow) in listOf(sheet.body to false, sheet.glow to true)) {
                val pen = Pen(buffers.getBuffer(type), camera, glow || sheet == Sheet.GUARDIAN, sheet)
                for (shape in own) shape.draw(pen, (shape.age + partialTick).toDouble(), partialTick)
                buffers.endBatch(type)
            }
        }
        val stack = PoseStack()
        stack.translate(-camera.x, -camera.y, -camera.z)
        for (shape in shapes) shape.models(buffers, stack, (shape.age + partialTick).toDouble(), partialTick)
        buffers.endBatch()
    }

    class Pen(private val buffer: VertexConsumer, private val camera: Vec3, private val bright: Boolean, private val sheet: Sheet) {
        private val ROWS = sheet.rows
        var light = LightTexture.FULL_BRIGHT
        /** Оттенок следующих граней. */
        var tint = -1
        private var flat = false
        /** Ряд из чистого света: яркий и без теней при любом освещении. */
        private var lit = false
        /** Грани бруска смотрят внутрь; у Вардена и Иссушителя их надо вывернуть, иначе не видно их свечения. */
        private var flip = false

        fun lightAt(at: Vec3) {
            light = if (bright) LightTexture.FULL_BRIGHT else LevelRenderer.getLightColor(Minecraft.getInstance().level!!, BlockPos.containing(at))
        }

        /** Луч и нить взгляда не затеняются: их слой свечения гасит туман, когда камера под водой. */
        private fun begin(row: Int) {
            lit = row in sheet.light
            flat = lit || sheet == Sheet.GUARDIAN && bright && (row == BEAM || row == GAZE)
        }

        private fun corner(at: Vec3, u: Float, v: Float, side: Vec3) {
            val normal = if (flat) Vec3(0.0, 1.0, 0.0) else side
            buffer.addVertex(at.x.toFloat(), at.y.toFloat(), at.z.toFloat()).setColor(tint).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(if (lit) LightTexture.FULL_BRIGHT else light).setNormal(normal.x.toFloat(), normal.y.toFloat(), normal.z.toFloat())
        }

        /** Плитка с серединой [at] и полуосями [a] и [b]; [row] — ряд текстуры. */
        fun tile(at: Vec3, a: Vec3, b: Vec3, u: Float, long: Float, row: Int) {
            begin(row)
            val place = at.subtract(camera)
            val normal = a.cross(b).normalize()
            val v = row / ROWS.toFloat()
            if (flip) {
                val out = normal.scale(-1.0)
                corner(place.subtract(a).add(b), u, v + 1f / ROWS, out)
                corner(place.add(a).add(b), u + long, v + 1f / ROWS, out)
                corner(place.add(a).subtract(b), u + long, v, out)
                corner(place.subtract(a).subtract(b), u, v, out)
                return
            }
            corner(place.subtract(a).subtract(b), u, v, normal)
            corner(place.add(a).subtract(b), u + long, v, normal)
            corner(place.add(a).add(b), u + long, v + 1f / ROWS, normal)
            corner(place.subtract(a).add(b), u, v + 1f / ROWS, normal)
        }

        /** Четырёхугольник по углам; [long] — сколько ряда вдоль, [low] и [high] — какая часть ряда поперёк. */
        fun quad(a: Vec3, b: Vec3, c: Vec3, d: Vec3, u: Float, long: Float, row: Int, low: Float = 0f, high: Float = 1f) {
            begin(row)
            val normal = b.subtract(a).cross(d.subtract(a)).normalize()
            corner(a.subtract(camera), u, (row + low) / ROWS, normal)
            corner(b.subtract(camera), u + long, (row + low) / ROWS, normal)
            corner(c.subtract(camera), u + long, (row + high) / ROWS, normal)
            corner(d.subtract(camera), u, (row + high) / ROWS, normal)
        }

        /** Кристалл: четыре грани к каждому концу, широкое место ближе к началу. */
        fun gem(at: Vec3, axis: Vec3, length: Double, width: Double, turn: Double, row: Int) {
            if (length < 0.02 || at.distanceTo(camera) < 1.0) return
            val side = axis.cross(if (Math.abs(axis.y) > 0.95) Vec3(1.0, 0.0, 0.0) else Vec3(0.0, 1.0, 0.0)).normalize()
            val up = side.cross(axis).normalize()
            val belt = at.subtract(axis.scale(length * 0.15))
            fun rim(i: Int) = belt.add(side.scale(cos(turn + i * PI / 2) * width / 2)).add(up.scale(sin(turn + i * PI / 2) * width / 2))
            for (end in listOf(at.add(axis.scale(length / 2)), at.subtract(axis.scale(length / 2)))) for (i in 0 until 4) {
                quad(rim(i), rim(i + 1), end, end, i * 0.25f, 0.25f, row)
            }
        }

        /** Глыба: коробка с полуосями [a], [b] и [c]. */
        fun box(at: Vec3, a: Vec3, b: Vec3, c: Vec3, u: Float, row: Int) {
            for (s in intArrayOf(-1, 1)) {
                val way = s.toDouble()
                tile(at.add(a.scale(way)), b.scale(way), c, u, 0.5f, row)
                tile(at.add(b.scale(way)), c.scale(way), a, u, 0.5f, row)
                tile(at.add(c.scale(way)), a.scale(way), b, u, 0.5f, row)
            }
        }

        /** Гранёный шар. */
        fun ball(at: Vec3, radius: Double, turn: Double, row: Int) {
            begin(row)
            val place = at.subtract(camera)
            val v = row / ROWS.toFloat()
            val around = 10
            val rows = 6
            fun way(i: Int, j: Int): Vec3 {
                val yaw = turn + 2 * PI * i / around
                val tilt = PI * j / rows
                return Vec3(sin(yaw) * sin(tilt), cos(tilt), cos(yaw) * sin(tilt))
            }
            for (i in 0 until around) for (j in 0 until rows) {
                val u = i * 0.2f
                fun point(a: Int, b: Int) {
                    val way = way(i + a, j + b)
                    corner(place.add(way.scale(radius)), u + a * 0.2f, v + (j + b) / rows.toFloat() / ROWS, way)
                }
                point(0, 0); point(0, 1); point(1, 1); point(1, 0)
            }
        }

        /** Кусок полосы на земле от [from] до [to]; [a] и [b] — полуширина на его концах. */
        fun strip(from: Vec3, a: Vec3, to: Vec3, b: Vec3, u: Float, row: Int) {
            begin(row)
            val v = row / ROWS.toFloat()
            val up = Vec3(0.0, 1.0, 0.0)
            val start = from.subtract(camera)
            val end = to.subtract(camera)
            corner(start.subtract(a), u, v, up)
            corner(end.subtract(b), u + 0.5f, v, up)
            corner(end.add(b), u + 0.5f, v + 1f / ROWS, up)
            corner(start.add(a), u, v + 1f / ROWS, up)
        }

        /** Брусок от [from] до [to]; [out] — куда смотрит широкая сторона. У самых глаз он истончается. */
        fun bar(from: Vec3, to: Vec3, out: Vec3, width: Double, thick: Double, u: Float, row: Int = RIBBON) {
            begin(row)
            val middle = from.lerp(to, 0.5)
            val near = ((middle.distanceTo(camera) - 1.0) / 1.5).coerceIn(0.0, 1.0)
            val a = to.subtract(from).scale(0.5)
            if (near * width < 0.01 || a.lengthSqr() < 1e-6) return
            val side = a.cross(out).normalize()
            val b = side.scale(width / 2 * near)
            val c = side.cross(a).normalize().scale(thick / 2 * near)
            flip = sheet != Sheet.GUARDIAN
            tile(middle.add(c), a, b, u, 0.25f, row)
            tile(middle.subtract(c), b, a, u, 0.25f, row)
            tile(middle.add(b), c, a, u, 0.25f, row)
            tile(middle.subtract(b), a, c, u, 0.25f, row)
            tile(middle.add(a), b, c, u, 0.25f, row)
            tile(middle.subtract(a), c, b, u, 0.25f, row)
            flip = false
        }
    }

    fun smooth(from: Double, to: Double, t: Double): Double {
        val x = ((t - from) / (to - from)).coerceIn(0.0, 1.0)
        return x * x * (3 - 2 * x)
    }
}
