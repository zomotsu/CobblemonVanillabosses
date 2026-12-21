package com.zomotsu.bossesmod

import com.zomotsu.bossesmod.battle.BossBattleManager
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Mob
import java.nio.file.Path

object FabricPlatform : Platform {
    /** Set while a server runs (SERVER_STARTING to SERVER_STOPPED). */
    @Volatile
    var server: MinecraftServer? = null

    override fun isModLoaded(modId: String): Boolean = FabricLoader.getInstance().isModLoaded(modId)

    override fun configDir(): Path = FabricLoader.getInstance().configDir

    override fun currentServer(): MinecraftServer? = server

    override fun canSend(player: ServerPlayer, type: CustomPacketPayload.Type<*>): Boolean =
        ServerPlayNetworking.canSend(player, type)

    override fun send(player: ServerPlayer, payload: CustomPacketPayload) {
        ServerPlayNetworking.send(player, payload)
    }

    // Fabric has no persistent data on entities: a scoreboard tag is saved with the mob just as well.
    override fun hasFrozenMarker(mob: Mob): Boolean = BossBattleManager.FROZEN_MARKER in mob.tags

    override fun setFrozenMarker(mob: Mob, frozen: Boolean) {
        if (frozen) mob.addTag(BossBattleManager.FROZEN_MARKER) else mob.removeTag(BossBattleManager.FROZEN_MARKER)
    }
}
