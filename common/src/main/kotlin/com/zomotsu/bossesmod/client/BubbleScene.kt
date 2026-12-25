package com.zomotsu.bossesmod.client

import com.cobblemon.mod.common.client.CobblemonClient
import com.mojang.blaze3d.platform.GlStateManager
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.BufferBuilder
import com.mojang.blaze3d.vertex.BufferUploader
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.Tesselator
import com.mojang.blaze3d.vertex.VertexFormat
import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.config.BossesConfig
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.sounds.SoundEvents
import net.minecraft.util.Mth
import net.minecraft.world.entity.monster.ElderGuardian
import net.minecraft.world.phys.Vec3
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Сцена боя с Древним стражем: игрок стоит в большом воздушном пузыре из мелких кубиков. Рисуется только на клиенте
 * того, кто сражается; мир и вода не меняются. После боя пузырь лопается, и кубики разлетаются.
 */
object BubbleScene {

    /** Сторона кубика в блоках и радиус пузыря в кубиках. */
    private const val CUBE = 0.25f
    private const val CUBES = 13
    private const val RADIUS = CUBE * CUBES
    private const val POP_TICKS = 14

    /** Видимая грань кубика: его место, сторона и направление от середины пузыря. */
    private class Face(val x: Int, val y: Int, val z: Int, val side: Direction, val normal: Vector3f, val noise: Float)

    private val faces: List<Face> by lazy {
        fun solid(x: Int, y: Int, z: Int) = x * x + y * y + z * z < (CUBES + 0.2f) * (CUBES + 0.2f)
        val faces = ArrayList<Face>()
        for (x in -CUBES..CUBES) for (y in -CUBES..CUBES) for (z in -CUBES..CUBES) {
            if (!solid(x, y, z)) continue
            for (side in Direction.entries) {
                if (solid(x + side.stepX, y + side.stepY, z + side.stepZ)) continue
                val noise = Math.floorMod(x * 73428767 xor y * 912931 xor z * 42317861, 1000) / 1000f
                faces.add(Face(x, y, z, side, Vector3f(x.toFloat(), y.toFloat(), z.toFloat()).normalize(), noise))
            }
        }
        faces
    }

    /** 0 — пузыря нет, 1 — надут. */
    private var size = 0f
    private var oldSize = 0f
    private var ticks = 0

    /** Сколько тиков назад пузырь лопнул; -1 — не лопался. */
    private var popped = -1
    private var popAt = Vec3.ZERO

    /** Цвета пузыря снизу вверх: от глубины к свету. */
    private val HEIGHT = arrayOf(
        floatArrayOf(0.42f, 0.25f, 1.00f), floatArrayOf(0.20f, 0.50f, 1.00f), floatArrayOf(0.20f, 0.78f, 0.98f),
        floatArrayOf(0.45f, 0.98f, 0.86f), floatArrayOf(0.95f, 1.00f, 0.90f)
    )

    /** Середина стража: вокруг неё падают лучи света. */
    private var guardian: Vec3? = null

    /** Откуда по стенке идёт волна от удара и на каком тике она начнётся. */
    private var rippleFrom = Vec3.ZERO
    private var rippleAt = -1000

    fun ripple(from: Vec3, delay: Int) {
        rippleFrom = from
        rippleAt = ticks + delay
    }

