package com.zomotsu.bossesmod.network

import com.zomotsu.bossesmod.config.BossesConfig
import net.minecraft.server.level.ServerPlayer
import net.neoforged.bus.api.IEventBus
import net.neoforged.fml.event.config.ModConfigEvent
import net.neoforged.neoforge.network.PacketDistributor
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent
import net.neoforged.neoforge.server.ServerLifecycleHooks

object BossNetwork {

    private const val PROTOCOL_VERSION = "1"

    fun register(modEventBus: IEventBus) {
        modEventBus.addListener(RegisterPayloadHandlersEvent::class.java) { event ->
            // optional(): канал не обязателен, поэтому клиенты без мода (или со старой версией)
            // по-прежнему могут зайти на сервер — как до появления пакета.
            event.registrar(PROTOCOL_VERSION).optional().playToClient(
                WorldBattleFlagsPayload.TYPE,
                WorldBattleFlagsPayload.STREAM_CODEC
            ) { payload, _ -> ClientWorldBattleFlags.apply(payload) }
        }

        // Конфиг отредактирован на лету — рассылаем новые флаги всем игрокам
        modEventBus.addListener(ModConfigEvent.Reloading::class.java) { event ->
            if (event.config.spec !== BossesConfig.SPEC) return@addListener
            val server = ServerLifecycleHooks.getCurrentServer() ?: return@addListener
            server.execute {
                server.playerList.players.forEach(::syncWorldBattleFlags)
            }
        }
    }

    fun syncWorldBattleFlags(player: ServerPlayer) {
        // У клиента без нашего мода канала нет — отправка такому клиенту запрещена
        if (!player.connection.hasChannel(WorldBattleFlagsPayload.TYPE)) return
        PacketDistributor.sendToPlayer(player, WorldBattleFlagsPayload.fromServerConfig())
    }
}
