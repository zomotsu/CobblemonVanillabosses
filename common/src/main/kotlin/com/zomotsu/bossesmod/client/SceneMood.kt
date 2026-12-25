package com.zomotsu.bossesmod.client

import com.cobblemon.mod.common.client.CobblemonClient
import com.mojang.blaze3d.platform.GlStateManager
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.BufferBuilder
import com.mojang.blaze3d.vertex.BufferUploader
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.Tesselator
import com.mojang.blaze3d.vertex.VertexBuffer
import com.mojang.blaze3d.vertex.VertexFormat
import com.zomotsu.bossesmod.battle.GroundScene
import com.zomotsu.bossesmod.config.BossesConfig
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.util.Mth
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.monster.warden.Warden
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Настроение боя: небо и даль темнеют в цвет босса, перед ударом свет проваливается, за спиной босса сияет его портал.
 * Рисуется поверх готового кадра только у того, кто сражается, поэтому одинаково видно с шейдерами и без них.
 */
object SceneMood {

    /** Слои тьмы: чем дальше предмет, тем больше их перед ним. */
    private val SHELLS = floatArrayOf(20f, 23f, 27f, 32f, 38f, 45f)
    /** Клочок тумана: сторона в блоках и сколько их от середины до края. */
    private const val CLOUD = 1.5f
    private const val MIST = 18
    private val CORNERS = arrayOf(0f to 0f, 0f to 1f, 1f to 1f, 1f to 0f)
    private const val AROUND = 40
    private const val ROWS = 20
    /** Небо из крупных квадратов, как всё вокруг. */
    private const val SKY_AROUND = 96
    private const val SKY_ROWS = 26

    private var boss: LivingEntity? = null
    private var center = Vec3.ZERO
    private var forward = Vec3(0.0, 0.0, 1.0)
    private var gate = Vec3.ZERO

    private var strength = 0f
    private var oldStrength = 0f
    /** Провал света перед ударом и вспышка неба после него. */
    private var dip = 0f
    private var oldDip = 0f
    private var flare = 0f
    private var oldFlare = 0f
    private var ticks = 0

    fun reset() {
        boss = null
        strength = 0f; oldStrength = 0f
        dip = 0f; oldDip = 0f
        flare = 0f; oldFlare = 0f
    }

    fun tick() {
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player
        val level = minecraft.level
        if (player == null || level == null) return reset()
        if (minecraft.isPaused) return
        ticks++
        val found = if (!BossesConfig.BATTLE_SCENES.get() || CobblemonClient.battle == null) null
            else level.getEntitiesOfClass(Warden::class.java, player.boundingBox.inflate(40.0)) { it.isNoAi }.minByOrNull { it.distanceToSqr(player) }
        if (found != null && (found !== boss || strength == 0f)) {
            boss = found
            center = player.position().lerp(found.position(), 0.5)
            val line = found.position().subtract(player.position()).multiply(1.0, 0.0, 1.0)
            forward = if (line.length() < 0.5) Vec3.directionFromRotation(0f, player.yRot) else line.normalize()
            gate = found.position().add(forward.scale(5.6)).add(0.0, 4.6, 0.0)
        }
        oldStrength = strength
        oldDip = dip
        oldFlare = flare
        // Кто ушёл далеко от арены, видит обычный мир
        val near = minecraft.gameRenderer.mainCamera.position.distanceTo(center) < SHELLS[0] - 3
        strength = (strength + if (found != null && near) 0.025f else -0.05f).coerceIn(0f, 1f)
        val moment = found?.let(MoveEffects::beforeLanding)
        dip += ((if (moment != null && moment in 1..13) 1f else 0f) - dip) * if (moment != null && moment > 0) 0.22f else 0.5f
        flare = if (moment != null && moment == 0) 1f else flare * 0.88f
        if (strength == 0f && found == null) boss = null
    }

