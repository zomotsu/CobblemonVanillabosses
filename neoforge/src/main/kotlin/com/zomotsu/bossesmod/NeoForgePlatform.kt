package com.zomotsu.bossesmod

import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Mob
import com.zomotsu.bossesmod.battle.BossBattleManager
import net.neoforged.fml.ModList
import net.neoforged.fml.loading.FMLPaths
import net.neoforged.neoforge.network.PacketDistributor
import net.neoforged.neoforge.server.ServerLifecycleHooks
import java.nio.file.Path

class NeoForgePlatform : Platform {
    override fun isModLoaded(modId: String): Boolean = ModList.get().isLoaded(modId)

    override fun configDir(): Path = FMLPaths.CONFIGDIR.get()

    override fun currentServer(): MinecraftServer? = ServerLifecycleHooks.getCurrentServer()

    override fun canSend(player: ServerPlayer, type: CustomPacketPayload.Type<*>): Boolean =
        player.connection.hasChannel(type)

    override fun hasFrozenMarker(mob: Mob): Boolean = mob.persistentData.getBoolean(BossBattleManager.FROZEN_MARKER)

    override fun setFrozenMarker(mob: Mob, frozen: Boolean) {
        if (frozen) mob.persistentData.putBoolean(BossBattleManager.FROZEN_MARKER, true)
        else mob.persistentData.remove(BossBattleManager.FROZEN_MARKER)
    }

    override fun send(player: ServerPlayer, payload: CustomPacketPayload) {
        PacketDistributor.sendToPlayer(player, payload)
    }
}
