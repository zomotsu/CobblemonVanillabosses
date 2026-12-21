package com.zomotsu.bossesmod

import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Mob
import java.nio.file.Path

/**
 * The few things the shared code needs from the mod loader. NeoForge and Fabric each set their own in their entry
 * point, before anything else of the mod runs.
 */
interface Platform {
    /** Whether a mod with this id is installed. */
    fun isModLoaded(modId: String): Boolean

    /** The game's config folder. */
    fun configDir(): Path

    /** The running server, or null when none is running (client in the menus). */
    fun currentServer(): MinecraftServer?

    /** Whether the player's client has registered this payload, i.e. has this mod (in a version that knows it). */
    fun canSend(player: ServerPlayer, type: CustomPacketPayload.Type<*>): Boolean

    /** Whether the battle froze this mob (set NoAI on it); saved with the mob, so it survives a crash mid-battle. */
    fun hasFrozenMarker(mob: Mob): Boolean

    fun setFrozenMarker(mob: Mob, frozen: Boolean)

    /** Sends a payload to one player. Check [canSend] first. */
    fun send(player: ServerPlayer, payload: CustomPacketPayload)

    companion object {
        private var platform: Platform? = null

        @JvmStatic
        fun get(): Platform = platform ?: error("Platform is not set: the loader entry point has not run")

        @JvmStatic
        fun set(platform: Platform) {
            this.platform = platform
        }
    }
}
