package com.zomotsu.bossesmod.client

import com.mojang.blaze3d.vertex.PoseStack
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.battle.BossPose
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.client.model.GuardianModel
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.entity.RenderLayerParent
import net.minecraft.client.renderer.entity.layers.RenderLayer
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.monster.Guardian

/** Тело умирающего Древнего стража: с угасшим глазом оно тускнеет, на дне по нему расходятся трещины света. */
class GuardianAsh(parent: RenderLayerParent<Guardian, GuardianModel>) : RenderLayer<Guardian, GuardianModel>(parent) {

    override fun render(
        stack: PoseStack, buffers: MultiBufferSource, light: Int, guardian: Guardian, limbSwing: Float, limbSwingAmount: Float,
        partialTick: Float, age: Float, yaw: Float, pitch: Float
    ) {
        val t = BossAnimations.perish(guardian, partialTick) ?: return
        if (t >= BossFinale.GUARDIAN_END) return
        var grey = 0.0
        for (blink in BossFinale.BLINKS) grey += 0.24 * smooth(blink - 1.0, blink + 4.0, t)
        if (grey > 0.02) draw(stack, buffers, RenderType.entityTranslucent(ASH), light, grey)
        val hit = BossPose.SINK.hitTick.toDouble()
        if (t < hit - 4) return
        val stage = when { t < hit + 3 -> 0; t < hit + 9 -> 1; t < BossFinale.GUARDIAN_END - 4 -> 2; else -> 3 }
        draw(stack, buffers, RenderType.entityTranslucentEmissive(CRACKS[stage]), LightTexture.FULL_BRIGHT, smooth(hit - 4, hit, t))
    }

    private fun draw(stack: PoseStack, buffers: MultiBufferSource, type: RenderType, light: Int, shown: Double) =
        parentModel.renderToBuffer(stack, buffers.getBuffer(type), light, OverlayTexture.NO_OVERLAY, (shown.coerceAtMost(1.0) * 255).toInt() shl 24 or 0xFFFFFF)

    companion object {
        private fun texture(name: String): ResourceLocation = ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "textures/entity/$name.png")
        private val ASH = texture("guardian_ash")
        val SPIRIT = texture("guardian_spirit")
        val CRACKS = (0..3).map { texture("guardian_cracks_$it") }
    }
}
