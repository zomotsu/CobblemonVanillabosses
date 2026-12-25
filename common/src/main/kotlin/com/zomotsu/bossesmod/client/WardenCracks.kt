package com.zomotsu.bossesmod.client

import com.mojang.blaze3d.vertex.PoseStack
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.battle.BossPose
import net.minecraft.client.model.WardenModel
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.entity.RenderLayerParent
import net.minecraft.client.renderer.entity.layers.RenderLayer
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.monster.warden.Warden
import kotlin.math.exp

/** Светящиеся трещины на теле умирающего Вардена: с каждым ударом сердца их больше, в конце светится всё тело. */
class WardenCracks(parent: RenderLayerParent<Warden, WardenModel<Warden>>) : RenderLayer<Warden, WardenModel<Warden>>(parent) {

    override fun render(
        stack: PoseStack, buffers: MultiBufferSource, light: Int, warden: Warden, limbSwing: Float, limbSwingAmount: Float,
        partialTick: Float, age: Float, yaw: Float, pitch: Float
    ) {
        val t = BossAnimations.perish(warden, partialTick) ?: return
        if (t < FIRST || t >= BossFinale.END) return
        val stage = when { t < BossFinale.BEATS[2] -> 0; t < BossFinale.BEATS[4] -> 1; t < BossFinale.END - 5 -> 2; else -> 3 }
        var flash = 0.0
        for (beat in BossFinale.BEATS + BossFinale.LOOSE_BEATS + BossPose.PERISH.hitTick) if (t >= beat) flash = maxOf(flash, exp(-(t - beat) / 4.0))
        val shown = ((t - FIRST) / 5).coerceAtMost(1.0) * (0.6 + 0.4 * flash)
        parentModel.renderToBuffer(
            stack, buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURES[stage])), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
            (shown * 255).toInt() shl 24 or 0xFFFFFF
        )
    }

    private companion object {
        val FIRST = BossFinale.BEATS[0]
        val TEXTURES = (0..3).map { ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "textures/entity/warden_cracks_$it.png") }
    }
}
