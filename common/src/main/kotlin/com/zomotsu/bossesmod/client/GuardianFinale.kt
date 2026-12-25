package com.zomotsu.bossesmod.client

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.battle.BossPose
import com.zomotsu.bossesmod.client.SolidEffects.FOAM
import com.zomotsu.bossesmod.client.SolidEffects.Pen
import com.zomotsu.bossesmod.client.SolidEffects.Shape
import com.zomotsu.bossesmod.client.SolidEffects.Sheet
import com.zomotsu.bossesmod.client.SolidEffects.WATER
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.client.Minecraft
import net.minecraft.client.model.geom.ModelLayers
import net.minecraft.client.model.geom.ModelPart
import net.minecraft.client.renderer.LevelRenderer
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Гибель Древнего стража. Глаз гаснет, шипы отваливаются по одному и медленно тонут, тело ложится на дно. Из пустых
 * гнёзд бьёт свет, и на [BossFinale.GUARDIAN_END] стража разрывает столб пузырей, в котором уходит вверх его дух.
 */
class GuardianFinale(boss: LivingEntity) : Shape(boss, BossFinale.GUARDIAN_END + 74, Sheet.GUARDIAN) {
    override val outlives get() = true

    private class Lost(val at: Vec3, val way: Vec3)

    private val up = Vec3(0.0, 1.0, 0.0)
    private val phase = boss.random.nextDouble() * 2 * PI
    private val hit = BossPose.SINK.hitTick.toDouble()
    private val last = BossFinale.GUARDIAN_END.toDouble()
    private val base = boss.position()
    private val floor: Double
    private val lost = arrayOfNulls<Lost>(12)
    private val yaw = boss.yBodyRot

