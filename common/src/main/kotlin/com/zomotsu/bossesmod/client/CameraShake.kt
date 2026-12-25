package com.zomotsu.bossesmod.client

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.Vec3
import kotlin.math.sin

/** Камера вздрагивает от ударов босса. Слушается ванильной настройки «Эффекты искажения». */
object CameraShake {
    private var power = 0f
    private var before = 0f
    private var age = 0

    /** Толчок в точке [at]: в полную силу рядом, за 24 блока не чувствуется. */
    fun kick(at: Vec3, strength: Float) {
        val far = Minecraft.getInstance().gameRenderer.mainCamera.position.distanceTo(at).toFloat()
        power = maxOf(power, strength * (1 - far / 24f).coerceIn(0f, 1f))
    }

    fun tick() {
        age++
        before = power
        power = if (power < 0.02f) 0f else power * 0.8f
    }

    fun reset() {
        power = 0f
        before = 0f
    }

    @JvmStatic
    fun apply(stack: PoseStack, partial: Float) {
        val now = (before + (power - before) * partial) * Minecraft.getInstance().options.screenEffectScale().get().toFloat()
        if (now < 0.01f) return
        val t = age + partial
        stack.mulPose(Axis.XP.rotationDegrees(now * sin(t * 2.3f)))
        stack.mulPose(Axis.YP.rotationDegrees(now * 0.7f * sin(t * 1.9f + 1f)))
        stack.mulPose(Axis.ZP.rotationDegrees(now * 0.9f * sin(t * 2.7f + 2f)))
    }
}
