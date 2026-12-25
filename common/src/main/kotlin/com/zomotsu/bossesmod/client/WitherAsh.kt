package com.zomotsu.bossesmod.client

import com.mojang.blaze3d.vertex.PoseStack
import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.battle.BossFinale
import com.zomotsu.bossesmod.battle.BossPose
import com.zomotsu.bossesmod.client.SolidEffects.smooth
import net.minecraft.client.model.WitherBossModel
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.entity.RenderLayerParent
import net.minecraft.client.renderer.entity.layers.RenderLayer
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.boss.wither.WitherBoss
import kotlin.math.exp

/** Тело умирающего Иссушителя: погасшие головы сереют, как пепел, а по остальному расходятся светящиеся трещины. */
class WitherAsh(parent: RenderLayerParent<WitherBoss, WitherBossModel<WitherBoss>>) : RenderLayer<WitherBoss, WitherBossModel<WitherBoss>>(parent) {

    override fun render(
        stack: PoseStack, buffers: MultiBufferSource, light: Int, wither: WitherBoss, limbSwing: Float, limbSwingAmount: Float,
        partialTick: Float, age: Float, yaw: Float, pitch: Float
    ) {
        val t = BossAnimations.perish(wither, partialTick) ?: return
        if (t < BossFinale.HEADS[0] || t >= BossFinale.WITHER_END) return
        val root = parentModel.root()
        if (WitherPoses.fits(root)) {
            val parts = root.allParts.filter { it !== root }.toList()
            val seen = parts.map { it.visible }
            for ((i, name) in HEADS.withIndex()) {
                val grey = smooth(BossFinale.HEADS[i] - 1.0, BossFinale.HEADS[i] + 7.0, t)
                if (grey < 0.02) continue
                val head = root.getChild(name)
                parts.forEach { it.visible = it === head }
                draw(stack, buffers, RenderType.entityTranslucent(ASH), light, grey)
            }
            parts.forEachIndexed { i, part -> part.visible = seen[i] }
        }
        val hit = BossPose.EXTINGUISH.hitTick
        val stage = when { t < BossFinale.HEADS[1] -> 0; t < BossFinale.HEADS[2] -> 1; t < BossFinale.WITHER_END - 6 -> 2; else -> 3 }
        var flash = 0.0
        for (beat in BossFinale.HEADS + hit) if (t >= beat) flash = maxOf(flash, exp(-(t - beat) / 5.0))
        // Когда погасла последняя голова, свет почти умирает, а потом возвращается весь
        val silence = smooth(BossFinale.HEADS[2] + 3.0, BossFinale.HEADS[2] + 11.0, t) * (1 - smooth(hit - 1.0, hit + 1.0, t))
        draw(stack, buffers, RenderType.entityTranslucentEmissive(CRACKS[stage]), LightTexture.FULL_BRIGHT, (0.6 + 0.4 * flash) * (1 - 0.8 * silence))
    }

    private fun draw(stack: PoseStack, buffers: MultiBufferSource, type: RenderType, light: Int, shown: Double) =
        parentModel.renderToBuffer(stack, buffers.getBuffer(type), light, OverlayTexture.NO_OVERLAY, (shown * 255).toInt() shl 24 or 0xFFFFFF)

    private companion object {
        val HEADS = listOf("right_head", "left_head", "center_head")
        fun texture(name: String): ResourceLocation = ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "textures/entity/$name.png")
        val ASH = texture("wither_ash")
        val CRACKS = (0..3).map { texture("wither_cracks_$it") }
    }
}