    fun tick() {
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player
        val level = minecraft.level
        if (player == null || level == null) {
            reset()
            return
        }
        if (minecraft.isPaused) return
        ticks++
        val boss = if (!BossesConfig.BATTLE_SCENES.get() || !player.isInWater) null
            else level.getEntitiesOfClass(ElderGuardian::class.java, player.boundingBox.inflate(64.0)) {
                // В финале боя уже нет, а пузырь держится, пока стража не разорвёт
                it.isNoAi && (BossAnimations.perish(it)?.let { t -> t < BossFinale.GUARDIAN_END } ?: (CobblemonClient.battle != null))
            }.firstOrNull()
        val shown = boss != null
        guardian = boss?.boundingBox?.center

        oldSize = size
        if (popped >= 0 && ++popped > POP_TICKS) popped = -1
        if (shown) {
            popped = -1
            if (size == 0f) player.playSound(SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, 0.7f, 0.8f)
            size = (size + 0.035f).coerceAtMost(1f)
            if (ticks % 3 == 0) bubbleAt(player.position().add(0.0, player.bbHeight / 2.0, 0.0), 1)
        } else if (size > 0f) {
            popped = 0
            popAt = player.position().add(0.0, player.bbHeight * 0.55, 0.0)
            size = 0f
            oldSize = 0f
            player.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 1.2f, 0.7f)
            bubbleAt(player.position().add(0.0, player.bbHeight / 2.0, 0.0), 60)
        }
    }

    fun reset() {
        popped = -1
        size = 0f
        oldSize = 0f
        guardian = null
        rippleAt = -1000
    }

    private fun bubbleAt(center: Vec3, count: Int) {
        val level = Minecraft.getInstance().level ?: return
        repeat(count) {
            val yaw = level.random.nextDouble() * 2 * PI
            val height = level.random.nextDouble() * 2 - 1
            val flat = Math.sqrt(1 - height * height)
            val at = center.add(Vec3(sin(yaw) * flat, height, cos(yaw) * flat).scale(RADIUS * 1.05))
            level.addParticle(ParticleTypes.BUBBLE, at.x, at.y, at.z, 0.0, 0.08, 0.0)
        }
    }

    /** После полупрозрачных блоков; матрица вида уже повёрнута по камере. */
    fun render(camera: Vec3, partialTick: Float) {
        val grown = if (popped >= 0) 1f else Mth.lerp(partialTick, oldSize, size)
        if (grown <= 0f) return
        val player = Minecraft.getInstance().player ?: return
        val pop = if (popped >= 0) (popped + partialTick) / POP_TICKS else 0f
        if (pop >= 1f) return
        val middle = if (popped >= 0) popAt else player.getPosition(partialTick).add(0.0, player.bbHeight * 0.55, 0.0)
        val center = middle.subtract(camera)
        val time = ticks + partialTick
        val inside = center.length() < RADIUS
        val look = Minecraft.getInstance().gameRenderer.mainCamera.lookVector
        // Складывается снизу вверх, кубик за кубиком
        val level = -1.05f + 2.2f * grown

        val buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR)
        var drawn = false
        guardian?.let { rays(buffer, it.subtract(camera), time, grown) }
        val hit = time - rippleAt
        val waving = hit > 0 && hit < 30
        val source = rippleFrom.subtract(middle).normalize()
        for (face in faces) {
            val normal = face.normal
            val built = ((level - normal.y - face.noise * 0.18f) * 9).coerceIn(0f, 1f)
            if (built <= 0f) continue
            // Кубики встают на место снаружи внутрь, а когда пузырь лопнул, разлетаются и падают
            var wave = 0f
            if (waving) {
                // Волна расходится от стороны стража и гаснет
                val angle = acos((normal.x * source.x + normal.y * source.y + normal.z * source.z).coerceIn(-1.0, 1.0)).toFloat()
                val behind = (angle - hit * 0.13f) / 0.3f
                wave = exp(-behind * behind) * (1 - hit / 30f)
            }
            // Стенка дышит, кубики то выступают, то прячутся
            val swell = 0.05f * sin(time * 0.07f + normal.x * 3 + normal.y * 4 + normal.z * 2.5f)
            val away = (1 - built) * 1.2f + pop * (1.2f + face.noise * 3.2f) + swell + 0.45f * wave
            val x = center.x.toFloat() + face.x * CUBE + normal.x * away
            val y = center.y.toFloat() + face.y * CUBE + normal.y * away - pop * pop * 1.6f
            val z = center.z.toFloat() + face.z * CUBE + normal.z * away

            val length = Mth.sqrt(x * x + y * y + z * z).coerceAtLeast(0.01f)
            val facing = abs((x * normal.x + y * normal.y + z * normal.z) / length)
            // Волна цвета идёт ступеньками, по целым кубикам
            val film = Mth.floor((sin(normal.y * 6 + sin(normal.x * 4 + time * 0.03f) * 1.4f + time * 0.05f) * 0.5f + 0.5f) * 4) / 4f
            val glint = spot(normal, -0.55f, 0.62f, 0.55f, 0.06f) + spot(normal, -0.27f, 0.82f, 0.50f, 0.014f) +
                0.8f * spot(normal, 0.62f, 0.55f, -0.56f, 0.05f) + 0.5f * spot(normal, 0.5f, -0.6f, 0.62f, 0.03f)
            val shine = if (glint > 0.35f) 1f else 0f
            val rim = if (inside) 0f else (1 - facing).pow(2f) * 0.55f
            val light = when (face.side) {
                Direction.UP -> 1f
                Direction.DOWN -> 0.62f
                Direction.NORTH, Direction.SOUTH -> 0.86f
                else -> 0.74f
            }
            // Изнутри стенка плотнее к краям экрана, а середина остаётся чистой: там идёт бой
            val aside = if (!inside) 0f else ((0.93f - (x * look.x + y * look.y + z * look.z) / length) / 0.28f).coerceIn(0f, 1f)
            // Глазами игрока узор и блики еле видны, особенно перед ним
            val pattern = 0.16f * film + 0.10f * face.noise + 0.32f * shine
            val density = if (inside) 0.01f + 0.20f * aside + pattern * (0.2f + 0.4f * aside) + 0.2f * wave else 0.13f + pattern + rim + 0.4f * wave
            val alpha = density * built * (1 - pop)
            // Высота задаёт основной цвет, поверх него ползут розовые и бирюзовые разводы, как на мыльной плёнке
            val height = ((normal.y + 1) / 2 + (face.noise - 0.5f) * 0.12f).coerceIn(0f, 0.999f) * (HEIGHT.size - 1)
            val low = HEIGHT[height.toInt()]
            val high = HEIGHT[height.toInt() + 1]
            val part = height - height.toInt()
            val stain = (sin(normal.x * 5 + normal.y * 3 - time * 0.035f + 2 * sin(normal.z * 3 + time * 0.02f)) * 0.5f + 0.5f).pow(3f) * 0.75f
            val white = maxOf(shine, 0.8f * wave)
            val red = Mth.lerp(white, Mth.lerp(stain, Mth.lerp(part, low[0], high[0]), 1f), 1f) * light
            val green = Mth.lerp(white, Mth.lerp(stain, Mth.lerp(part, low[1], high[1]), 0.55f), 1f) * light
            val blue = Mth.lerp(white, Mth.lerp(stain, Mth.lerp(part, low[2], high[2]), 0.95f), 1f) * light
            quad(buffer, x, y, z, CUBE / 2 * (1 - pop * 0.5f) * (if (inside) 0.9f else 1f), face.side, red, green, blue, alpha.coerceIn(0f, 0.9f))
            drawn = true
        }
        val mesh = buffer.build()
        if (!drawn || mesh == null) return

        RenderSystem.enableBlend()
        // Изнутри цвет прибавляется к картинке: стенка светится, а не затемняет бой
        if (inside) RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE)
        else RenderSystem.defaultBlendFunc()
        RenderSystem.enableDepthTest()
        RenderSystem.depthMask(false)
        RenderSystem.disableCull()
        RenderSystem.setShader(GameRenderer::getPositionColorShader)
        BufferUploader.drawWithShader(mesh)
        RenderSystem.enableCull()
        RenderSystem.depthMask(true)
        RenderSystem.defaultBlendFunc()
        RenderSystem.disableBlend()
    }

    /** Столбы света сверху вокруг стража; книзу гаснут. */
    private fun rays(buffer: BufferBuilder, at: Vec3, time: Float, strength: Float) {
        for (i in 0 until 7) {
            val angle = i * 0.9f + 0.4f
            val away = 3.2f + i * 5 % 4
            val sway = 0.6f * sin(time * 0.015f + i * 1.7f)
            val x = at.x.toFloat() + sin(angle) * away
            val z = at.z.toFloat() + cos(angle) * away
            val top = at.y.toFloat() + 9f
            val bottom = at.y.toFloat() - 3.5f
            val alpha = strength * (0.13f + 0.07f * sin(time * 0.04f + i * 2.3f))
            for (turn in 0..1) {
                val wide = 0.5f + i % 3 * 0.25f
                val dx = if (turn == 0) wide else 0f
                val dz = if (turn == 0) 0f else wide
                buffer.addVertex(x - dx + sway, top, z - dz).setColor(0.75f, 1f, 0.95f, alpha)
                buffer.addVertex(x + dx + sway, top, z + dz).setColor(0.75f, 1f, 0.95f, alpha)
                buffer.addVertex(x + dx * 1.8f - sway, bottom, z + dz * 1.8f).setColor(0.3f, 0.8f, 1f, 0f)
                buffer.addVertex(x - dx * 1.8f - sway, bottom, z - dz * 1.8f).setColor(0.3f, 0.8f, 1f, 0f)
            }
        }
    }

    /** Грань кубика с серединой (x, y, z) и половиной стороны [half]. */
    private fun quad(
        buffer: BufferBuilder, x: Float, y: Float, z: Float, half: Float, side: Direction, red: Float, green: Float, blue: Float, alpha: Float
    ) {
        for (corner in 0..3) {
            val a = if (corner == 0 || corner == 3) -half else half
            val b = if (corner < 2) -half else half
            when (side.axis) {
                Direction.Axis.X -> buffer.addVertex(x + side.stepX * half, y + a, z + b)
                Direction.Axis.Y -> buffer.addVertex(x + a, y + side.stepY * half, z + b)
                else -> buffer.addVertex(x + a, y + b, z + side.stepZ * half)
            }.setColor(red, green, blue, alpha)
        }
    }

    /** Мягкое пятно вокруг направления (x, y, z); [width] — чем больше, тем шире. */
    private fun spot(normal: Vector3f, x: Float, y: Float, z: Float, width: Float): Float {
        val near = 1 - (normal.x * x + normal.y * y + normal.z * z)
        return Mth.clamp(1.4f * (1 - near / width), 0f, 1f)
    }
}
