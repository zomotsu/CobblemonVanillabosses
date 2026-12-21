package com.zomotsu.bossesmod.network

import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.config.BossesConfig
import io.netty.buffer.ByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation

/**
 * Сервер -> клиент: серверные значения *_WORLD_BATTLE_ENABLED.
 * BossesConfig имеет тип COMMON и не синхронизируется NeoForge, поэтому без этого пакета
 * клиентский миксин клавиши R читал бы локальный файл конфига игрока.
 */
data class WorldBattleFlagsPayload(
    val wither: Boolean,
    val warden: Boolean,
    val enderDragon: Boolean,
    val elderGuardian: Boolean
) : CustomPacketPayload {

    override fun type(): CustomPacketPayload.Type<WorldBattleFlagsPayload> = TYPE

    companion object {
        @JvmField
        val TYPE: CustomPacketPayload.Type<WorldBattleFlagsPayload> = CustomPacketPayload.Type(
            ResourceLocation.fromNamespaceAndPath(CobblemonVanillaBosses.MODID, "world_battle_flags")
        )

        @JvmField
        val STREAM_CODEC: StreamCodec<ByteBuf, WorldBattleFlagsPayload> = StreamCodec.composite(
            ByteBufCodecs.BOOL, { p: WorldBattleFlagsPayload -> p.wither },
            ByteBufCodecs.BOOL, { p: WorldBattleFlagsPayload -> p.warden },
            ByteBufCodecs.BOOL, { p: WorldBattleFlagsPayload -> p.enderDragon },
            ByteBufCodecs.BOOL, { p: WorldBattleFlagsPayload -> p.elderGuardian },
            { wither: Boolean, warden: Boolean, dragon: Boolean, guardian: Boolean ->
                WorldBattleFlagsPayload(wither, warden, dragon, guardian)
            }
        )

        fun fromServerConfig(): WorldBattleFlagsPayload = WorldBattleFlagsPayload(
            wither = BossesConfig.WITHER_WORLD_BATTLE_ENABLED.get(),
            warden = BossesConfig.WARDEN_WORLD_BATTLE_ENABLED.get(),
            enderDragon = BossesConfig.ENDER_DRAGON_WORLD_BATTLE_ENABLED.get(),
            elderGuardian = BossesConfig.ELDER_GUARDIAN_WORLD_BATTLE_ENABLED.get()
        )
    }
}
