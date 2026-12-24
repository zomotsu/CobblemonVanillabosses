package com.zomotsu.bossesmod.client

import com.zomotsu.bossesmod.CobblemonVanillaBosses
import net.neoforged.fml.ModContainer
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent
import net.neoforged.neoforge.client.gui.ConfigurationScreen
import net.neoforged.neoforge.client.gui.IConfigScreenFactory
import net.neoforged.neoforge.common.NeoForge

/** Client side on NeoForge: the config screen and the logout event. */
object NeoForgeClient {

    fun init(modContainer: ModContainer) {
        modContainer.registerExtensionPoint(
            IConfigScreenFactory::class.java,
            IConfigScreenFactory { container, parent -> ConfigurationScreen(container, parent, ::SettingsScreen) }
        )
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut::class.java) { _ ->
            CobblemonVanillaBossesClient.onLoggingOut()
        }
        CobblemonVanillaBosses.LOGGER.info("Cobblemon: Vanilla Bosses client setup completed.")
    }
}