    init {
        val bottom = boss.level().clip(ClipContext(base.add(0.0, 0.5, 0.0), base.subtract(0.0, 24.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, boss))
        floor = if (bottom.type == HitResult.Type.MISS) base.y - 24 else bottom.location.y
        // Если дно далеко, он успевает лишь начать тонуть
        drop = (base.y - floor + 0.1).coerceIn(0.0, 6.0)
    }

    /** Середина тела. */
    fun center(t: Double): Vec3 = base.add(0.0, boss.bbHeight / 2.0 + lift(t), 0.0)

    val heart = center(last)

    /** Долетел ли он до дна. */
    val landed = base.y - floor < 6

    /** Насколько дух поднялся через [age] тиков после взрыва. */
    fun rise(age: Double): Double = 0.6 + 5.4 * smooth(6.0, 60.0, age)

    override fun draw(pen: Pen, t: Double, partial: Float) {
        if (t < last) {
            BossBones.spikes(boss).forEachIndexed { i, spot -> if (t < falls(i) || lost[i] == null) lost[i] = Lost(spot.at, spot.way) }
            return
        }
        val age = t - last
        column(pen, age)
        if (age < 24) wheel(pen, heart.subtract(0.0, 0.7, 0.0), up, 0.8 + 9 * (1 - Math.pow(1 - age / 24, 2.5)), 0.4 * (1 - age / 24), 0.16, phase, FOAM, 44)
    }

    /** Столб: закрученные струи воды и пены поднимаются от дна, по ним бегут кольца. */
    private fun column(pen: Pen, age: Double) {
        val head = smooth(0.0, 13.0, age)
        val tail = smooth(17.0, 40.0, age)
        if (tail >= 1) return
        val foot = Vec3(heart.x, maxOf(floor, heart.y - 2.5), heart.z)
        val wide = 1.0 + 0.5 * smooth(0.0, 6.0, age) * (1 - smooth(26.0, 50.0, age))
        for (k in 0 until 15) {
            val turns = if (k % 3 == 0) -4.0 else 6.0 + 2 * seed(k)
            fun out(s: Double): Vec3 {
                val angle = phase + k * 2.4 + s * turns - age * (if (k % 3 == 0) -0.1 else 0.17)
                return Vec3(cos(angle), 0.0, sin(angle))
            }
            val away = 0.35 + 0.75 * seed(k, 23)
            ribbon(pen, 24, tail, (head - 0.25 * seed(k, 13)).coerceAtLeast(0.0), 0.13 + 0.16 * seed(k, 17), 0.05, if (k % 2 == 0) FOAM else WATER, ::out) { s ->
                foot.add(0.0, TALL * s, 0.0).add(out(s).scale(away * (0.55 + 0.9 * s + 0.16 * sin(s * 14 - age * 0.5 + k)) * wide))
            }
        }
        for (k in 0 until 4) {
            val s = (age - 3 - k * 7) / 20
            if (s <= 0 || s >= 1) continue
            wheel(pen, foot.add(0.0, TALL * s, 0.0), up, (0.9 + 1.7 * s) * wide, 0.3 * sin(PI * s), 0.12, phase + k + age * 0.1, FOAM, 20)
        }
    }

    /** Панцирь раскалывается: куски шкуры стража расходятся в воде и медленно тонут, трещины на них остывают. */
    private fun shell(buffers: MultiBufferSource, stack: PoseStack, age: Double) {
        if (age < 0) return
        val hot = 1 - smooth(6.0, 26.0, age)
        for (pass in 0..(if (hot > 0.03) 1 else 0)) {
            val pen = buffers.getBuffer(if (pass == 0) RenderType.entityCutoutNoCull(TEXTURE) else RenderType.entityTranslucentEmissive(GuardianAsh.CRACKS[2]))
            val colour = if (pass == 0) -1 else ((hot * 255).toInt() shl 24) or 0xFFFFFF
            for (i in 0 until PIECES) {
                val left = 1 - smooth(46.0 + 12 * seed(i), 58.0 + 12 * seed(i), age)
                if (left < 0.03) continue
                val y = 1 - 2 * (i + 0.5) / PIECES
                val flat = Math.sqrt(1 - y * y)
                val way = Vec3(cos(i * 2.4 + phase) * flat, y * 0.7 + 0.25, sin(i * 2.4 + phase) * flat)
                val push = (1 - exp(-age / 6)) * (1.6 + 3.2 * seed(i, 23))
                val size = (0.7 + 1.3 * seed(i, 17)) * left
                val half = size * 0.125
                val free = heart.add(way.scale(0.7 + push)).subtract(0.0, 0.0035 * age * age, 0.0)
                val lies = free.y < floor + half
                val at = if (lies) Vec3(free.x, floor + half, free.z) else free
                if (at.distanceToSqr(Minecraft.getInstance().gameRenderer.mainCamera.position) < 4) continue
                stack.pushPose()
                stack.translate(at.x, at.y, at.z)
                stack.mulPose(Axis.YP.rotation((i * 2.1 + (if (lies) 0.0 else age * 0.03)).toFloat()))
                if (!lies) stack.mulPose(Axis.XP.rotation((((free.y - floor - half) * 0.9)).toFloat()))
                stack.scale(size.toFloat(), size.toFloat(), size.toFloat())
                val light = if (pass == 1) LightTexture.FULL_BRIGHT else LevelRenderer.getLightColor(boss.level(), BlockPos.containing(at.add(0.0, 0.4, 0.0)))
                CHUNKS[i % CHUNKS.size].render(stack, pen, light, OverlayTexture.NO_OVERLAY, colour)
                stack.popPose()
            }
        }
    }

    override fun models(buffers: MultiBufferSource, stack: PoseStack, t: Double, partial: Float) {
        val model = MODEL ?: Minecraft.getInstance().entityModels.bakeLayer(ModelLayers.ELDER_GUARDIAN).also { MODEL = it }
        val spike = model.getChild("head").getChild("spike0")
        val place = spike.storePose()
        val solid = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE))
        spike.setPos(0f, 0f, 0f)
        spike.setRotation(0f, 0f, 0f)
        for (i in 0 until 12) {
            val from = lost[i] ?: continue
            val age = t - falls(i)
            if (age < 0) continue
            val left = 1 - smooth(end - 16.0 - i * 0.6, end - 4.0 - i * 0.6, t)
            if (left < 0.03) continue
            // В воде он отплывает, замирает и тонет, покачиваясь
            val drift = from.way.multiply(1.0, 0.3, 1.0).scale(1.5 * (1 - exp(-age / 9)))
            val deep = from.at.y + from.way.y * 0.3 - floor - 0.18
            val sunk = (0.0045 * age * age).coerceAtMost(0.09 * (age - 10).coerceAtLeast(0.0) + 0.45)
            val lies = (sunk / deep.coerceAtLeast(0.1)).coerceIn(0.0, 1.0)
            val sway = 0.18 * sin(age * 0.16 + i) * (1 - lies)
            val at = from.at.add(drift).add(sway, 0.0, -sway).let { Vec3(it.x, maxOf(from.at.y + from.way.y * 0.3 - sunk, floor + 0.18), it.z) }
            val start = Quaternionf().rotationTo(Vector3f(0f, 1f, 0f), from.way.toVector3f())
            val rest = Quaternionf().rotationTo(Vector3f(0f, 1f, 0f), Vector3f(sin(i * 2.4f), 0.04f, cos(i * 2.4f)).normalize())
            val size = (2.35 * left).toFloat()
            stack.pushPose()
            stack.translate(at.x, at.y, at.z)
            stack.mulPose(start.slerp(rest, smooth(0.0, 0.95, lies).toFloat()))
            stack.scale(size, size, size)
            spike.render(stack, solid, LevelRenderer.getLightColor(boss.level(), BlockPos.containing(at.add(0.0, 0.4, 0.0))), OverlayTexture.NO_OVERLAY)
            stack.popPose()
        }
        spike.loadPose(place)
        shell(buffers, stack, t - last)
        ghost(buffers, stack, model, t - last)
    }

    /** Дух стража поднимается в столбе, целый и спокойный, и тает наверху. */
    private fun ghost(buffers: MultiBufferSource, stack: PoseStack, model: ModelPart, age: Double) {
        val shown = smooth(5.0, 14.0, age) * (1 - smooth(42.0, 60.0, age))
        if (shown < 0.02) return
        val head = model.getChild("head")
        val sway = sin(age * 0.22).toFloat()
        head.getChild("tail0").let { a -> a.yRot = 0.16f * sway; a.getChild("tail1").let { b -> b.yRot = 0.3f * sway; b.getChild("tail2").yRot = 0.45f * sway } }
        val size = (2.35 * (1 - 0.25 * smooth(24.0, 48.0, age))).toFloat()
        val rise = rise(age)
        stack.pushPose()
        stack.translate(heart.x, heart.y + rise - size / 2, heart.z)
        stack.mulPose(Axis.YP.rotationDegrees(180f - yaw + 14f * sway))
        stack.scale(-size, -size, size)
        stack.translate(0f, -1.501f, 0f)
        val colour = ((shown * 235).toInt() shl 24) or 0xFFFFFF
        head.render(stack, buffers.getBuffer(RenderType.entityTranslucentEmissive(GuardianAsh.SPIRIT)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, colour)
        stack.popPose()
    }

    companion object {
        private val TEXTURE: ResourceLocation = ResourceLocation.withDefaultNamespace("textures/entity/guardian_elder.png")
        private var MODEL: ModelPart? = null
        private const val TALL = 13.0
        private const val PIECES = 52

        /** Кубики из разных мест шкуры стража. */
        private val CHUNKS: List<ModelPart> by lazy {
            listOf(0 to 18, 14 to 18, 28 to 18, 40 to 18, 24 to 2, 0 to 42).map { (u, v) ->
                ModelPart(listOf(ModelPart.Cube(u, v, -2f, -2f, -2f, 4f, 4f, 4f, 0f, 0f, 0f, false, 64f, 64f, Direction.entries.toSet())), emptyMap())
            }
        }
        private var drop = 1.0

        /** Когда отваливается шип [i]: не по кругу, а вразнобой. */
        fun falls(i: Int): Double = BossFinale.SPIKES + (i * 5 % 12) * 2.2

        /** Обмякнув, он всплывает, а потом тонет и ложится на дно. */
        fun lift(t: Double): Double = 1.3 * smooth(4.0, 40.0, t) * (1 - smooth(44.0, 74.0, t)) - drop * smooth(46.0, 74.0, t)
    }
}
