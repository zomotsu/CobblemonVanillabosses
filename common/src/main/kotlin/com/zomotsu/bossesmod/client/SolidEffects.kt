package com.zomotsu.bossesmod.client

import com.mojang.blaze3d.vertex.VertexConsumer
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.LevelRenderer
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.core.BlockPos
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.phys.Vec3

/**
 * Крупные части атак: настоящая геометрия с текстурой. Рисуется обычными видами отрисовки игры, вместе с
 * сущностями, поэтому её освещают и мир, и шейдеры. Частицы ([MoveEffects]) её только дополняют.
 */
object SolidEffects {

    private fun texture(name: String) = ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "textures/effect/$name.png")
    private val WARDEN = texture("warden")
    private val WARDEN_GLOW = texture("warden_glow")

    /** Рядов в текстуре: лента, пятно, камень, кость, трещина, поросль. */
    private const val ROWS = 8
    const val RIBBON = 0
    const val STAIN = 1
    const val STONE = 2
    const val BONE = 3
    const val CRACK = 4
    const val CREEP = 5

    /** Одна крупная форма атаки. Живёт [end] тиков. */
    abstract class Shape(val boss: LivingEntity, val end: Int) {
        var age = 0
        abstract fun draw(pen: Pen, t: Double, partial: Float)
    }

    private val shapes = ArrayList<Shape>()

    fun add(shape: Shape) { shapes.add(shape) }

    fun reset() = shapes.clear()

    fun tick() {
        shapes.removeIf { ++it.age >= it.end || it.boss.isRemoved }
    }

    fun render(camera: Vec3, partialTick: Float) {
        if (shapes.isEmpty()) return
        val buffers = Minecraft.getInstance().renderBuffers().bufferSource()
        // Тёмное тело освещает мир, прожилки светятся сами
        for ((type, glow) in listOf(RenderType.entityCutoutNoCull(WARDEN) to false, RenderType.eyes(WARDEN_GLOW) to true)) {
            val pen = Pen(buffers.getBuffer(type), camera, glow)
            for (shape in shapes) shape.draw(pen, (shape.age + partialTick).toDouble(), partialTick)
            buffers.endBatch(type)
        }
    }

    class Pen(private val buffer: VertexConsumer, private val camera: Vec3, private val glow: Boolean) {
        var light = LightTexture.FULL_BRIGHT

        fun lightAt(at: Vec3) {
            light = if (glow) LightTexture.FULL_BRIGHT else LevelRenderer.getLightColor(Minecraft.getInstance().level!!, BlockPos.containing(at))
        }

        private fun corner(at: Vec3, u: Float, v: Float, normal: Vec3) {
            buffer.addVertex(at.x.toFloat(), at.y.toFloat(), at.z.toFloat()).setColor(-1).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(normal.x.toFloat(), normal.y.toFloat(), normal.z.toFloat())
        }

        /** Плитка с серединой [at] и полуосями [a] и [b]; [row] — ряд текстуры. */
        fun tile(at: Vec3, a: Vec3, b: Vec3, u: Float, long: Float, row: Int) {
            val place = at.subtract(camera)
            val normal = a.cross(b).normalize()
            val v = row / ROWS.toFloat()
            corner(place.subtract(a).subtract(b), u, v, normal)
            corner(place.add(a).subtract(b), u + long, v, normal)
            corner(place.add(a).add(b), u + long, v + 1f / ROWS, normal)
            corner(place.subtract(a).add(b), u, v + 1f / ROWS, normal)
        }

        /** Кусок полосы на земле от [from] до [to]; [a] и [b] — полуширина на его концах. */
        fun strip(from: Vec3, a: Vec3, to: Vec3, b: Vec3, u: Float, row: Int) {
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
            val middle = from.lerp(to, 0.5)
            val near = ((middle.distanceTo(camera) - 1.0) / 1.5).coerceIn(0.0, 1.0)
            val a = to.subtract(from).scale(0.5)
            if (near * width < 0.01 || a.lengthSqr() < 1e-6) return
            val side = a.cross(out).normalize()
            val b = side.scale(width / 2 * near)
            val c = side.cross(a).normalize().scale(thick / 2 * near)
            tile(middle.add(c), a, b, u, 0.25f, row)
            tile(middle.subtract(c), b, a, u, 0.25f, row)
            tile(middle.add(b), c, a, u, 0.25f, row)
            tile(middle.subtract(b), a, c, u, 0.25f, row)
            tile(middle.add(a), b, c, u, 0.25f, row)
            tile(middle.subtract(a), c, b, u, 0.25f, row)
        }
    }

    fun smooth(from: Double, to: Double, t: Double): Double {
        val x = ((t - from) / (to - from)).coerceIn(0.0, 1.0)
        return x * x * (3 - 2 * x)
    }
}
