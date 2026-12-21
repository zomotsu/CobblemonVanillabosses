package com.zomotsu.bossesmod.network

import com.zomotsu.bossesmod.Platform
import net.minecraft.server.level.ServerPlayer

/**
 * Канал сервер -> клиент с флагами *_WORLD_BATTLE_ENABLED. Регистрирует его загрузчик (NeoForge: optional(),
 * Fabric: каналы и так необязательны), так что клиенты без мода по-прежнему могут зайти на сервер.
 */
object BossNetwork {

    const val PROTOCOL_VERSION = "1"

    /** Конфиг отредактирован на лету — рассылаем новые флаги всем игрокам. */
    fun onConfigReloaded() {
        val server = Platform.get().currentServer() ?: return
        server.execute {
            server.playerList.players.forEach(::syncWorldBattleFlags)
        }
    }

    fun syncWorldBattleFlags(player: ServerPlayer) {
        // У клиента без нашего мода канала нет — отправка такому клиенту запрещена
        if (!Platform.get().canSend(player, WorldBattleFlagsPayload.TYPE)) return
        Platform.get().send(player, WorldBattleFlagsPayload.fromServerConfig())
    }
}