    /** После всего мира; матрица вида уже повёрнута по камере. */
    fun render(camera: Vec3, partial: Float) {
        val shown = SolidEffects.smooth(0.0, 1.0, Mth.lerp(partial, oldStrength, strength).toDouble()).toFloat()
        val boss = boss ?: return
        if (shown <= 0f) return
        val dark = Mth.lerp(partial, oldDip, dip)
        val lit = Mth.lerp(partial, oldFlare, flare)
        val time = ticks + partial
        val hurt = 1 - (boss.health / boss.maxHealth).coerceIn(0f, 1f)
        val beat = beat(boss, partial)
        val at = center.subtract(camera)

        RenderSystem.enableBlend()
        RenderSystem.depthMask(false)
        RenderSystem.disableCull()
        RenderSystem.setShader(GameRenderer::getPositionColorShader)

        RenderSystem.defaultBlendFunc()
        RenderSystem.enableDepthTest()
        if (ticks - built !in 0..3) {
            built = ticks
            MIST_MESH.upload { mist(it, ticks.toFloat()) }
            SKY_MESH.upload { sky(it, ticks.toFloat()) }
        }
        if (!SHELL_MESH.full) SHELL_MESH.upload(::shells)
        SHELL_MESH.draw(at, shown * (0.36f + 0.08f * hurt + 0.06f * dark))
        MIST_MESH.draw(at, shown)
        RenderSystem.disableDepthTest()
        draw { veil(it, shown * (0.12f + 0.06f * hurt + 0.34f * dark)) }

        RenderSystem.enableDepthTest()
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE)
        SKY_MESH.draw(at, shown * (1 - 0.8f * dark) * (0.42f + 0.25f * hurt + 0.3f * beat + 0.9f * lit))
        val glow = shown * (1 - 0.75f * dark) * (0.75f + 0.3f * beat + 0.8f * lit)
        draw { backlight(it, camera, boss.getPosition(partial).add(0.0, boss.bbHeight * 0.55, 0.0), time, glow) }

