package com.zomotsu.bossesmod.network

import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.battle.MoveStyle
import io.netty.buffer.ByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation

/** Сервер -> клиент: босс [boss] бьёт сущность [target] атакой вида [style]; цвета берутся по [look], [hit] — тик выстрела. */
data class BossMovePayload(val boss: Int, val target: Int, val style: Int, val look: String, val hit: Int) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<BossMovePayload> = TYPE

    fun style(): MoveStyle? = MoveStyle.entries.getOrNull(style)

    companion object {
        @JvmField
        val TYPE: CustomPacketPayload.Type<BossMovePayload> = CustomPacketPayload.Type(
            ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "boss_move")
        )

        @JvmField
        val STREAM_CODEC: StreamCodec<ByteBuf, BossMovePayload> = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, { p: BossMovePayload -> p.boss },
            ByteBufCodecs.VAR_INT, { p: BossMovePayload -> p.target },
            ByteBufCodecs.VAR_INT, { p: BossMovePayload -> p.style },
            ByteBufCodecs.stringUtf8(32), { p: BossMovePayload -> p.look },
            ByteBufCodecs.VAR_INT, { p: BossMovePayload -> p.hit },
            { boss: Int, target: Int, style: Int, look: String, hit: Int -> BossMovePayload(boss, target, style, look, hit) }
        )
    }
}
