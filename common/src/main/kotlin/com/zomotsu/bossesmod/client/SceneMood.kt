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
import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.battle.BossPose
import com.zomotsu.bossesmod.battle.GroundScene
import com.zomotsu.bossesmod.config.BossesConfig
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.util.Mth
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.boss.enderdragon.EnderDragon
import net.minecraft.world.entity.boss.wither.WitherBoss
import net.minecraft.world.entity.monster.ElderGuardian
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

    /** Цвет от 0 до 1. */
    private class Tint(val red: Float, val green: Float, val blue: Float)

    /** Настроение одного босса. */
    private class Tone(
        /** Слои тьмы: чем дальше предмет, тем больше их перед ним. [thick] — плотность каждого, [veil] — тень на всём кадре. */
        val shells: FloatArray, val thick: Float, val veil: Float,
        /** Тьма над головой и у горизонта. */
        val top: Tint, val low: Tint,
        /** Рисунок неба: (угол, высота 0..1, зерно, время) -> яркость квадрата; его цвет и цвет самых ярких мест. */
        val sky: Tint, val hot: Tint, val paint: (Float, Float, Float, Float) -> Float,
        /** Свет за спиной: где он за боссом, насколько выше пола, ширина, длина лучей, сила. */
        val gate: Double, val gateUp: Double, val wide: Double, val reach: Double, val power: Float,
        val glow: Tint, val far: Tint,
        /** Ореол: радиус, на сколько он позади тела, радиус сияния вокруг источника. */
        val halo: Double, val back: Double, val shine: Double,
        /** Туман: цвет, высота над полом и с какого расстояния от середины он начинается; null — тумана нет. */
        val fog: Tint?, val fogUp: Float = 0.12f, val fogFrom: Float = 8f, val fogStep: Float = 0.4f,
        val path: Boolean = true, val storm: Boolean = false,
        /** Как глубоко проваливается свет перед ударом. */
        val dip: Float = 1f,
        /** Небо со звёздами, рисунок мельче. */
        val stars: Boolean = false
    )

    private val DEEP = Tone(
        floatArrayOf(20f, 23f, 27f, 32f, 38f, 45f), 0.36f, 0.12f, Tint(0.005f, 0.02f, 0.035f), Tint(0.015f, 0.105f, 0.135f),
        Tint(0.05f, 0.62f, 0.66f), Tint(0.3f, 0.62f, 0.66f), ::veins,
        5.6, 4.6, 5.2, 11.0, 1f, Tint(0.55f, 1f, 0.95f), Tint(0.1f, 0.72f, 0.77f), 3.4, 1.4, 7.5, Tint(0.008f, 0.085f, 0.105f)
    )
    private val STORM = Tone(
        floatArrayOf(20f, 23f, 27f, 32f, 38f, 45f), 0.34f, 0.12f, Tint(0.02f, 0.016f, 0.028f), Tint(0.125f, 0.095f, 0.125f),
        Tint(0.30f, 0.25f, 0.36f), Tint(0.50f, 0.46f, 0.60f), ::clouds,
        6.5, 4.8, 6.0, 11.0, 0.62f, Tint(0.5f, 0.92f, 1f), Tint(0.08f, 0.42f, 0.62f), 3.8, 1.6, 7.0, Tint(0.075f, 0.062f, 0.08f), storm = true
    )
    private val VOID = Tone(
        floatArrayOf(31f, 35f, 40f, 46f), 0.22f, 0.03f, Tint(0.012f, 0.004f, 0.03f), Tint(0.075f, 0.02f, 0.12f),
        Tint(0.52f, 0.18f, 0.78f), Tint(1f, 0.72f, 1f), ::nebula,
        11.4, 5.0, 11.0, 22.0, 0.72f, Tint(1f, 0.78f, 1f), Tint(0.6f, 0.2f, 0.8f), 7.5, 4.0, 17.0,
        Tint(0.15f, 0.05f, 0.23f), fogUp = -9f, fogFrom = -10f, fogStep = -1.6f, path = false, stars = true
    )
    /** Атаки стража — эталон, поэтому свет перед ударом почти не меняется. */
    private val SEA = Tone(
        floatArrayOf(20f, 24f, 29f, 35f), 0.20f, 0.05f, Tint(0.01f, 0.07f, 0.16f), Tint(0.005f, 0.03f, 0.10f),
        Tint(0.15f, 0.62f, 0.80f), Tint(0.75f, 1f, 0.98f), ::caustics,
        4.2, 1.2, 4.0, 9.0, 0.6f, Tint(0.6f, 1f, 0.95f), Tint(0.12f, 0.6f, 0.8f), 4.2, 2.2, 6.5, null, path = false, dip = 0.25f
    )

    private fun tone(boss: LivingEntity): Tone = when (boss) {
        is WitherBoss -> STORM
        is EnderDragon -> VOID
        is ElderGuardian -> SEA
        else -> DEEP
    }

    private var tone = DEEP
    private var shelled: Tone? = null
    /** Высота пола арены. */
    private var floor = 0.0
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
    /** Сколько тиков назад разошлись тучи; -1 — не расходились. */
    private var dawn = -1
    /** Для какого [dawn] построен купол. */
    private var parted = -1
    private var spot = Vec3.ZERO
    private const val DAWN = 110

    fun reset() {
        boss = null
        strength = 0f; oldStrength = 0f
        dip = 0f; oldDip = 0f
        flare = 0f; oldFlare = 0f
        dawn = -1
    }

    /** Тучи расходятся от зенита, и на место гибели [at] падает луч света. */
    fun part(at: Vec3) {
        flare = 1f
        dawn = 0
        spot = at
    }

    /** Насколько разошлись тучи, от 0 до 1. */
    private fun open(): Float = if (dawn < 0) 0f else SolidEffects.smooth(6.0, 56.0, dawn.toDouble()).toFloat()

    /** Небо вспыхивает. */
    fun flash() {
        flare = 1f
    }

    fun tick() {
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player
        val level = minecraft.level
        if (player == null || level == null) return reset()
        if (minecraft.isPaused) return
        ticks++
        val battle = CobblemonClient.battle != null
        val found = if (!BossesConfig.BATTLE_SCENES.get()) null
            else level.getEntitiesOfClass(Mob::class.java, player.boundingBox.inflate(40.0)) {
                // Дракона держит сцена, ИИ у него не отключён
                BossAnimations.isBoss(it) && (BossAnimations.perish(it)?.let { t -> t < BossFinale.end(it) } ?: (battle && (it.isNoAi || it is EnderDragon)))
            }.minByOrNull { it.distanceToSqr(player) }
        if (found != null && (found !== boss || strength == 0f)) {
            boss = found
            center = player.position().lerp(found.position(), 0.5)
            val line = found.position().subtract(player.position()).multiply(1.0, 0.0, 1.0)
            forward = if (line.length() < 0.5) Vec3.directionFromRotation(0f, player.yRot) else line.normalize()
            tone = tone(found)
            built = -100
            shelled = null
            dawn = -1
            floor = if (found is EnderDragon) player.y else center.y
            gate = found.position().add(forward.scale(tone.gate)).let { Vec3(it.x, (if (found is EnderDragon) player.y else found.y) + tone.gateUp, it.z) }
        }
        if (dawn >= 0 && ++dawn > DAWN) dawn = -1
        oldStrength = strength
        oldDip = dip
        oldFlare = flare
        // Кто ушёл далеко от арены, видит обычный мир
        val near = minecraft.gameRenderer.mainCamera.position.distanceTo(center) < tone.shells[0] - 3
        strength = (strength + if (found != null && near) 0.025f else if (dawn >= 0) -0.016f else if ((tone === VOID || tone === SEA) && found == null && near && CobblemonClient.battle == null) (if (tone === SEA) -0.014f else -0.009f) else -0.05f).coerceIn(0f, 1f)
        // В финале свет проваливается дважды: сердце вырывается, потом лопается
        val death = boss?.takeIf { !it.isRemoved }?.let { BossAnimations.perish(it) }?.toInt()
        val moment = if (death != null) boss!!.let { val hit = BossFinale.pose(it)!!.hitTick; if (death <= hit) hit else BossFinale.end(it) } - death
            else found?.let(MoveEffects::beforeLanding)
        dip += ((if (moment != null && moment in 1..13) 1f else 0f) - dip) * if (moment != null && moment > 0) 0.22f else 0.5f
        flare = if (moment != null && moment == 0) 1f else flare * 0.88f
        if (tone.storm && found != null && since(found, 0f) < 1f && GroundScene.storm(found)) flare = maxOf(flare, 0.7f)
        if (strength == 0f && found == null) boss = null
    }

    /** После всего мира; матрица вида уже повёрнута по камере. */
    fun render(camera: Vec3, partial: Float) {
        mood(camera, partial)
        if (dawn >= 0) sunbeam(camera, dawn + partial)
    }

    private fun mood(camera: Vec3, partial: Float) {
        val shown = SolidEffects.smooth(0.0, 1.0, Mth.lerp(partial, oldStrength, strength).toDouble()).toFloat()
        val boss = boss ?: return
        if (shown <= 0f) return
        val dark = Mth.lerp(partial, oldDip, dip) * tone.dip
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
        // Пока тучи расходятся, купол меняется, но не чаще раза в тик
        if (shelled !== tone || parted != dawn) {
            shelled = tone
            parted = dawn
            SHELL_MESH.upload(::shells)
        }
        SHELL_MESH.draw(at, shown * (tone.thick + 0.08f * hurt + 0.06f * dark))
        MIST_MESH.draw(at, shown)
        RenderSystem.disableDepthTest()
        draw { veil(it, shown * (tone.veil + 0.06f * hurt + 0.34f * dark)) }

        RenderSystem.enableDepthTest()
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE)
        SKY_MESH.draw(at, shown * (1 - 0.8f * dark) * (0.42f + 0.25f * hurt + 0.3f * beat + 0.9f * lit))
        if (tone.storm && since(boss, partial) < 7f && GroundScene.storm(boss)) draw { bolt(it, at, boss, since(boss, partial), shown) }
        val glow = tone.power * shown * (1 - 0.75f * dark) * (0.75f + 0.3f * beat + 0.8f * lit)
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
    private fun beat(boss: LivingEntity, partial: Float): Float = exp(-since(boss, partial) / 6f)

    private fun since(boss: LivingEntity, partial: Float): Float =
        Math.floorMod(boss.level().gameTime, GroundScene.heartbeat(boss).toLong()) + partial

    // ---- Небо каждого босса

    /** Жилы скалка: светятся там, где волна близка к нулю. */
    private fun veins(yaw: Float, high: Float, grain: Float, time: Float): Float {
        val wave = sin(yaw * 3 + 2.2f * sin(high * 5 - time * 0.006f) + 0.8f * sin(yaw * 7 + time * 0.004f)) + 0.35f * sin(yaw * 11 - high * 9)
        val vein = (1 - Math.abs(wave) * 3.2f - grain * 0.45f).coerceIn(0f, 1f)
        val spark = if (grain > 0.985f) 0.5f + 0.5f * sin(time * 0.06f + yaw * 15) else 0f
        // У самого верха и у земли гаснет
        return (Mth.floor(vein * 4) / 4f + spark) * (high * 6).coerceIn(0f, 1f) * ((1 - high) * 3).coerceIn(0f, 1f)
    }

    /** Рваные грозовые тучи ползут по кругу. */
    private fun clouds(yaw: Float, high: Float, grain: Float, time: Float): Float {
        val drift = yaw + time * 0.004f
        val wave = sin(Mth.floor(drift * 2 / PI.toFloat() * 24) / 24f * PI.toFloat() + 1.6f * sin(high * 6)) + 0.7f * sin(drift * 5 + high * 9) + 0.5f * sin(yaw * 9 - time * 0.01f)
        val puff = (wave * 0.45f + 0.15f - grain * 0.3f).coerceIn(0f, 1f)
        return Mth.floor(puff * 5) / 5f * (high * 5).coerceIn(0f, 1f) * ((1 - high) * 4).coerceIn(0f, 1f)
    }

    /** Туманность полосой через всё небо. */
    private fun nebula(yaw: Float, high: Float, grain: Float, time: Float): Float {
        val off = (high - 0.45f - 0.22f * sin(yaw * 2 + 0.6f)) / 0.17f
        val smoke = 0.55f + 0.45f * sin(yaw * 7 + 2 * sin(high * 8 + time * 0.005f)) * sin(yaw * 3 - time * 0.004f)
        val band = (exp(-off * off) * smoke - grain * 0.2f).coerceIn(0f, 1f)
        return Mth.floor(band * 6) / 6f * 0.7f * (high * 5).coerceIn(0f, 1f) * ((1 - high) * 5).coerceIn(0f, 1f)
    }

    /** Сетка бликов от поверхности моря, чем выше, тем ярче. */
    private fun caustics(yaw: Float, high: Float, grain: Float, time: Float): Float {
        val x = sin(yaw) * (1 - high) * 14
        val z = cos(yaw) * (1 - high) * 14
        val net = Math.abs(sin(x + sin(z * 0.8f + time * 0.03f)) + sin(z * 1.1f - time * 0.024f + sin(x * 0.7f)))
        val line = (1 - net * 1.9f - grain * 0.25f).coerceIn(0f, 1f)
        return Mth.floor(line * 4) / 4f * ((high - 0.25f) * 1.8f).coerceIn(0f, 1f)
    }

    /** Молния по небу за спиной босса: ломаная с отростком, вспыхивает и гаснет. */
    private fun bolt(buffer: BufferBuilder, at: Vec3, boss: LivingEntity, since: Float, alpha: Float) {
        val seed = (boss.level().gameTime / GroundScene.heartbeat(boss)).toInt()
        fun chance(i: Int) = Math.floorMod((seed * 31 + i) * 73428767 xor (seed + i * 17) * 912931, 1000) / 1000f
        val shown = alpha * (1 - since / 7f) * if (since > 2f && since < 3f) 0.35f else 1f
        val radius = tone.shells.last() - 2
        val main = Math.atan2(forward.x, forward.z).toFloat() + (chance(1) - 0.5f) * 1.9f
        fun place(yaw: Float, tilt: Float) = at.add((sin(yaw) * cos(tilt) * radius).toDouble(), (sin(tilt) * radius).toDouble(), (cos(yaw) * cos(tilt) * radius).toDouble())
        fun line(startYaw: Float, startTilt: Float, count: Int, lean: Float, wide: Float, salt: Int) {
            var yaw = startYaw
            var tilt = startTilt
            for (i in 0 until count) {
                val nextYaw = yaw + (chance(salt + i) - 0.5f + lean) * 0.13f
                val nextTilt = tilt - 0.075f
                val a = place(yaw, tilt)
                val b = place(nextYaw, nextTilt)
                val across = b.subtract(a).cross(a).normalize()
                for ((size, light) in listOf(wide * 3.2f to 0.22f, wide to 1f)) {
                    val w = across.scale(size.toDouble())
                    vertex(buffer, a.subtract(w), 0.8f, 0.85f, 1f, shown * light)
                    vertex(buffer, b.subtract(w), 0.8f, 0.85f, 1f, shown * light)
                    vertex(buffer, b.add(w), 0.8f, 0.85f, 1f, shown * light)
                    vertex(buffer, a.add(w), 0.8f, 0.85f, 1f, shown * light)
                }
                if (salt < 50 && i == 4) line(nextYaw, nextTilt, 5, if (chance(7) > 0.5f) 0.7f else -0.7f, wide * 0.55f, 60)
                yaw = nextYaw
                tilt = nextTilt
            }
        }
        line(main, 0.95f, 12, 0f, 0.2f, 10)
    }

    private fun way(i: Int, j: Int, around: Int, rows: Int): Vector3f {
        val yaw = 2 * PI.toFloat() * i / around
        val tilt = PI.toFloat() * j / rows
        return Vector3f(sin(yaw) * sin(tilt), cos(tilt), cos(yaw) * sin(tilt))
    }

    private fun shells(buffer: BufferBuilder) {
        val open = open()
        val top = tone.top
        val under = tone.low
        for (radius in tone.shells) for (i in 0 until AROUND) for (j in 0 until ROWS) {
            fun point(a: Int, b: Int) {
                val way = way(i + a, j + b, AROUND, ROWS)
                // У горизонта тьма отдаёт цветом босса, над головой почти чёрная
                val low = (1 - Math.abs(way.y - 0.05f) * 2.4f).coerceIn(0f, 1f)
                buffer.addVertex(way.x * radius, way.y * radius, way.z * radius)
                    .setColor(Mth.lerp(low, top.red, under.red), Mth.lerp(low, top.green, under.green), Mth.lerp(low, top.blue, under.blue), if (open == 0f) 1f else ((1.25f - open * 1.6f - way.y) * 3.5f).coerceIn(0f, 1f))
            }
            point(0, 0); point(0, 1); point(1, 1); point(1, 0)
        }
    }

    /** Туман глубин стелется по земле вокруг арены: клочья из квадратов в три слоя, внутри арены его нет. */
    private fun mist(buffer: BufferBuilder, time: Float) {
        val fog = tone.fog ?: return
        val base = (floor - center.y).toFloat() + tone.fogUp
        for (layer in 0..2) for (x in -MIST..MIST) for (z in -MIST..MIST) {
            val away = Mth.sqrt((x * x + z * z).toFloat()) * CLOUD
            if (away < tone.fogFrom || away > 27f) continue
            val puff = 0.5f + 0.5f * sin(x * 0.9f + time * 0.012f + layer * 2) * sin(z * 0.8f - time * 0.009f + layer)
            val edge = ((away - tone.fogFrom - 1.2f * puff) / 3.5f).coerceIn(0f, 1f) * ((27f - away) / 6f).coerceIn(0f, 1f)
            val shown = Mth.floor(edge * (0.62f + 0.24f * puff) * 8) / 8f
            if (shown <= 0f) continue
            val y = base + layer * tone.fogStep + 0.12f * puff
            val left = (x - 0.5f) * CLOUD
            val front = (z - 0.5f) * CLOUD
            for ((a, b) in CORNERS) {
                buffer.addVertex(left + a * CLOUD, y, front + b * CLOUD).setColor(fog.red * (0.82f + 0.36f * puff), fog.green * (0.82f + 0.36f * puff), fog.blue * (0.82f + 0.36f * puff), shown)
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

    /** Небо светится квадратами. */
    private fun sky(buffer: BufferBuilder, time: Float) {
        val radius = tone.shells.last() - 1
        val cold = tone.sky
        val hot = tone.hot
        val open = open()
        val fine = if (tone.stars) 2 else 1
        val around = SKY_AROUND * fine
        val rows = SKY_ROWS * fine
        if (tone.stars) stars(buffer, radius - 1, time)
        for (j in 0 until rows / 2 + 1) for (i in 0 until around) {
            val yaw = 2 * PI.toFloat() * i / around
            val high = 1 - j / (rows / 2f)
            val grain = Math.floorMod(i * 73428767 xor j * 912931, 1000) / 1000f
            // Тучи тают рваным краем
            val shown = tone.paint(yaw, high, grain, time) * if (open == 0f) 1f else ((1.2f - open * 1.5f - high + 0.12f * grain) * 6).coerceIn(0f, 1f)
            val warm = shown * shown
            if (shown < 0.02f) continue
            fun point(a: Int, b: Int) {
                val way = way(i + a, j + b, around, rows)
                buffer.addVertex(way.x * radius, way.y * radius, way.z * radius)
                    .setColor(Mth.lerp(warm, cold.red, hot.red), Mth.lerp(warm, cold.green, hot.green), Mth.lerp(warm, cold.blue, hot.blue), shown.coerceAtMost(1f))
            }
            point(0, 0); point(0, 1); point(1, 1); point(1, 0)
        }
    }

    /** Мелкие квадратные звёзды, мерцают вразнобой. Одни белые, другие сиреневые. */
    private fun stars(buffer: BufferBuilder, radius: Float, time: Float) {
        for (i in 0 until 260) {
            // Ровно по полусфере: спираль с золотым углом
            val high = 0.06f + 0.92f * (i + 0.5f) / 260
            val yaw = i * 2.39996f + sin(i * 12.9f) * 0.12f
            val flat = Mth.sqrt(1 - high * high)
            val middle = Vec3((sin(yaw) * flat).toDouble(), high.toDouble(), (cos(yaw) * flat).toDouble())
            val right = Vec3(cos(yaw).toDouble(), 0.0, -sin(yaw).toDouble())
            val up = middle.cross(right)
            val size = if (i % 11 == 0) 0.0075 else 0.0035 + i * 7 % 5 * 0.0006
            val shown = 0.55f + 0.45f * sin(time * (0.05f + i % 7 * 0.01f) + i * 1.9f)
            val lilac = i % 3 == 0
            for ((a, b) in STAR) {
                val at = middle.add(right.scale(a * size)).add(up.scale(b * size)).scale(radius.toDouble())
                buffer.addVertex(at.x.toFloat(), at.y.toFloat(), at.z.toFloat()).setColor(if (lilac) 0.85f else 1f, if (lilac) 0.6f else 0.92f, 1f, shown)
            }
        }
    }

    private val STAR = listOf(-1 to -1, -1 to 1, 1 to 1, 1 to -1)

    /** Контровой свет: ореол за спиной босса, косые лучи из портала и отсвет на полу. */
    private fun backlight(buffer: BufferBuilder, camera: Vec3, body: Vec3, time: Float, alpha: Float) {
        val side = Vec3(forward.z, 0.0, -forward.x)
        // Ореол всегда позади тела, если смотреть из камеры
        val behind = body.subtract(camera).normalize()
        disc(buffer, body.add(behind.scale(tone.back)).subtract(camera), tone.halo, 0.5f * alpha)
        disc(buffer, gate.subtract(camera), tone.shine, 0.28f * alpha)
        val hot = tone.glow
        val cold = tone.far

        for (i in 0 until 9) {
            val hand = (i - 4) / 4.0
            val sway = 0.35 * sin(time * 0.017 + i * 2.1)
            val from = gate.add(side.scale(hand * tone.wide)).add(0.0, 1.8 * cos(i * 2.4), 0.0)
            val to = from.add(forward.scale(-tone.reach - i * 5 % 4)).add(side.scale(hand * 3.4 + sway)).subtract(0.0, 3.4 + sway, 0.0)
            val soft = alpha * (0.10f + 0.05f * sin(time * 0.05f + i * 1.7f))
            val width = 0.45 + i * 3 % 4 * 0.22
            val across = to.subtract(from).cross(from.subtract(camera)).normalize()
            for (edge in intArrayOf(-1, 1)) {
                val a = from.subtract(camera)
                val b = to.subtract(camera)
                val wide = across.scale(edge * width)
                vertex(buffer, a, hot.red, hot.green, hot.blue, soft)
                vertex(buffer, a.add(wide), cold.red, cold.green, cold.blue, 0f)
                vertex(buffer, b.add(wide.scale(2.4)), cold.red, cold.green, cold.blue, 0f)
                vertex(buffer, b, cold.red, cold.green, cold.blue, 0f)
            }
        }

        // Дорожка света от портала к игроку, поверх плит пола
        if (!tone.path) return
        val start = Vec3(gate.x, floor + 0.07, gate.z)
        val steps = 12
        for (k in 0 until steps) for (edge in intArrayOf(-1, 1)) {
            fun point(step: Int, out: Double) {
                val part = step / steps.toFloat()
                val at = start.add(forward.scale(-14.0 * part)).add(side.scale(edge * out * (4.5 + 2.5 * part))).subtract(camera)
                vertex(buffer, at, cold.red, cold.green, cold.blue, if (out > 0) 0f else 0.34f * alpha * (1 - part) * (1 - part))
            }
            point(k, 0.0); point(k, 1.0); point(k + 1, 1.0); point(k + 1, 0.0)
        }
    }

    /** Тёплый луч с неба: несколько мягких полос сходятся вверху и пятно на земле. */
    private fun sunbeam(camera: Vec3, age: Float) {
        val alpha = (SolidEffects.smooth(10.0, 30.0, age.toDouble()) * (1 - SolidEffects.smooth(DAWN - 34.0, DAWN.toDouble(), age.toDouble()))).toFloat()
        if (alpha <= 0f) return
        RenderSystem.enableBlend()
        RenderSystem.depthMask(false)
        RenderSystem.disableCull()
        RenderSystem.enableDepthTest()
        RenderSystem.setShader(GameRenderer::getPositionColorShader)
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE)
        val foot = spot.add(0.0, 0.1, 0.0).subtract(camera)
        draw { buffer ->
            for (i in 0 until 7) {
                val angle = i * 2.4
                val away = 0.45 * i * 0.6
                val a = foot.add(sin(angle) * away * 1.3, 0.0, cos(angle) * away * 1.3)
                val b = foot.add(sin(angle) * away * 0.6 + 7, 30.0, cos(angle) * away * 0.6 + 3)
                val wide = b.subtract(a).cross(a).normalize().scale(0.7 + i % 3 * 0.35)
                val soft = alpha * (0.085f + 0.03f * sin(age * 0.07f + i * 1.9f))
                for (edge in intArrayOf(-1, 1)) {
                    vertex(buffer, a, 1f, 0.9f, 0.62f, soft)
                    vertex(buffer, a.add(wide.scale(edge * 1.5)), 1f, 0.8f, 0.45f, 0f)
                    vertex(buffer, b.add(wide.scale(edge.toDouble())), 1f, 0.8f, 0.45f, 0f)
                    vertex(buffer, b, 1f, 0.94f, 0.75f, soft)
                }
            }
            val around = 28
            for (i in 0 until around) {
                fun rim(k: Int) = foot.add(sin(2 * PI * k / around) * 3.2, 0.0, cos(2 * PI * k / around) * 3.2)
                vertex(buffer, foot, 1f, 0.9f, 0.62f, 0.35f * alpha)
                vertex(buffer, rim(i), 1f, 0.8f, 0.45f, 0f)
                vertex(buffer, rim(i + 1), 1f, 0.8f, 0.45f, 0f)
                vertex(buffer, foot, 1f, 0.9f, 0.62f, 0.5f * alpha)
            }
        }
        RenderSystem.defaultBlendFunc()
        RenderSystem.enableCull()
        RenderSystem.depthMask(true)
        RenderSystem.disableBlend()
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
        val hot = tone.glow
        val cold = tone.far
        for (i in 0 until around) for (k in 0 until 3) {
            vertex(buffer, rim(i, rings[k]), (hot.red + cold.red) / 2, (hot.green + cold.green) / 2, (hot.blue + cold.blue) / 2, alpha * tones[k])
            vertex(buffer, rim(i, rings[k + 1]), cold.red, cold.green, cold.blue, alpha * tones[k + 1])
            vertex(buffer, rim(i + 1, rings[k + 1]), cold.red, cold.green, cold.blue, alpha * tones[k + 1])
            vertex(buffer, rim(i + 1, rings[k]), (hot.red + cold.red) / 2, (hot.green + cold.green) / 2, (hot.blue + cold.blue) / 2, alpha * tones[k])
        }
    }
}
