package com.zomotsu.bossesmod.client

import com.zomotsu.bossesmod.CobblemonVanillaBosses
import com.zomotsu.bossesmod.network.ClientWorldBattleFlags
import com.zomotsu.bossesmod.network.WorldBattleFlagsPayload
import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.client.ConfigScreenFactoryRegistry
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.neoforged.neoforge.client.gui.ConfigurationScreen

/** Client side on Fabric: the config screen (shown by Mod Menu), the flags payload and the logout event. */
class CobblemonVanillaBossesFabricClient : ClientModInitializer {

    override fun onInitializeClient() {
        ConfigScreenFactoryRegistry.INSTANCE.register(CobblemonVanillaBosses.MODID) { modId, parent ->
            ConfigurationScreen(modId, parent, ::SettingsScreen)
        }
        ClientPlayNetworking.registerGlobalReceiver(WorldBattleFlagsPayload.TYPE) { payload, _ ->
            ClientWorldBattleFlags.apply(payload)
        }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> CobblemonVanillaBossesClient.onLoggingOut() }
        CobblemonVanillaBosses.LOGGER.info("Cobblemon: Vanilla Bosses client setup completed.")
    }
}
