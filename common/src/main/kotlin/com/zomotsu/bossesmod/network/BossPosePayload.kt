package com.zomotsu.bossesmod.network

import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.battle.BossPose
import io.netty.buffer.ByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation

/** Сервер -> клиент: босс [boss] начал движение [pose], направленное на сущность [target] (-1 — ни на кого). */
data class BossPosePayload(val boss: Int, val target: Int, val pose: Int) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<BossPosePayload> = TYPE

    fun pose(): BossPose? = BossPose.entries.getOrNull(pose)

    companion object {
        @JvmField
        val TYPE: CustomPacketPayload.Type<BossPosePayload> = CustomPacketPayload.Type(
            ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "boss_pose")
        )

        @JvmField
        val STREAM_CODEC: StreamCodec<ByteBuf, BossPosePayload> = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, { p: BossPosePayload -> p.boss },
            ByteBufCodecs.INT, { p: BossPosePayload -> p.target },
            ByteBufCodecs.VAR_INT, { p: BossPosePayload -> p.pose },
            { boss: Int, target: Int, pose: Int -> BossPosePayload(boss, target, pose) }
        )
    }
}