        RenderSystem.defaultBlendFunc()
        RenderSystem.enableCull()
        RenderSystem.depthMask(true)
        RenderSystem.disableBlend()
    }

    /** Сетка вокруг середины арены лежит в видеопамяти: купол, туман и небо меняются медленно, считать их каждый кадр дорого. */
    private class Mesh {
        private var buffer: VertexBuffer? = null
        var full = false
            private set

        fun upload(shape: (BufferBuilder) -> Unit) {
            val builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR)
            shape(builder)
            val mesh = builder.build()
            full = mesh != null
            if (mesh == null) return
            val target = buffer ?: VertexBuffer(VertexBuffer.Usage.DYNAMIC).also { buffer = it }
            target.bind()
            target.upload(mesh)
            VertexBuffer.unbind()
        }

        fun draw(at: Vec3, alpha: Float) {
            val target = buffer ?: return
            val shader = RenderSystem.getShader() ?: return
            if (!full || alpha <= 0f) return
            val view = Matrix4f(RenderSystem.getModelViewMatrix()).translate(at.x.toFloat(), at.y.toFloat(), at.z.toFloat())
            RenderSystem.setShaderColor(1f, 1f, 1f, alpha)
            target.bind()
            target.drawWithShader(view, RenderSystem.getProjectionMatrix(), shader)
            VertexBuffer.unbind()
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f)
        }
    }

    private val SHELL_MESH = Mesh()
    private val MIST_MESH = Mesh()
    private val SKY_MESH = Mesh()
    private var built = -100

    private inline fun draw(shape: (BufferBuilder) -> Unit) {
        val buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR)
        shape(buffer)
        buffer.build()?.let(BufferUploader::drawWithShader)
    }

    /** Удар сердца: в тот же миг, когда по полу расходится волна. */
    private fun beat(boss: LivingEntity, partial: Float): Float {
        val since = Math.floorMod(boss.level().gameTime, GroundScene.heartbeat(boss).toLong()) + partial
        return exp(-since / 6f)
    }

    private fun way(i: Int, j: Int, around: Int, rows: Int): Vector3f {
        val yaw = 2 * PI.toFloat() * i / around
        val tilt = PI.toFloat() * j / rows
        return Vector3f(sin(yaw) * sin(tilt), cos(tilt), cos(yaw) * sin(tilt))
    }

    private fun shells(buffer: BufferBuilder) {
        for (radius in SHELLS) for (i in 0 until AROUND) for (j in 0 until ROWS) {
            fun point(a: Int, b: Int) {
                val way = way(i + a, j + b, AROUND, ROWS)
                // У горизонта тьма отдаёт морской волной, над головой почти чёрная
                val low = (1 - Math.abs(way.y - 0.05f) * 2.4f).coerceIn(0f, 1f)
                buffer.addVertex(way.x * radius, way.y * radius, way.z * radius)
                    .setColor(0.005f + 0.01f * low, 0.02f + 0.085f * low, 0.035f + 0.1f * low, 1f)
            }
            point(0, 0); point(0, 1); point(1, 1); point(1, 0)
        }
    }

    /** Туман глубин стелется по земле вокруг арены: клочья из квадратов в три слоя, внутри арены его нет. */
    private fun mist(buffer: BufferBuilder, time: Float) {
        for (layer in 0..2) for (x in -MIST..MIST) for (z in -MIST..MIST) {
            val away = Mth.sqrt((x * x + z * z).toFloat()) * CLOUD
            if (away < 8f || away > SHELLS[2]) continue
            val puff = 0.5f + 0.5f * sin(x * 0.9f + time * 0.012f + layer * 2) * sin(z * 0.8f - time * 0.009f + layer)
            val edge = ((away - 8f - 1.2f * puff) / 3.5f).coerceIn(0f, 1f)
            val shown = Mth.floor(edge * (0.62f + 0.24f * puff) * 8) / 8f
            if (shown <= 0f) continue
            val y = 0.12f + layer * 0.4f + 0.12f * puff
            val left = (x - 0.5f) * CLOUD
            val front = (z - 0.5f) * CLOUD
            for ((a, b) in CORNERS) {
                buffer.addVertex(left + a * CLOUD, y, front + b * CLOUD).setColor(0.008f, 0.07f + 0.03f * puff, 0.09f + 0.03f * puff, shown)
            }
        }
    }

    /** Лёгкая тень на всём кадре: арена не должна сиять полуднем под чёрным небом. */
    private fun veil(buffer: BufferBuilder, alpha: Float) {
        val view = Minecraft.getInstance().gameRenderer.mainCamera
        val look = view.lookVector
        val left = Vector3f(view.leftVector).mul(3f)
        val up = Vector3f(view.upVector).mul(3f)
        for ((a, b) in listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f)) {
            buffer.addVertex(look.x * 0.5f + left.x * a + up.x * b, look.y * 0.5f + left.y * a + up.y * b, look.z * 0.5f + left.z * a + up.z * b)
                .setColor(0f, 0.03f, 0.05f, alpha.coerceIn(0f, 0.6f))
        }
    }

    /** Прожилки скалка по небу: светятся квадратами и медленно ползут вверх. */
    private fun sky(buffer: BufferBuilder, time: Float) {
        val radius = SHELLS.last() - 1
        for (j in 0 until SKY_ROWS / 2 + 1) for (i in 0 until SKY_AROUND) {
            val yaw = 2 * PI.toFloat() * i / SKY_AROUND
            val high = 1 - j / (SKY_ROWS / 2f)
            val grain = Math.floorMod(i * 73428767 xor j * 912931, 1000) / 1000f
            // Жила там, где волна близка к нулю
            val wave = sin(yaw * 3 + 2.2f * sin(high * 5 - time * 0.006f) + 0.8f * sin(yaw * 7 + time * 0.004f)) +
                0.35f * sin(yaw * 11 - high * 9)
            val vein = (1 - Math.abs(wave) * 3.2f - grain * 0.45f).coerceIn(0f, 1f)
            val spark = if (grain > 0.985f) 0.5f + 0.5f * sin(time * 0.06f + i) else 0f
            // У самого верха и у земли гаснет
            val fade = (high * 6).coerceIn(0f, 1f) * ((1 - high) * 3).coerceIn(0f, 1f)
            val shown = (Mth.floor(vein * 4) / 4f + spark) * fade
            if (shown < 0.02f) continue
            fun point(a: Int, b: Int) {
                val way = way(i + a, j + b, SKY_AROUND, SKY_ROWS)
                buffer.addVertex(way.x * radius, way.y * radius, way.z * radius)
                    .setColor(0.05f + 0.25f * vein * vein, 0.62f, 0.66f, shown.coerceAtMost(1f))
            }
            point(0, 0); point(0, 1); point(1, 1); point(1, 0)
        }
    }

    /** Контровой свет: ореол за спиной босса, косые лучи из портала и отсвет на полу. */
    private fun backlight(buffer: BufferBuilder, camera: Vec3, body: Vec3, time: Float, alpha: Float) {
        val side = Vec3(forward.z, 0.0, -forward.x)
        // Ореол всегда позади тела, если смотреть из камеры
        val behind = body.subtract(camera).normalize()
        disc(buffer, body.add(behind.scale(1.4)).subtract(camera), 3.4, 0.5f * alpha)
        disc(buffer, gate.subtract(camera), 7.5, 0.28f * alpha)

        for (i in 0 until 9) {
            val hand = (i - 4) / 4.0
            val sway = 0.35 * sin(time * 0.017 + i * 2.1)
            val from = gate.add(side.scale(hand * 5.2)).add(0.0, 1.8 * cos(i * 2.4), 0.0)
            val to = from.add(forward.scale(-11.0 - i * 5 % 4)).add(side.scale(hand * 3.4 + sway)).subtract(0.0, 3.4 + sway, 0.0)
            val soft = alpha * (0.10f + 0.05f * sin(time * 0.05f + i * 1.7f))
            val width = 0.45 + i * 3 % 4 * 0.22
            val across = to.subtract(from).cross(from.subtract(camera)).normalize()
            for (edge in intArrayOf(-1, 1)) {
                val a = from.subtract(camera)
                val b = to.subtract(camera)
                val wide = across.scale(edge * width)
                vertex(buffer, a, 0.55f, 1f, 0.95f, soft)
                vertex(buffer, a.add(wide), 0.1f, 0.7f, 0.75f, 0f)
                vertex(buffer, b.add(wide.scale(2.4)), 0.05f, 0.5f, 0.6f, 0f)
                vertex(buffer, b, 0.05f, 0.5f, 0.6f, 0f)
            }
        }

        // Дорожка света от портала к игроку, поверх плит пола
        val floor = Vec3(gate.x, center.y + 0.07, gate.z)
        val steps = 12
        for (k in 0 until steps) for (edge in intArrayOf(-1, 1)) {
            fun point(step: Int, out: Double) {
                val part = step / steps.toFloat()
                val at = floor.add(forward.scale(-14.0 * part)).add(side.scale(edge * out * (4.5 + 2.5 * part))).subtract(camera)
                vertex(buffer, at, 0.1f, 0.75f, 0.78f, if (out > 0) 0f else 0.34f * alpha * (1 - part) * (1 - part))
            }
            point(k, 0.0); point(k, 1.0); point(k + 1, 1.0); point(k + 1, 0.0)
        }
    }

    private fun vertex(buffer: BufferBuilder, at: Vec3, red: Float, green: Float, blue: Float, alpha: Float) {
        buffer.addVertex(at.x.toFloat(), at.y.toFloat(), at.z.toFloat()).setColor(red, green, blue, alpha.coerceIn(0f, 1f))
    }

    /** Мягкое пятно света лицом к камере. */
    private fun disc(buffer: BufferBuilder, at: Vec3, radius: Double, alpha: Float) {
        val view = Minecraft.getInstance().gameRenderer.mainCamera
        val left = Vec3(view.leftVector)
        val up = Vec3(view.upVector)
        val around = 24
        fun rim(i: Int, part: Double) = at.add(left.scale(cos(2 * PI * i / around) * radius * part)).add(up.scale(sin(2 * PI * i / around) * radius * part))
        val rings = doubleArrayOf(0.0, 0.35, 0.65, 1.0)
        val tones = floatArrayOf(1f, 0.55f, 0.18f, 0f)
        for (i in 0 until around) for (k in 0 until 3) {
            vertex(buffer, rim(i, rings[k]), 0.35f, 0.95f, 0.92f, alpha * tones[k])
            vertex(buffer, rim(i, rings[k + 1]), 0.12f, 0.75f, 0.8f, alpha * tones[k + 1])
            vertex(buffer, rim(i + 1, rings[k + 1]), 0.12f, 0.75f, 0.8f, alpha * tones[k + 1])
            vertex(buffer, rim(i + 1, rings[k]), 0.35f, 0.95f, 0.92f, alpha * tones[k])
        }
    }
}
